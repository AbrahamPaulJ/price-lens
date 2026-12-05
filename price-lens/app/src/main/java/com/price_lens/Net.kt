package com.price_lens

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A coin's price in every national currency, with its 24-hour change in each. */
data class Coin(val id: String, val symbol: String, val name: String, val price: Map<String, Double>, val change: Map<String, Double>)
data class Rates(val at: Long, val coins: List<Coin>, val fiat: List<String>)
data class Found(val id: String, val symbol: String, val name: String)
data class Held(val id: String, val symbol: String, val amount: Double, val usd: Double)

/** Talks to our own server (which holds the CoinGecko key) and to Solana's devnet. */
object Net {
    private const val DEVNET = "https://api.devnet.solana.com"

    private suspend fun text(url: String, body: String? = null): String = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("content-type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
        val ok = c.responseCode in 200..299
        val s = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (!ok) throw IllegalStateException(runCatching { JSONObject(s).getString("error") }.getOrDefault("The server answered ${c.responseCode}"))
        s
    }

    suspend fun rates(extra: Collection<String>): Rates {
        val d = JSONObject(text("${BuildConfig.SERVER}/api/prices?ids=${extra.joinToString(",")}"))
        val p = d.getJSONObject("prices"); val info = d.getJSONObject("info"); val fiat = d.getJSONArray("fiat").let { a -> List(a.length()) { a.getString(it) } }
        val coins = p.keys().asSequence().map { id ->
            val x = p.getJSONObject(id); val i = info.optJSONObject(id)
            Coin(id, i?.optString("symbol") ?: id.uppercase(), i?.optString("name") ?: id,
                fiat.filter { x.has(it) }.associateWith { x.getDouble(it) }, fiat.filter { x.has(it + "_24h_change") }.associateWith { x.optDouble(it + "_24h_change") })
        }.toList()
        return Rates(d.getLong("at"), coins, fiat)
    }

    suspend fun search(q: String): List<Found> {
        val a = JSONArray(text("${BuildConfig.SERVER}/api/search?q=${URLEncoder.encode(q, "UTF-8")}"))
        return List(a.length()) { a.getJSONObject(it).let { o -> Found(o.getString("id"), o.getString("symbol"), o.getString("name")) } }
    }

    /** The coins a wallet holds on Solana's main network, as CoinGecko sees them. */
    suspend fun held(address: String): List<Held> {
        val a = JSONArray(text("${BuildConfig.SERVER}/api/wallet?address=$address"))
        return List(a.length()) { a.getJSONObject(it).let { o -> Held(o.getString("id"), o.getString("symbol"), o.getDouble("amount"), o.getDouble("usd")) } }
    }

    private suspend fun rpc(method: String, params: String): JSONObject {
        val d = JSONObject(text(DEVNET, """{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}"""))
        d.optJSONObject("error")?.let { throw IllegalStateException(it.optString("message", "Solana said no")) }
        return d
    }
    suspend fun blockhash(): String = rpc("getLatestBlockhash", """[{"commitment":"confirmed"}]""").getJSONObject("result").getJSONObject("value").getString("blockhash")
    suspend fun balance(address: String): Long = rpc("getBalance", """["$address",{"commitment":"confirmed"}]""").getJSONObject("result").getLong("value")
    /** 0.05 devnet SOL (play money) from Price Lens's own tap, for wallets that have almost none. */
    suspend fun airdrop(address: String): String {
        // The server signs a gift from Price Lens's tap; the phone sends it, because Solana's devnet service doesn't answer cloud servers.
        val tx = JSONObject(text("${BuildConfig.SERVER}/api/drip?address=$address&blockhash=${blockhash()}")).getString("tx")
        return rpc("sendTransaction", """["$tx",{"encoding":"base64"}]""").getString("result")
    }
}
