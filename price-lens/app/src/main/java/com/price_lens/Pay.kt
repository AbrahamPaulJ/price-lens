package com.price_lens

import com.funkatronics.encoders.Base58
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.net.URLDecoder

/** A request to be paid, from a Solana Pay code: who gets it, how much SOL, and what it's for. */
data class Ask(val to: String, val sol: Double?, val label: String?, val message: String?, val token: String?)

object Pay {
    const val LAMPORTS = 1_000_000_000L
    private val SYSTEM = ByteArray(32)

    /** Reads "solana:<address>?amount=0.1&label=Cafe&message=Latte". A bare address is fine too. */
    fun parse(text: String): Ask? {
        val t = text.trim()
        val body = if (t.startsWith("solana:", ignoreCase = true)) t.substring(7) else t
        val to = body.substringBefore('?')
        if (!Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$").matches(to) || runCatching { Base58.decode(to).size }.getOrNull() != 32) return null
        val q = body.substringAfter('?', "").split('&').filter { '=' in it }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        return Ask(to, q["amount"]?.toDoubleOrNull()?.takeIf { it > 0 }, q["label"], q["message"], q["spl-token"])
    }

    /** The code to show when you ask someone else to pay you. */
    fun link(to: String, sol: Double, label: String): String =
        "solana:$to?amount=${BigDecimal(sol).setScale(9, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()}&label=${java.net.URLEncoder.encode(label, "UTF-8").replace("+", "%20")}"

    private fun shortVec(out: ByteArrayOutputStream, n: Int) { var v = n; while (true) { val b = v and 0x7f; v = v ushr 7; if (v == 0) { out.write(b); return }; out.write(b or 0x80) } }

    /** An unsigned transaction that sends SOL, in Solana's own format: one empty signature, then the message. The wallet signs it. */
    fun transfer(from: String, to: String, lamports: Long, blockhash: String): ByteArray {
        val a = Base58.decode(from); val b = Base58.decode(to); val h = Base58.decode(blockhash)
        require(a.size == 32 && b.size == 32 && h.size == 32 && lamports > 0)
        val m = ByteArrayOutputStream()
        m.write(1); m.write(0); m.write(1) // one signer, no read-only signers, one read-only account (the System Program)
        val same = a.contentEquals(b)
        shortVec(m, if (same) 2 else 3); m.write(a); if (!same) m.write(b); m.write(SYSTEM)
        m.write(h)
        shortVec(m, 1); m.write(if (same) 1 else 2) // the System Program
        shortVec(m, 2); m.write(0); m.write(if (same) 0 else 1)
        val data = ByteArray(12); data[0] = 2 // "transfer"
        for (i in 0 until 8) data[4 + i] = (lamports ushr (8 * i)).toByte()
        shortVec(m, data.size); m.write(data)
        val out = ByteArrayOutputStream(); shortVec(out, 1); out.write(ByteArray(64)); out.write(m.toByteArray())
        return out.toByteArray()
    }
}
