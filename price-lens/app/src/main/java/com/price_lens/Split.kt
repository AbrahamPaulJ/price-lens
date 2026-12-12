package com.price_lens

import com.funkatronics.encoders.Base58
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.net.URLEncoder
import java.security.SecureRandom

/** One friend's share of a split bill: share [n] of the split's people, exactly [units] of the coin, and the fresh [reference]
 *  its code carries, so Price Lens can find that friend's payment on Solana. [payer] and [tx]: who paid it, once Solana
 *  confirmed a payment that matches. [note]: why a payment that named this share was not counted. */
data class Share(val n: Int, val units: Long, val reference: String, val payer: String? = null, val tx: String? = null, val note: String? = null) {
    val paid: Boolean get() = tx != null
}

/** A bill split between [people], paid to [to] (the connected wallet) on [net] ("devnet" or "mainnet") in [coin] ("SOL", or
 *  "USDC" at [mint]). [total] is the bill in the coin's smallest units at CoinGecko's price when the split was made ([money]
 *  in [currency]). [shares] are the friends' shares; when [includesMe], share 1 is the user's own and is not asked for.
 *  [rejected]: signatures already looked at that did not pay a share, so they are not fetched again. */
data class Split(val at: Long, val net: String, val to: String, val coin: String, val mint: String?, val decimals: Int,
                 val money: Double, val currency: String, val people: Int, val includesMe: Boolean, val total: Long,
                 val shares: List<Share>, val rejected: Set<String> = emptySet()) {
    val real: Boolean get() = net == "mainnet"
    val paidCount: Int get() = shares.count { it.paid }
    val done: Boolean get() = shares.all { it.paid }
    /** A share's part of the bill in the money it was priced in. */
    fun moneyOf(units: Long): Double = money * units / total
    fun exact(units: Long): String = BigDecimal.valueOf(units, decimals).stripTrailingZeros().toPlainString()
    /** The user's own share, when they are one of the people. */
    val mine: Long? get() = if (includesMe) total - shares.sumOf { it.units } else null
    fun link(s: Share): String = Splits.link(to, exact(s.units), mint, s.reference, "Share ${s.n} of $people")
}

/** Whether a transaction pays a share: [ok], who paid ([payer]), and if not, why. */
data class Verdict(val ok: Boolean, val payer: String?, val why: String)

object Splits {
    const val LABEL = "Price Lens split"
    const val PEOPLE_MIN = 2
    const val PEOPLE_MAX = 10
    private val random = SecureRandom()

    /** [total] cut into [people] whole shares that add up to exactly [total]: the first `total % people` shares get one unit more.
     *  Null when there are too few units for everyone to pay at least one, or the number of people is out of range. */
    fun cut(total: Long, people: Int): List<Long>? {
        if (people !in PEOPLE_MIN..PEOPLE_MAX || total < people) return null
        val each = total / people; val extra = total % people
        return List(people) { if (it < extra) each + 1 else each }
    }

    /** A fresh reference for a share's code: 32 random bytes as a Solana address. Nobody holds its key; it only marks the payment. */
    fun reference(): String = Base58.encodeToString(ByteArray(32).also { random.nextBytes(it) })

    /** A split: the friends' shares, each with its own reference. Share 1 is the user's when [includesMe]. */
    fun make(at: Long, net: String, to: String, coin: String, mint: String?, decimals: Int, money: Double, currency: String,
             people: Int, includesMe: Boolean, total: Long, reference: () -> String = ::reference): Split? {
        val parts = cut(total, people) ?: return null
        val shares = parts.mapIndexedNotNull { i, u -> if (includesMe && i == 0) null else Share(i + 1, u, reference()) }
        return Split(at, net, to, coin, mint, decimals, money, currency, people, includesMe, total, shares)
    }

    /** The Solana Pay link for one share: who is paid, exactly how much, in which coin, its reference, and what it is. */
    fun link(to: String, amount: String, mint: String?, reference: String, message: String): String {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return "solana:$to?amount=$amount" + (mint?.let { "&spl-token=$it" } ?: "") + "&reference=$reference&label=${enc(LABEL)}&message=${enc(message)}"
    }

    /** Every account a transaction names: its own keys (in jsonParsed form these already include accounts loaded from lookup
     *  tables), then, for the plain json form of a v0 transaction, the loaded ones, in Solana's order. */
    private fun keys(tx: JSONObject): List<String> {
        val a = tx.getJSONObject("transaction").getJSONObject("message").getJSONArray("accountKeys")
        val own = List(a.length()) { i -> a.optJSONObject(i)?.getString("pubkey") ?: a.getString(i) }
        if (a.length() > 0 && a.optJSONObject(0) != null) return own
        val l = tx.optJSONObject("meta")?.optJSONObject("loadedAddresses") ?: return own
        fun list(k: String) = l.optJSONArray(k)?.let { x -> List(x.length()) { x.getString(it) } }.orEmpty()
        return own + list("writable") + list("readonly")
    }

