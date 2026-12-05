package com.price_lens

import com.funkatronics.encoders.Base58
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Base64

/** A Seeker owner, as Solana's main network sees them: their .skr name, if any, and their Seeker Genesis Token, if any. */
data class Seeker(val name: String?, val genesis: Long?)

/**
 * .skr names and Seeker Genesis Tokens, read from Solana's main network (read-only), following the rules of
 * Solana Mobile's own packages @solana-mobile/skr-domain 1.1.1 and @solana-mobile/skr-genesis-token 1.0.1.
 */
object Seekers {
    private const val MAINNET = "https://api.mainnet-beta.solana.com"
    private const val ANS = "ALTNSZ46uaAUU7XUV6awvdorLGqAsPwa9shm7h4uP2FK"
    private const val TLD_HOUSE = "TLDHkysf5pCnKsVA4gXpNvmy7psXLPEu4LAdDJthT9S"
    private const val SKR_PARENT = "F3A8kuikEiu6k2399oSJ1PWfcJYDHqpwoQ2e8psSDNuF"
    private const val SGT_GROUP = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te"
    private const val TOKEN_2022 = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
    private val MAIN_DOMAIN = byteArrayOf(109, 239.toByte(), 227.toByte(), 199.toByte(), 98, 226.toByte(), 66, 175.toByte())

