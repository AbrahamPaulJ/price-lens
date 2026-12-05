package com.price_lens

import java.util.Locale

/** A price the camera read: how much, in which money, and the text it came from.
 *  `guessed`: the price had no money of its own (a bare "$" or none), so we used the money of where the phone is set. */
data class Seen(val amount: Double, val currency: String, val text: String, val sure: Boolean, val guessed: Boolean = false)

/** Reads prices out of whatever text the camera sees: "$6.50", "€12,90", "1.234,56 kr", "Rs 200", "AUD 15". */
object Prices {
    /** Longest first, so "A$" wins over "$". `null` means "the money of where you are". */
    private val MARKS: List<Pair<String, String?>> = listOf(
        "NZ$" to "nzd", "HK$" to "hkd", "US$" to "usd", "AU$" to "aud", "A$" to "aud", "C$" to "cad", "S$" to "sgd", "R$" to "brl",
        "€" to "eur", "£" to "gbp", "₹" to "inr", "₩" to "krw", "₱" to "php", "฿" to "thb", "₫" to "vnd", "₺" to "try", "₪" to "ils", "₦" to "ngn", "₴" to "uah",
        "zł" to "pln", "Rs" to "inr", "Rp" to "idr", "RM" to "myr", "¥" to "jpy", "円" to "jpy", "元" to "cny", "kr" to null, "$" to null,
    )
    private val CODES = setOf("usd", "aud", "eur", "gbp", "jpy", "inr", "cad", "chf", "cny", "hkd", "sgd", "nzd", "krw", "idr", "php", "thb", "myr", "vnd", "twd", "brl", "mxn", "ars", "clp", "zar", "ngn", "aed", "sar", "ils", "try", "pln", "czk", "huf", "dkk", "nok", "sek", "uah", "pkr", "bdt", "lkr", "kwd", "bhd", "gel", "mmk", "rub")
    private val NUMBER = Regex("""\d{1,3}(?:[.,  ]\d{3})+(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?""")

    /** The money of the place the phone is set to, if CoinGecko prices coins in it. */
    fun local(locale: Locale = Locale.getDefault()): String =
        runCatching { java.util.Currency.getInstance(locale).currencyCode.lowercase() }.getOrNull()?.takeIf { it in CODES } ?: "usd"

    /** "1.234,56" → 1234.56, "1,200" → 1200, "12,90" → 12.9, "6.5" → 6.5. */
    fun number(s: String): Double? {
        val t = s.replace(" ", "").replace(" ", "")
        val dot = t.lastIndexOf('.'); val comma = t.lastIndexOf(',')
        val cut = maxOf(dot, comma)
        val whole: String; val part: String
        if (cut < 0) { whole = t; part = "" }
        else if (dot >= 0 && comma >= 0) { whole = t.substring(0, cut); part = t.substring(cut + 1) }
        else if (t.length - cut - 1 == 3 && t.count { it == t[cut] } >= 1 && !(t.count { it == t[cut] } == 1 && t.substring(0, cut).length > 3)) { whole = t; part = "" } // "1,200": a thousands mark
        else { whole = t.substring(0, cut); part = t.substring(cut + 1) }
        val w = whole.filter { it.isDigit() }
        if (w.isEmpty()) return null
        return "$w.${part.ifEmpty { "0" }}".toDoubleOrNull()
    }

    /** Every price in the text, the surest first. A bare number only counts when it has cents, like a price tag. */
    fun read(text: String, home: String = local()): List<Seen> {
        val out = mutableListOf<Seen>()
        for (m in NUMBER.findAll(text)) {
            // Only what is on the same line counts: "¥1,200" above "Rs 60" must not borrow the "Rs".
            val before = text.substring(maxOf(0, m.range.first - 4), m.range.first).substringAfterLast('\n').trimEnd()
            val after = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 5)).substringBefore('\n').trimStart()
            val amount = number(m.value) ?: continue
            if (amount <= 0 || amount > 1e9) continue
            val code = Regex("^([A-Za-z]{3})\\b").find(after)?.groupValues?.get(1)?.lowercase()?.takeIf { it in CODES }
                ?: Regex("\\b([A-Za-z]{3})$").find(before)?.groupValues?.get(1)?.lowercase()?.takeIf { it in CODES }
            // "0.02 SOL" is an amount of a coin, not a price in money.
            if (code == null && Regex("^(SOL|USDC|USDT|BTC|ETH|SKR|BONK|JUP|lamports)\\b", RegexOption.IGNORE_CASE).containsMatchIn(after)) continue
            val mark = MARKS.firstOrNull { before.endsWith(it.first) } ?: MARKS.firstOrNull { after.startsWith(it.first) } // a sign before the number wins
            val currency = code ?: mark?.let { it.second ?: home }
            val cents = Regex("[.,]\\d{2}$").containsMatchIn(m.value)
            if (currency == null && !cents) continue
            out += Seen(amount, currency ?: home, (if (mark != null && before.endsWith(mark.first)) mark.first else "") + m.value + (code?.let { " " + it.uppercase() } ?: ""), currency != null, guessed = code == null && (mark == null || mark.second == null))
        }
        // A blurry frame can lose the "€" of "€12,90": drop a guessed price when the same amount was read with its money.
        val printed = out.filter { !it.guessed }.map { it.amount }.toSet()
        return out.filter { !it.guessed || it.amount !in printed }.distinctBy { it.amount to it.currency }.sortedByDescending { it.sure }
    }
}
