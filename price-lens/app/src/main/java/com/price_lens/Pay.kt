package com.price_lens

import com.funkatronics.encoders.Base58
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.net.URLDecoder

/** A request to be paid, from a Solana Pay code: who gets it, how much, what it's for, and the shop's references.
 *  [lamports] is the exact amount of SOL the code asks for (1 SOL = 1,000,000,000 lamports), or null when the code has none
 *  or asks for a coin. [token] is the coin's address when the code asks for one (`spl-token`); then [amount] is how many
 *  of that coin, exactly as written, checked against the coin's decimals once the coin is known. */
data class Ask(val to: String, val lamports: Long?, val label: String?, val message: String?, val token: String?,
               val reference: List<String> = emptyList(), val memo: String? = null, val amount: BigDecimal? = null) {
    val sol: Double? get() = lamports?.let { it.toDouble() / Pay.LAMPORTS }
    /** Whether the code says how much to pay, in SOL or in its coin. */
    val hasAmount: Boolean get() = lamports != null || amount != null
}

/** One instruction of a transaction: its program, its accounts (address, signs, writable), and its data. */
class Ix(val program: String, val keys: List<Triple<String, Boolean, Boolean>>, val data: ByteArray)

object Pay {
    const val LAMPORTS = 1_000_000_000L
    /** What Solana charges to send one simple payment: 5,000 lamports. */
    const val FEE = 5_000L
    private val SYSTEM = ByteArray(32)
    private val MEMO = Base58.decode("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr")
    private val ADDRESS = Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$")
    /** A Solana Pay amount: plain digits with an optional decimal part. No sign, no exponent ("1e3"), as the rules ask. */
    private val AMOUNT = Regex("^(\\d+(\\.\\d*)?|\\.\\d+)$")

    fun isAddress(s: String) = ADDRESS.matches(s) && runCatching { Base58.decode(s).size }.getOrNull() == 32

