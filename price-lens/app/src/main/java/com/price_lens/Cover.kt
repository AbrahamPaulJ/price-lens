package com.price_lens

import kotlin.math.abs

/** One coin of the wallet against the price on screen: you hold [have] of it, the price takes [need] of it (at CoinGecko's
 *  price now; for SOL the network fee is added). [move30]: CoinGecko's 30-day change in percent (null when it gives none).
 *  [steady]: a digital dollar. [thin]: CoinGecko counts it a small coin (market cap under US$50M, or none). */
data class Cover(val id: String, val symbol: String, val have: Double, val need: Double, val move30: Double?, val steady: Boolean = false, val thin: Boolean = false) {
    val covers: Boolean get() = need > 0 && have >= need
    val shortBy: Double get() = (need - have).coerceAtLeast(0.0)
    /** How much of the price this coin covers, 0 to 1. */
    val part: Float get() = if (need <= 0) 0f else (have / need).toFloat().coerceIn(0f, 1f)
    /** How far the coin moved in 30 days, whichever way: a digital dollar counts as not at all; unknown counts as the most. */
    val swing: Double get() = if (steady) 0.0 else move30?.let { abs(it) } ?: Double.MAX_VALUE
}

/** "Which of my coins covers this?" The order is decided by CoinGecko's numbers: each coin's price now (is there enough of
 *  it), its 30-day move (the steadier one first) and, for a small coin, that it is small (it goes after the others). */
object Covers {
    const val FEE_SOL = 0.000005

    /** What the wallet holds, by CoinGecko coin id. SOL is the balance Solana gives for the network in use. On the main
     *  network the other coins are the ones CoinGecko sees in the wallet; on devnet only test USDC is counted (CoinGecko has
     *  no devnet data, and real coins cannot pay a devnet code). */
    fun holdings(mainnet: Boolean, solLamports: Long?, held: List<Held>, devnetUsdc: Double?): Map<String, Double> {
        val m = LinkedHashMap<String, Double>()
        if (solLamports != null) m["solana"] = solLamports / 1e9
        if (mainnet) held.filter { it.id != "solana" && it.amount > 0 }.forEach { m[it.id] = it.amount }
        else if (devnetUsdc != null) m[Tokens.USDC_ID] = devnetUsdc
        return m
    }

    /** One coin against a price of [amount] in a money in which one coin costs [each]. Null when there is no price. */
    fun of(id: String, symbol: String, have: Double, amount: Double, each: Double?, move30: Double?, thin: Boolean = false): Cover? {
        if (each == null || each <= 0 || amount <= 0) return null
        return Cover(id, symbol, have, amount / each + (if (id == "solana") FEE_SOL else 0.0), move30, id == Tokens.USDC_ID, thin)
    }

    /** Best first: a coin that covers the price before one that does not; then a coin that is not small before a small one;
     *  then the steadier 30-day move; among coins that fall short, the one that covers most of it. */
    fun rank(l: List<Cover>): List<Cover> = l.sortedWith(compareBy<Cover>({ !it.covers }, { it.thin }, { if (it.covers) it.swing else -it.part.toDouble() }, { it.symbol }))

    /** One plain line that says why the first coin is first. Null for an empty list. */
    fun why(ranked: List<Cover>, test: Boolean = false): String? {
        val coinsWord = if (test) "test coins" else "coins"
        val best = ranked.firstOrNull() ?: return null
        val sym = best.symbol.uppercase(); val enough = ranked.count { it.covers }
        return when {
            enough == 0 -> if (ranked.size == 1) "Your $sym does not cover this price: short by ${coins(best.shortBy)} $sym."
                else "None of your $coinsWord covers this price. $sym comes closest: short by ${coins(best.shortBy)} $sym."
            enough == 1 -> if (ranked.size == 1) "Your $sym covers this price." else "Only your $sym covers this price."
            best.steady -> "$sym first: it covers this price and holds its value (a digital dollar)."
            best.move30 != null -> "$sym first: of your $enough $coinsWord that cover this price, it moved least in 30 days (${Trends.pct(best.move30)}, CoinGecko)."
            else -> "$sym first: it covers this price."
        }
    }
}
