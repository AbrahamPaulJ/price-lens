package com.price_lens

import com.funkatronics.encoders.Base58
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.net.URLDecoder

/** A request to be paid, from a Solana Pay code: who gets it, how much, what it's for, and the shop's references.
 *  [lamports] is the exact amount the code asks for (1 SOL = 1,000,000,000 lamports), or null when the code has none. */
data class Ask(val to: String, val lamports: Long?, val label: String?, val message: String?, val token: String?,
               val reference: List<String> = emptyList(), val memo: String? = null) {
    val sol: Double? get() = lamports?.let { it.toDouble() / Pay.LAMPORTS }
}

object Pay {
    const val LAMPORTS = 1_000_000_000L
    /** What Solana charges to send one simple payment: 5,000 lamports. */
    const val FEE = 5_000L
    private val SYSTEM = ByteArray(32)
    private val MEMO = Base58.decode("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr")
    private val ADDRESS = Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$")

    fun isAddress(s: String) = ADDRESS.matches(s) && runCatching { Base58.decode(s).size }.getOrNull() == 32

    /** Reads "solana:<address>?amount=0.1&reference=<key>&label=Cafe&message=Latte&memo=Order%2042". A bare address is fine too.
     *  Follows the Solana Pay rules: the amount is in SOL with at most 9 decimals, and a code with a broken amount or reference is refused. */
    fun parse(text: String): Ask? {
        val t = text.trim()
        val body = if (t.startsWith("solana:", ignoreCase = true)) t.substring(7) else t
        val to = body.substringBefore('?')
        if (!isAddress(to)) return null
        val pairs = body.substringAfter('?', "").split('&').filter { '=' in it }.map { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        val q = pairs.toMap()
        val lamports = q["amount"]?.let { a ->
            val d = runCatching { BigDecimal(a) }.getOrNull() ?: return null
            if (d.signum() < 0 || d.stripTrailingZeros().scale() > 9) return null
            d.movePointRight(9).longValueExact().takeIf { it > 0 }
        }
        val refs = pairs.filter { it.first == "reference" }.map { it.second }
        if (refs.any { !isAddress(it) } || refs.distinct().size != refs.size || to in refs) return null
        return Ask(to, lamports, q["label"], q["message"], q["spl-token"], refs, q["memo"]?.takeIf { it.isNotEmpty() })
    }

    /** The code to show when you ask someone else to pay you. */
    fun link(to: String, sol: Double, label: String): String =
        "solana:$to?amount=${BigDecimal(sol).setScale(9, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()}&label=${java.net.URLEncoder.encode(label, "UTF-8").replace("+", "%20")}"

    private fun shortVec(out: ByteArrayOutputStream, n: Int) { var v = n; while (true) { val b = v and 0x7f; v = v ushr 7; if (v == 0) { out.write(b); return }; out.write(b or 0x80) } }

    /** An unsigned transaction that sends SOL, in Solana's own format: one empty signature, then the message. The wallet signs it.
     *  As Solana Pay asks: a memo, if any, comes first, and the shop's references ride on the transfer as read-only accounts,
     *  so the shop can find the payment. With no references and no memo it is byte for byte what @solana/web3.js makes. */
    fun transfer(from: String, to: String, lamports: Long, blockhash: String, reference: List<String> = emptyList(), memo: String? = null): ByteArray {
        val a = Base58.decode(from); val b = Base58.decode(to); val h = Base58.decode(blockhash); val refs = reference.map { Base58.decode(it) }
        require(a.size == 32 && b.size == 32 && h.size == 32 && lamports > 0 && refs.all { it.size == 32 })
        val same = a.contentEquals(b)
        require(refs.none { it.contentEquals(a) || it.contentEquals(b) } && reference.distinct().size == reference.size)
        // Accounts: the payer (signs, pays), the payee (receives), then read-only: the references and the programs.
        val keys = buildList { add(a); if (!same) add(b); addAll(refs); add(SYSTEM); if (memo != null) add(MEMO) }
        val m = ByteArrayOutputStream()
        m.write(1); m.write(0); m.write(keys.size - (if (same) 1 else 2)) // one signer, no read-only signers, then how many are read-only
        shortVec(m, keys.size); keys.forEach { m.write(it) }
        m.write(h)
        val toIndex = if (same) 0 else 1; val system = keys.indexOfFirst { it.contentEquals(SYSTEM) }
        shortVec(m, if (memo != null) 2 else 1)
        if (memo != null) { val text = memo.toByteArray(Charsets.UTF_8); m.write(keys.size - 1); shortVec(m, 0); shortVec(m, text.size); m.write(text) }
        m.write(system)
        shortVec(m, 2 + refs.size); m.write(0); m.write(toIndex); refs.indices.forEach { m.write((if (same) 1 else 2) + it) }
        val data = ByteArray(12); data[0] = 2 // "transfer"
        for (i in 0 until 8) data[4 + i] = (lamports ushr (8 * i)).toByte()
        shortVec(m, data.size); m.write(data)
        val out = ByteArrayOutputStream(); shortVec(out, 1); out.write(ByteArray(64)); out.write(m.toByteArray())
        return out.toByteArray()
    }
}