    /** Reads "solana:<address>?amount=0.1&reference=<key>&label=Cafe&message=Latte&memo=Order%2042". A bare address is fine too.
     *  Follows the Solana Pay rules: the amount is in SOL with at most 9 decimals, and a code with a broken amount or reference is refused.
     *  With `spl-token=<coin address>` the amount is in that coin; its decimals are checked once the coin is known. */
    fun parse(text: String): Ask? {
        val t = text.trim()
        val body = if (t.startsWith("solana:", ignoreCase = true)) t.substring(7) else t
        val to = body.substringBefore('?')
        if (!isAddress(to)) return null
        // A code with a broken %-escape is refused, not a crash: the camera reads whatever is put in front of it.
        val pairs = runCatching { body.substringAfter('?', "").split('&').filter { '=' in it }.map { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") } }.getOrNull() ?: return null
        val q = pairs.toMap()
        val amount = q["amount"]?.let { a ->
            if (!AMOUNT.matches(a)) return null
            val d = runCatching { BigDecimal(a) }.getOrNull() ?: return null
            if (d.signum() < 0 || d.stripTrailingZeros().scale() > 9) return null
            d.takeIf { it.signum() > 0 }
        }
        val refs = pairs.filter { it.first == "reference" }.map { it.second }
        if (refs.any { !isAddress(it) } || refs.distinct().size != refs.size || to in refs) return null
        val token = q["spl-token"]
        if (token != null && (!isAddress(token) || token == to || token in refs || pairs.count { it.first == "spl-token" } > 1)) return null
        // More SOL than a 64-bit count of lamports can hold is a broken code, refused like the others (it used to crash).
        val lamports = if (token == null && amount != null) runCatching { amount.movePointRight(9).longValueExact() }.getOrNull() ?: return null else null
        return Ask(to, lamports, q["label"], q["message"], token, refs,
            q["memo"]?.takeIf { it.isNotEmpty() }, if (token != null) amount else null)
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

    /** Orders addresses as @solana/web3.js does (`localeCompare` in English, lower case first): ignoring case first, digits
     *  before letters; then, at the first letter that differs only in case, lower case first. Checked against web3.js on
     *  180,000 pairs (research/token-check.mjs sort). */
    val ORDER = Comparator<String> { x, y ->
        val p = x.lowercase().compareTo(y.lowercase())
        if (p != 0) p else x.indices.firstOrNull { x[it] != y[it] }?.let { if (x[it].isLowerCase()) -1 else 1 } ?: 0
    }

    /** An unsigned legacy transaction, compiled the way @solana/web3.js compiles one: every account once (flags merged),
     *  signers first, then writable, then by [ORDER]; the payer in front; one empty signature per signer. */
    fun compile(payer: String, instructions: List<Ix>, blockhash: String): ByteArray {
        val h = Base58.decode(blockhash); require(h.size == 32)
        val metas = LinkedHashMap<String, Pair<Boolean, Boolean>>()
        fun add(k: String, signer: Boolean, writable: Boolean) { require(isAddress(k));val o = metas[k]; metas[k] = ((o?.first ?: false) || signer) to ((o?.second ?: false) || writable) }
        instructions.forEach { i -> i.keys.forEach { (k, s, w) -> add(k, s, w) } }
        instructions.map { it.program }.distinct().forEach { add(it, false, false) }
        add(payer, true, true)
        val keys = metas.keys.sortedWith(compareBy<String>({ !metas[it]!!.first }, { !metas[it]!!.second }).then(ORDER)).let { l -> listOf(payer) + (l - payer) }
        val signers = keys.count { metas[it]!!.first }
        val m = ByteArrayOutputStream()
        m.write(signers); m.write(keys.count { metas[it]!!.first && !metas[it]!!.second }); m.write(keys.count { !metas[it]!!.first && !metas[it]!!.second })
        shortVec(m, keys.size); keys.forEach { m.write(Base58.decode(it)) }
        m.write(h)
        shortVec(m, instructions.size)
        for (i in instructions) {
            m.write(keys.indexOf(i.program)); shortVec(m, i.keys.size); i.keys.forEach { m.write(keys.indexOf(it.first)) }
            shortVec(m, i.data.size); m.write(i.data)
        }
        val out = ByteArrayOutputStream(); shortVec(out, signers); repeat(signers) { out.write(ByteArray(64)) }; out.write(m.toByteArray())
        return out.toByteArray()
    }

    /** The token program's `transfer_checked` (instruction 12): [units] of the coin at [mint], from [source] to [destination]
     *  (both token accounts), signed by [owner]. Its data is 12, the amount as 8 little-endian bytes, then the coin's decimals,
     *  so the token program refuses it if the coin's decimals are not the ones we checked. Shop references ride on it read-only. */
    fun transferChecked(source: String, mint: String, destination: String, owner: String, units: Long, decimals: Int,
                        program: String = Tokens.TOKEN, reference: List<String> = emptyList()): Ix {
        require(units > 0 && decimals in 0..255)
        val data = ByteArray(10); data[0] = 12
        for (i in 0 until 8) data[1 + i] = (units ushr (8 * i)).toByte()
        data[9] = decimals.toByte()
        return Ix(program, listOf(Triple(source, false, true), Triple(mint, false, false), Triple(destination, false, true), Triple(owner, true, false)) +
            reference.map { Triple(it, false, false) }, data)
    }

    /** An unsigned transaction that pays [units] of a coin (USDC) from [from]'s token account to [to]'s, as Solana Pay's own
     *  library builds it: the memo first, if any, then `transfer_checked` carrying the shop's references. Byte for byte what
     *  @solana/web3.js and @solana/spl-token make (research/token-check.mjs). The payee's token account must already exist. */
    fun tokenTransfer(from: String, to: String, mint: String, decimals: Int, units: Long, blockhash: String,
                      reference: List<String> = emptyList(), memo: String? = null, program: String = Tokens.TOKEN): ByteArray {
        require(listOf(from, to, mint).all { isAddress(it) } && from != to && reference.none { it == from || it == to || it == mint } && reference.distinct().size == reference.size)
        val pay = transferChecked(Tokens.ata(from, mint, program), mint, Tokens.ata(to, mint, program), from, units, decimals, program, reference)
        val note = memo?.let { Ix("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr", emptyList(), it.toByteArray(Charsets.UTF_8)) }
        return compile(from, listOfNotNull(note, pay), blockhash)
    }
}