    // A program-derived address: the first SHA-256 of the seeds that is not a point on the ed25519 curve.
    private val P = BigInteger.TWO.pow(255) - BigInteger.valueOf(19)
    private val D = (P - BigInteger.valueOf(121665)) * BigInteger.valueOf(121666).modPow(P - BigInteger.TWO, P) % P
    private fun onCurve(b: ByteArray): Boolean {
        val le = b.reversedArray(); le[0] = (le[0].toInt() and 0x7f).toByte()
        val y = BigInteger(1, le); if (y >= P) return false
        val y2 = y * y % P; val x2 = (y2 - BigInteger.ONE + P) % P * ((D * y2 + BigInteger.ONE) % P).modPow(P - BigInteger.TWO, P) % P
        return x2.signum() == 0 || x2.modPow((P - BigInteger.ONE) / BigInteger.TWO, P) == BigInteger.ONE
    }
    fun pda(seeds: List<ByteArray>, program: String): String {
        val p = Base58.decode(program)
        for (bump in 255 downTo 0) {
            val h = MessageDigest.getInstance("SHA-256").apply { seeds.forEach { update(it) }; update(byteArrayOf(bump.toByte())); update(p); update("ProgramDerivedAddress".toByteArray()) }.digest()
            if (!onCurve(h)) return Base58.encodeToString(h)
        }
        error("no address")
    }
    fun label(name: String): String? = name.trim().lowercase().removeSuffix(".skr").takeIf { it.isNotEmpty() && '.' !in it && it.all { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }
    /** The account that holds a .skr name: seeds are SHA-256("ALT Name Service" + name), 32 zero bytes, and the .skr parent. */
    fun nameAccount(label: String): String = pda(listOf(MessageDigest.getInstance("SHA-256").digest(("ALT Name Service$label").toByteArray()), ByteArray(32), Base58.decode(SKR_PARENT)), ANS)

    private suspend fun rpc(method: String, params: String): JSONObject = withContext(Dispatchers.IO) {
        val c = URL(MAINNET).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000; c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("content-type", "application/json")
        c.outputStream.use { it.write("""{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}""".toByteArray()) }
        JSONObject(c.inputStream.bufferedReader().use { it.readText() }).also { d -> d.optJSONObject("error")?.let { throw IllegalStateException(it.optString("message")) } }
    }
    private suspend fun account(address: String): ByteArray? =
        rpc("getAccountInfo", """["$address",{"encoding":"base64","commitment":"confirmed"}]""").getJSONObject("result").optJSONObject("value")?.let { Base64.getDecoder().decode(it.getJSONArray("data").getString(0)) }
    private fun le(b: ByteArray, at: Int) = ByteBuffer.wrap(b, at, 8).order(ByteOrder.LITTLE_ENDIAN).long
    private fun addr(b: ByteArray, at: Int) = Base58.encodeToString(b.copyOfRange(at, at + 32))

    /** Who owns a .skr name now, or null when it isn't registered, has expired, or isn't a .skr name. */
    suspend fun resolve(name: String): String? {
        val l = label(name) ?: return null
        val d = account(nameAccount(l)) ?: return null
        if (d.size < 200 || addr(d, 8) != SKR_PARENT) return null
        val expires = le(d, 104); if (expires != 0L && expires < System.currentTimeMillis() / 1000) return null
        return addr(d, 40)
    }

    /** The name a wallet picked as its own, if it still owns it. */
    suspend fun primary(wallet: String): String? {
        val d = account(pda(listOf("main_domain".toByteArray(), Base58.decode(wallet)), TLD_HOUSE)) ?: return null
        if (d.size < 44 || !d.copyOfRange(0, 8).contentEquals(MAIN_DOMAIN)) return null
        val tl = ByteBuffer.wrap(d, 40, 4).order(ByteOrder.LITTLE_ENDIAN).int; if (tl < 0 || 44 + tl + 4 > d.size) return null
        val tld = String(d, 44, tl); val nl = ByteBuffer.wrap(d, 44 + tl, 4).order(ByteOrder.LITTLE_ENDIAN).int
        if (tld != ".skr" || nl <= 0 || 48 + tl + nl > d.size) return null
        val name = String(d, 48 + tl, nl)
        return if (resolve(name) == wallet) "$name.skr" else null
    }

    /** The member number of a Seeker Genesis Token the wallet holds, or null. Token-2022 mints in the SGT group, as the official package checks them. */
    suspend fun genesis(owner: String): Long? {
        val l = rpc("getTokenAccountsByOwner", """["$owner",{"programId":"$TOKEN_2022"},{"encoding":"jsonParsed","commitment":"confirmed"}]""").getJSONObject("result").getJSONArray("value")
        val mints = (0 until l.length()).map { l.getJSONObject(it).getJSONObject("account").getJSONObject("data").getJSONObject("parsed").getJSONObject("info") }
            .filter { it.getJSONObject("tokenAmount").getString("amount") != "0" }.map { it.getString("mint") }.distinct().take(100)
        if (mints.isEmpty()) return null
        val v = rpc("getMultipleAccounts", """[${JSONArray(mints)},{"encoding":"base64","commitment":"confirmed"}]""").getJSONObject("result").getJSONArray("value")
        for (i in 0 until v.length()) {
            val a = v.optJSONObject(i) ?: continue
            if (a.getString("owner") != TOKEN_2022) continue
            member(Base64.getDecoder().decode(a.getJSONArray("data").getString(0)))?.let { return it }
        }
        return null
    }
    /** Reads a Token-2022 mint's extensions: a Seeker Genesis Token is a member of the SGT group whose metadata points at the group. */
    fun member(d: ByteArray): Long? {
        if (d.size < 166 || d[165].toInt() != 1) return null
        var at = 166; var group: String? = null; var meta: String? = null; var number: Long? = null
        while (at + 4 <= d.size) {
            val type = ByteBuffer.wrap(d, at, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xffff
            val len = ByteBuffer.wrap(d, at + 2, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xffff
            val start = at + 4; val end = start + len
            if (type == 0 || end > d.size) break
            if (type == 18 && len == 64) meta = addr(d, start + 32)
            if (type == 23 && len == 72) { group = addr(d, start + 32); number = le(d, start + 64) }
            at = end
        }
        return number.takeIf { group == SGT_GROUP && meta == SGT_GROUP }
    }

    suspend fun of(wallet: String): Seeker = Seeker(runCatching { primary(wallet) }.getOrNull(), runCatching { genesis(wallet) }.getOrNull())
}
