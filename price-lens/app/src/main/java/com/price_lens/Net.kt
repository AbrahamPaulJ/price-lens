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
/** A coin a wallet holds; [address] is its token address on Solana (null for answers from before the server said it). */
data class Held(val id: String, val symbol: String, val amount: Double, val usd: Double, val address: String? = null)

/** Talks to our own server (which holds the CoinGecko key) and to Solana: devnet (play money) unless real money is turned on. */
object Net {
    private const val DEVNET = "https://api.devnet.solana.com"
    private const val MAINNET = "https://api.mainnet-beta.solana.com"
    /** Real money: Solana's main network. Off unless the user turns it on. */
    @Volatile var mainnet = false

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
        return List(a.length()) { a.getJSONObject(it).let { o -> Held(o.getString("id"), o.getString("symbol"), o.getDouble("amount"), o.getDouble("usd"), o.optString("address").ifEmpty { null }?.takeIf { it != "null" }) } }
    }

    /** How the coins moved over 7 and 30 days in [currency], and a month of SOL in that money (CoinGecko, through our server). */
    suspend fun trend(currency: String, ids: Collection<String>, server: String = BuildConfig.SERVER): Trend =
        Trend.from(JSONObject(text("$server/api/trend?currency=$currency&ids=${ids.joinToString(",")}")))

    /** CoinGecko's market cap and top pool for token addresses (main network). */
    suspend fun depth(addresses: Collection<String>, server: String = BuildConfig.SERVER): List<Depth> =
        Depth.list(JSONArray(text("$server/api/depth?addresses=${addresses.joinToString(",")}")))

    /** A coin's address checked with CoinGecko (main network only): what it is, and the address CoinGecko lists for that coin. */
    suspend fun token(mint: String, server: String = BuildConfig.SERVER): Listed = Listed.from(JSONObject(text("$server/api/token?address=$mint")))

    private suspend fun rpc(method: String, params: String, url: String = if (mainnet) MAINNET else DEVNET): JSONObject {
        val d = JSONObject(text(url, """{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}"""))
        d.optJSONObject("error")?.let { throw IllegalStateException(it.optString("message", "Solana said no")) }
        return d
    }
    private fun rpcUrl(real: Boolean) = if (real) MAINNET else DEVNET
    /** The latest payments that name [address] (a split's reference), newest first, on devnet or the main network. */
    suspend fun signatures(address: String, real: Boolean): JSONArray =
        rpc("getSignaturesForAddress", """["$address",{"limit":10,"commitment":"confirmed"}]""", rpcUrl(real)).getJSONArray("result")
    /** A confirmed transaction with its balances before and after, or null if Solana has none (yet). */
    suspend fun transaction(signature: String, real: Boolean): JSONObject? =
        rpc("getTransaction", """["$signature",{"encoding":"jsonParsed","commitment":"confirmed","maxSupportedTransactionVersion":0}]""", rpcUrl(real)).optJSONObject("result")
    suspend fun blockhash(): String = rpc("getLatestBlockhash", """[{"commitment":"confirmed"}]""").getJSONObject("result").getJSONObject("value").getString("blockhash")
    suspend fun balance(address: String): Long = rpc("getBalance", """["$address",{"commitment":"confirmed"}]""").getJSONObject("result").getLong("value")
    /** An account on the network being paid: the program that owns it and its data, or null if there is none. */
    suspend fun account(address: String): Pair<String, ByteArray>? =
        rpc("getAccountInfo", """["$address",{"encoding":"base64","commitment":"confirmed"}]""").getJSONObject("result").optJSONObject("value")
            ?.let { it.getString("owner") to java.util.Base64.getDecoder().decode(it.getJSONArray("data").getString(0)) }
    /** Where a payment stands on Solana: "processed", "confirmed" or "finalized"; "failed" if Solana refused it; null if not seen yet. */
    suspend fun status(signature: String, real: Boolean = mainnet): String? {
        val v = rpc("getSignatureStatuses", """[["$signature"],{"searchTransactionHistory":true}]""", rpcUrl(real)).getJSONObject("result").getJSONArray("value")
        val s = v.optJSONObject(0) ?: return null
        return if (!s.isNull("err")) "failed" else s.optString("confirmationStatus").ifEmpty { null }
    }
    /** A fresh Corner Cafe test code from our server (devnet, a new reference each time), checked by [Trial.cafe]. */
    suspend fun cafe(server: String = BuildConfig.SITE): Ask =
        Trial.cafe(JSONObject(text("$server/api/cafe"))) ?: throw IllegalStateException("The test shop's code was not a small devnet payment, so it was not opened.")

    /** 0.05 devnet SOL (play money) from Price Lens's own tap, for wallets that have almost none. */
    suspend fun airdrop(address: String): String {
        // The server signs a gift from Price Lens's tap; the phone sends it, because Solana's devnet service doesn't answer cloud servers.
        check(!mainnet) { "Test SOL is for devnet only." }
        val hash = rpc("getLatestBlockhash", """[{"commitment":"confirmed"}]""", DEVNET).getJSONObject("result").getJSONObject("value").getString("blockhash")
        val tx = JSONObject(text("${BuildConfig.SERVER}/api/drip?address=$address&blockhash=$hash")).getString("tx")
        return rpc("sendTransaction", """["$tx",{"encoding":"base64"}]""", DEVNET).getString("result")
    }
}