    /** A token balance (base units) of account number [index] in [mint] owned by [owner], from the transaction's balances before
     *  or after; 0 when the account had none of it (a new account). */
    private fun tokens(meta: JSONObject, which: String, index: Int, mint: String, owner: String): Long? {
        val l = meta.optJSONArray(which) ?: return 0
        for (i in 0 until l.length()) { val b = l.getJSONObject(i)
            if (b.getInt("accountIndex") != index) continue
            if (b.optString("mint") != mint || b.optString("owner") != owner) return null
            return b.getJSONObject("uiTokenAmount").getString("amount").toLongOrNull()
        }
        return 0
    }

    /** Whether a transaction pays a share: Solana [status] is "confirmed" or "finalized", the transaction succeeded, it names
     *  the share's [reference], and it pays at least [units] to [to]: in SOL, [to]'s own balance went up by that many lamports;
     *  in a coin ([mint]), [to]'s associated token account for exactly that coin went up by that many base units. */
    fun verify(status: String?, tx: JSONObject?, to: String, units: Long, mint: String?, reference: String): Verdict {
        if (status != "confirmed" && status != "finalized") return Verdict(false, null, "not confirmed yet")
        val meta = tx?.optJSONObject("meta") ?: return Verdict(false, null, "Solana has no record of it yet")
        val keys = keys(tx)
        val payer = keys.firstOrNull()
        if (!meta.isNull("err")) return Verdict(false, payer, "A payment with this code failed on Solana, so it isn't counted.")
        if (reference !in keys) return Verdict(false, payer, "That payment doesn't carry this share's code.")
        val got: Long = if (mint == null) {
            val i = keys.indexOf(to)
            if (i < 0) return Verdict(false, payer, "A payment with this code went to another address, so it isn't counted.")
            val pre = meta.getJSONArray("preBalances").getLong(i); val post = meta.getJSONArray("postBalances").getLong(i)
            post - pre
        } else {
            val i = keys.indexOf(Tokens.ata(to, mint))
            if (i < 0) return Verdict(false, payer, "A payment with this code didn't reach your ${if (mint == Tokens.USDC || mint == Tokens.DEVNET_USDC) "USDC" else "coin"} account, so it isn't counted.")
            val pre = tokens(meta, "preTokenBalances", i, mint, to); val post = tokens(meta, "postTokenBalances", i, mint, to)
            if (pre == null || post == null) return Verdict(false, payer, "A payment with this code was in another coin, so it isn't counted.")
            post - pre
        }
        if (got < units) return Verdict(false, payer, "A payment with this code paid less than the share, so it isn't counted.")
        return Verdict(true, payer, "paid")
    }

    fun save(s: Split): String = JSONObject().put("at", s.at).put("net", s.net).put("to", s.to).put("coin", s.coin).put("mint", s.mint ?: "")
        .put("decimals", s.decimals).put("money", s.money).put("currency", s.currency).put("people", s.people).put("me", s.includesMe).put("total", s.total)
        .put("shares", JSONArray().also { a -> s.shares.forEach { x -> a.put(JSONObject().put("n", x.n).put("units", x.units).put("ref", x.reference)
            .put("payer", x.payer ?: "").put("tx", x.tx ?: "").put("note", x.note ?: "")) } })
        .put("rejected", JSONArray(s.rejected.toList())).toString()

    fun load(text: String?): Split? = runCatching {
        val o = JSONObject(text ?: return null); val a = o.getJSONArray("shares"); val r = o.optJSONArray("rejected")
        Split(o.getLong("at"), o.getString("net"), o.getString("to"), o.getString("coin"), o.optString("mint").ifEmpty { null }, o.getInt("decimals"),
            o.getDouble("money"), o.getString("currency"), o.getInt("people"), o.getBoolean("me"), o.getLong("total"),
            List(a.length()) { a.getJSONObject(it).let { x -> Share(x.getInt("n"), x.getLong("units"), x.getString("ref"), x.optString("payer").ifEmpty { null },
                x.optString("tx").ifEmpty { null }, x.optString("note").ifEmpty { null }) } },
            if (r == null) emptySet() else List(r.length()) { r.getString(it) }.toSet())
    }.getOrNull()
}
