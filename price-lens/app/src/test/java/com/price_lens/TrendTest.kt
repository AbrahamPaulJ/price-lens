package com.price_lens

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

/** The deeper CoinGecko lines on the "is worth" screen: 7- and 30-day moves, a month of SOL, and the pool line for small coins,
 *  read from a stand-in for our server (server/test/trend.test.ts covers the server side). Numbers from CoinGecko, Dec 12 2026. */
class TrendTest {
    private val trendJson = """{"at":1797040300,"currency":"aud","coins":{
        "solana":{"change_7d":-0.1219,"change_30d":-30.9623,"spark":[88,88.5,87.9,88.24]},
        "bonk":{"change_7d":11.1276,"change_30d":null,"spark":[]}},
        "sol_30d":[[1794528000,119.935],[1794614400,115.576],[1797033600,87.8877],[1797040270,88.2689]]}"""
    private val depthJson = """[
        {"address":"2qEHjDLDLbuBgRYvsxhc5D6uDWAivNFZGan56P1tpump","symbol":"Pnut","market_cap_usd":23033955.5,"small":true,"pool":{"name":"Pnut / SOL","dex":"raydium","reserve_usd":12040}},
        {"address":"DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263","symbol":"Bonk","market_cap_usd":167228230.9,"small":false,"pool":{"name":"Bonk / SOL","dex":"orca","reserve_usd":183194}},
        {"address":"9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM","symbol":"X","market_cap_usd":null,"small":true,"pool":null}]"""

    @Test fun readsTheServersTrendAndDepth() = runBlocking {
        val asked = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            for ((path, body) in listOf("/api/trend" to trendJson, "/api/depth" to depthJson)) createContext(path) { x ->
                asked += x.requestURI.toString(); val b = body.toByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) }
            }
            start()
        }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val t = Net.trend("aud", listOf("solana", "bonk"), base)
            assertEquals("/api/trend?currency=aud&ids=solana,bonk", asked.last())
            assertEquals(Move(-0.1219, -30.9623, listOf(88.0, 88.5, 87.9, 88.24)), t.coins["solana"])
            assertNull(t.coins["bonk"]!!.change30d) // CoinGecko gave none: nothing is shown, never 0%
            assertEquals(4, t.solMonth.size); assertEquals(1794528000L to 119.935, t.solMonth.first())
            val d = Net.depth(listOf("2qEHjDLDLbuBgRYvsxhc5D6uDWAivNFZGan56P1tpump"), base).associateBy { it.symbol }
            assertEquals("Its top pool (Pnut / SOL on Raydium) holds US$12k: selling much of it would move the price.", d["Pnut"]!!.line())
            assertNull(d["Bonk"]!!.line()) // over US$50M: no line
            assertNull(d["X"]!!.line()) // small, but CoinGecko lists no pool: nothing invented
        } finally { server.stop(0) }
    }

    @Test fun aMissingMonthIsEmpty() {
        val t = Trend.from(org.json.JSONObject("""{"at":1,"currency":"usd","coins":{},"sol_30d":null}"""))
        assertTrue(t.solMonth.isEmpty()); assertNull(Trends.month(10.0, t.solMonth, 57.0))
    }

    @Test fun solsPriceAtAMomentIsReadOffTheMonth() {
        val month = listOf(1000L to 100.0, 2000L to 120.0, 3000L to 90.0)
        assertEquals(100.0, Trends.at(month, 1000)!!, 1e-9); assertEquals(110.0, Trends.at(month, 1500)!!, 1e-9)
        assertEquals(120.0, Trends.at(month, 2000)!!, 1e-9); assertEquals(97.5, Trends.at(month, 2750)!!, 1e-9); assertEquals(90.0, Trends.at(month, 3000)!!, 1e-9)
        assertNull(Trends.at(month, 999)); assertNull(Trends.at(month, 3001)); assertNull(Trends.at(listOf(1000L to 100.0), 1000)); assertNull(Trends.at(emptyList(), 5))
    }

    @Test fun aLogoIsHalvedOnlyWhileItStaysBigEnough() {
        assertEquals(1, Logos.sample(128, 128)); assertEquals(1, Logos.sample(250, 250)); assertEquals(2, Logos.sample(256, 256))
        assertEquals(4, Logos.sample(600, 512)); assertEquals(1, Logos.sample(64, 64)); assertEquals(1, Logos.sample(0, 0))
    }

    @Test fun theMonthLineComparesThenWithNow() {
        val month = listOf(1794528000L to 119.935, 1797040270L to 88.2689)
        // A$6.50: 0.0542 SOL on 13 Nov at A$119.935, 0.0737 SOL now at A$88.24 (the list's price).
        val (at, then, now) = Trends.month(6.5, month, 88.24)!!
        assertEquals(1794528000L, at); assertEquals(6.5 / 119.935, then, 1e-12); assertEquals(6.5 / 88.24, now, 1e-12)
        assertEquals(6.5 / 88.2689, Trends.month(6.5, month, null)!!.third, 1e-12) // no list price: the month's last point
        assertNull(Trends.month(6.5, emptyList(), 88.0)); assertNull(Trends.month(0.0, month, 88.0))
    }

    @Test fun shortDollarsAndPercents() {
        assertEquals("US$850", Trends.usdShort(850.4)); assertEquals("US$1.2k", Trends.usdShort(1_240.0)); assertEquals("US$12k", Trends.usdShort(12_040.0))
        assertEquals("US$183k", Trends.usdShort(183_194.0)); assertEquals("US$1.7M", Trends.usdShort(1_696_025.0)); assertEquals("US$2M", Trends.usdShort(2_000_000.0))
        assertEquals("US$1.3B", Trends.usdShort(1.3e9))
        assertEquals("Raydium", Trends.dexName("raydium")); assertEquals("Pump Fun", Trends.dexName("pump-fun"))
    }
}
