package com.price_lens

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

/** "Try a test payment": the server's Corner Cafe code is opened only when it is a small devnet SOL payment, and test SOL is
 *  sent by itself only to a devnet wallet that is short, once. The answer below is the live server's of Dec 15 2026, with its
 *  reference. */
class TrialTest {
    private val shop = "EetaVutrfKEXeY9zoxinmLjTL1uyBLQXm1bEQKohx1Cb"
    private val ref = "9y6thdfnUH9rdzCrVQxMmZbSE1rVXH9BUfcHjgEVbReZ"
    private fun answer(link: String = "solana:$shop?amount=0.001&reference=$ref&label=Corner%20Cafe&message=Test%20espresso&memo=Price%20Lens%20site",
                       network: String = "devnet", lamports: Long = 1_000_000, to: String = shop) =
        JSONObject().put("link", link).put("reference", ref).put("shop", to).put("label", "Corner Cafe").put("lamports", lamports).put("network", network)

    @Test fun theServersCodeOpensAsAScannedCodeWould() {
        val a = Trial.cafe(answer())!!
        assertEquals(shop, a.to); assertEquals(1_000_000L, a.lamports); assertEquals("Corner Cafe", a.label)
        assertEquals(listOf(ref), a.reference); assertEquals("Price Lens site", a.memo); assertNull(a.token)
    }

    @Test fun anythingButASmallDevnetSolPaymentIsRefused() {
        assertNull(Trial.cafe(answer(network = "mainnet")))
        assertNull(Trial.cafe(answer(network = "")))
        // More than 0.01 SOL, even when the answer agrees with its own link.
        assertNull(Trial.cafe(answer(link = "solana:$shop?amount=0.5&reference=$ref", lamports = 500_000_000)))
        // The link and the answer disagree on the amount or on who is paid.
        assertNull(Trial.cafe(answer(lamports = 2_000_000)))
        assertNull(Trial.cafe(answer(to = ref)))
        // A coin, no amount, no reference, or not a code at all.
        assertNull(Trial.cafe(answer(link = "solana:$shop?amount=0.001&reference=$ref&spl-token=${Tokens.DEVNET_USDC}")))
        assertNull(Trial.cafe(answer(link = "solana:$shop?reference=$ref")))
        assertNull(Trial.cafe(answer(link = "solana:$shop?amount=0.001")))
        assertNull(Trial.cafe(answer(link = "https://example.com")))
        assertNotNull(Trial.cafe(answer(link = "solana:$shop?amount=0.01&reference=$ref", lamports = 10_000_000)))
    }

    @Test fun testSolIsSentOnlyToAShortDevnetWalletAndOnlyOnce() {
        val need = 1_000_000L + Pay.FEE
        assertTrue(Trial.needsSol(mainnet = false, balance = 0, need = need, asked = false))
        assertTrue(Trial.needsSol(false, need - 1, need, false))
        assertFalse(Trial.needsSol(false, need, need, false))            // it covers the payment and its fee
        assertFalse(Trial.needsSol(false, 0, need, asked = true))        // already sent once
        assertFalse(Trial.needsSol(mainnet = true, balance = 0, need = need, asked = false)) // never with real money
        assertFalse(Trial.needsSol(false, null, need, false))            // the balance is not known yet
        assertFalse(Trial.needsSol(false, 0, null, false))               // no payment is open
    }

    @Test fun readsTheCodeFromTheServer() = runBlocking {
        var body = answer().toString()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/cafe") { x -> val b = body.toByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) } }
            start()
        }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            assertEquals(1_000_000L, Net.cafe(base).lamports)
            body = answer(network = "mainnet").toString()
            assertTrue(runCatching { Net.cafe(base) }.exceptionOrNull()?.message!!.contains("not a small devnet payment"))
        } finally { server.stop(0) }
    }

    @Test fun theMonthIsSaidOnceInPlainWords() {
        assertEquals("42% dearer in SOL than on Nov 15", Trends.monthWords(0.0796, 0.113, "Nov 15"))
        assertEquals("9% cheaper in SOL than on Nov 15", Trends.monthWords(0.110, 0.100, "Nov 15"))
        assertEquals("costs the same in SOL as on Nov 15", Trends.monthWords(0.1000, 0.1002, "Nov 15"))
        assertNull(Trends.monthWords(0.0, 0.1, "Nov 15"))
    }

    @Test fun agesReadAsPeopleSayThem() {
        assertEquals("just now", age(3)); assertEquals("40 seconds ago", age(40)); assertEquals("3 minutes ago", age(200))
    }
}
