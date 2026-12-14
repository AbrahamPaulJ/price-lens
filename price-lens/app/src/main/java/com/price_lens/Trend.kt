package com.price_lens

import org.json.JSONArray
import org.json.JSONObject

/** How a coin moved, in one money: its change over 7 and 30 days (percent; null when CoinGecko gives none) and its last 7 days
 *  as about 40 prices, oldest first. */
data class Move(val change7d: Double?, val change30d: Double?, val spark: List<Double>)

/** CoinGecko's moves for the coins on screen in [currency], and SOL's price in that money once a day for 30 days, then now
 *  ([solMonth]: unix seconds to price, oldest first; empty when CoinGecko gave none). [at]: when our server answered. */
data class Trend(val at: Long, val currency: String, val coins: Map<String, Move>, val solMonth: List<Pair<Long, Double>>) {
    companion object {
        fun from(o: JSONObject): Trend {
            val c = o.getJSONObject("coins")
            val coins = c.keys().asSequence().associateWith { id ->
                val x = c.getJSONObject(id)
                Move(x.num("change_7d"), x.num("change_30d"), x.optJSONArray("spark").doubles())
            }
            val m = o.optJSONArray("sol_30d")
            val month = if (m == null) emptyList() else List(m.length()) { m.getJSONArray(it).let { p -> p.getLong(0) to p.getDouble(1) } }.filter { it.second > 0 }
            return Trend(o.getLong("at"), o.getString("currency"), coins, month)
        }
        private fun JSONObject.num(k: String) = if (isNull(k)) null else optDouble(k).takeIf { it.isFinite() }
        private fun JSONArray?.doubles() = if (this == null) emptyList() else List(length()) { optDouble(it) }.filter { it.isFinite() }
    }
}

/** A token the wallet holds, as CoinGecko's onchain data sees it: its market cap in US dollars (null when CoinGecko has none),
 *  whether that makes it small (none, or under US$50M), and its top pool's money, if CoinGecko lists one. */
data class Depth(val address: String, val symbol: String?, val marketCapUsd: Double?, val small: Boolean, val pool: String?, val dex: String?, val poolUsd: Double?) {
    companion object {
        fun list(a: JSONArray): List<Depth> = List(a.length()) { i ->
            val o = a.getJSONObject(i); val p = o.optJSONObject("pool")
            Depth(o.getString("address"), o.optString("symbol").ifEmpty { null }, if (o.isNull("market_cap_usd")) null else o.optDouble("market_cap_usd"),
                o.optBoolean("small"), p?.optString("name")?.ifEmpty { null }, p?.takeUnless { it.isNull("dex") }?.optString("dex")?.ifEmpty { null },
                p?.optDouble("reserve_usd")?.takeIf { it.isFinite() && it > 0 })
        }
    }
    /** The line under the coin, or null when there is nothing true to say: only for a small coin with a pool CoinGecko lists. */
    fun line(): String? {
        val usd = poolUsd?.takeIf { small } ?: return null
        val where = listOfNotNull(pool, dex?.let { Trends.dexName(it) }).joinToString(" on ")
        return "Its top pool${if (where.isEmpty()) "" else " ($where)"} holds ${Trends.usdShort(usd)}: selling much of it would move the price."
    }
}

object Trends {
    /** What the price would have cost in SOL at the first day of the month CoinGecko gave, and what it costs now (at [solNow],
     *  the same SOL price the list above uses). Null when there is no month or no price. */
    fun month(amount: Double, month: List<Pair<Long, Double>>, solNow: Double?): Triple<Long, Double, Double>? {
        val (t, then) = month.firstOrNull() ?: return null
        val now = solNow ?: month.last().second
        if (amount <= 0 || then <= 0 || now <= 0) return null
        return Triple(t, amount / then, amount / now)
    }

    /** The same price in SOL then and now, in plain words: "42% dearer in SOL than on Nov 15", "9% cheaper in SOL than on
     *  Nov 15", "costs the same in SOL as on Nov 15". [day] is how the first day of the month is written. */
    fun monthWords(then: Double, now: Double, day: String): String? {
        if (then <= 0 || now <= 0) return null
        val pct = (now - then) / then * 100
        return when { pct >= 0.5 -> "%.0f%% dearer in SOL than on %s".format(pct, day); pct <= -0.5 -> "%.0f%% cheaper in SOL than on %s".format(-pct, day); else -> "costs the same in SOL as on $day" }
    }

    /** SOL's price at [t] (unix seconds), read off the month's line between the two days around it. Null outside the month. */
    fun at(month: List<Pair<Long, Double>>, t: Long): Double? {
        if (month.size < 2 || t < month.first().first || t > month.last().first) return null
        val i = month.indexOfLast { it.first <= t }.coerceIn(0, month.size - 2)
        val (t0, p0) = month[i]; val (t1, p1) = month[i + 1]
        return if (t1 == t0) p1 else p0 + (p1 - p0) * (t - t0).toDouble() / (t1 - t0)
    }

    /** "US$12k", "US$1.7M", "US$850": short, as a line on a phone needs. */
    fun usdShort(x: Double): String = when {
        x >= 1e9 -> "US$%.1fB".format(java.util.Locale.US, x / 1e9).replace(".0B", "B")
        x >= 1e6 -> "US$%.1fM".format(java.util.Locale.US, x / 1e6).replace(".0M", "M")
        x >= 1e4 -> "US$%.0fk".format(java.util.Locale.US, x / 1e3)
        x >= 1e3 -> "US$%.1fk".format(java.util.Locale.US, x / 1e3).replace(".0k", "k")
        else -> "US$%.0f".format(java.util.Locale.US, x)
    }

    /** "+3.2%", "-31.0%". */
    fun pct(x: Double): String = (if (x >= 0) "+" else "") + "%.1f".format(x) + "%"

    /** CoinGecko's dex ids as people know them: "raydium" is Raydium, "orca" Orca. */
    fun dexName(id: String): String = id.split('-', '_').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
}
