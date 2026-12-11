package com.price_lens

import com.funkatronics.encoders.Base58
import org.json.JSONObject
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What CoinGecko says about a coin's address on Solana's main network (asked through our server, which holds the key).
 *  [coinAddress] is the Solana address CoinGecko lists for the coin [coingeckoId]: a copy can borrow a name, not this. */
data class Listed(val address: String, val listed: Boolean, val name: String?, val symbol: String?, val decimals: Int?,
                  val coingeckoId: String?, val coinAddress: String?, val priceUsd: Double?, val freeze: String?) {
    companion object {
        fun from(o: JSONObject) = Listed(o.getString("address"), o.optBoolean("listed"), o.str("name"), o.str("symbol"),
            o.takeUnless { it.isNull("decimals") }?.optInt("decimals", -1)?.takeIf { it >= 0 }, o.str("coingecko_coin_id"), o.str("coin_address"),
            o.takeUnless { it.isNull("price_usd") }?.optDouble("price_usd")?.takeIf { !it.isNaN() }, o.str("freeze_authority"))
        private fun JSONObject.str(k: String) = if (isNull(k)) null else optString(k).ifEmpty { null }
    }
}

/** Whether Price Lens will pay a code that asks for the coin at [mint], and why. [by] says which check decided:
 *  "CoinGecko" on Solana's main network, "Price Lens's devnet list" on devnet (CoinGecko has no devnet data). */
data class CoinCheck(val mint: String, val ok: Boolean, val symbol: String, val name: String, val decimals: Int, val by: String, val say: String)

/** A token account as Solana stores it: which coin, whose, how many base units, and whether the coin's maker froze it. */
data class TokenAccount(val mint: String, val owner: String, val amount: Long, val frozen: Boolean)

/** Coins a Solana Pay code can ask for. For now that is USDC: the one CoinGecko lists on the main network, and Circle's test
 *  USDC on devnet. Anything else, including a coin that only borrows the name, is refused before the wallet is asked. */
object Tokens {
    const val TOKEN = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    const val TOKEN_2022 = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
    const val ATA = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"
    /** USD Coin on Solana's main network, as CoinGecko lists it (`/coins/usd-coin`, platforms.solana; checked 2026-12-11).
     *  The payment check asks CoinGecko, and CoinGecko's answer must also name this address: if our server were ever made
     *  to lie (say, calling a dearer coin "usd-coin"), the two would disagree and nothing would be paid. */
    const val USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    /** Circle's test USDC on devnet (6 decimals, classic token program; checked on devnet 2026-12-11). CoinGecko has no devnet
     *  data, so on devnet this list is the check, and the screen says so. */
    const val DEVNET_USDC = "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU"
    const val USDC_ID = "usd-coin"
    private const val DEVNET_LIST = "Price Lens's devnet list"

    fun short(a: String) = "${a.take(4)}…${a.takeLast(4)}"

    /** The wallet's associated token account for a coin: where its coins of that kind live. */
    fun ata(owner: String, mint: String, program: String = TOKEN): String =
        Seekers.pda(listOf(Base58.decode(owner), Base58.decode(program), Base58.decode(mint)), ATA)

    /** The exact amount in the coin's smallest units, or null when the amount has more decimals than the coin has. */
    fun units(amount: BigDecimal, decimals: Int): Long? =
        if (amount.signum() <= 0 || amount.stripTrailingZeros().scale() > decimals) null
        else runCatching { amount.movePointRight(decimals).longValueExact() }.getOrNull()

    private fun no(mint: String, say: String, symbol: String = "?", name: String = "an unknown coin", decimals: Int = 0, by: String = "CoinGecko") =
        CoinCheck(mint, false, symbol, name, decimals, by, say)

    /** Decides from what is known about the coin: on devnet the list, on the main network CoinGecko's answer ([listed]). */
    fun judge(mint: String, mainnet: Boolean, listed: Listed?): CoinCheck {
        if (!mainnet) return when (mint) {
            DEVNET_USDC -> CoinCheck(mint, true, "USDC", "Devnet test USDC", 6, DEVNET_LIST,
                "Devnet test USDC (Circle's devnet coin ${short(mint)}), matched against Price Lens's own list: CoinGecko only covers Solana's main network, where this check asks CoinGecko.")
            USDC -> no(mint, "This code asks for real USDC on Solana's main network, but Price Lens is on devnet. Switch to real money to pay it.", "USDC", "USD Coin", 6, DEVNET_LIST)
            else -> no(mint, "On devnet Price Lens only pays Circle's test USDC, and this code asks for another coin (${short(mint)}). Nothing was sent.", by = DEVNET_LIST)
        }
        if (mint == DEVNET_USDC) return no(mint, "This code asks for devnet test USDC, but Price Lens is on real money. Switch to devnet to pay it.", "USDC", "Devnet test USDC", 6)
        val l = listed ?: return no(mint, "CoinGecko couldn't be asked about this coin, so Price Lens won't pay it. Nothing was sent.")
        val name = l.name ?: "an unknown coin"; val symbol = l.symbol ?: "?"
        val copy = listOf(l.name, l.symbol).any { it != null && (it.contains("USDC", true) || it.contains("USD Coin", true)) }
        val isUsdc = l.coingeckoId == USDC_ID && l.address == mint && l.coinAddress == mint
        return when {
            // The answer must be about the address that was asked.
            l.address != mint -> no(mint, "The coin check answered about another address, so Price Lens won't pay this code. Nothing was sent.")
            !l.listed -> no(mint, "CoinGecko doesn't know the coin this code asks for (${short(mint)}). Price Lens won't pay it. Nothing was sent.")
            !isUsdc && (copy || l.coingeckoId == USDC_ID) ->
                no(mint, "This coin is called $symbol, but it is not the USD Coin CoinGecko lists (${short(USDC)}). It may be a copy. Price Lens won't pay it. Nothing was sent.", symbol, name)
            !isUsdc -> no(mint, "Price Lens pays codes in SOL or USDC for now, and this one asks for $name ($symbol). Nothing was sent.", symbol, name)
            mint != USDC -> no(mint, "CoinGecko's answer names ${short(mint)} as USD Coin, but the USD Coin Price Lens knows is ${short(USDC)}. The two must agree, so Price Lens won't pay it. Nothing was sent.", symbol, name)
            l.decimals != null && l.decimals !in 0..18 -> no(mint, "CoinGecko's answer gives this coin ${l.decimals} decimals, which can't be right, so the amount can't be checked. Nothing was sent.", symbol, name)
            l.decimals == null -> no(mint, "CoinGecko doesn't say how many decimals this coin has, so the amount can't be checked. Nothing was sent.", symbol, name)
            else -> CoinCheck(mint, true, symbol, name, l.decimals, "CoinGecko", "$name: the one CoinGecko lists for Solana (${short(mint)}).")
        }
    }

    /** Whether a check was made for the network now being paid: a devnet check never lets a real payment through, or the other way round. */
    fun forNetwork(c: CoinCheck, mainnet: Boolean): Boolean = (c.by != DEVNET_LIST) == mainnet

    /** A price in money turned into the coin's smallest units at [price] (money for one coin), rounded to the nearest unit.
     *  Null when there is no usable price or the result is not a positive amount that fits: never a guess. */
    fun unitsFor(money: Double, price: Double?, decimals: Int): Long? {
        if (price == null || !price.isFinite() || price <= 0 || !money.isFinite() || money <= 0 || decimals !in 0..18) return null
        val n = money / price; if (!n.isFinite()) return null
        return runCatching { BigDecimal(n).setScale(decimals, java.math.RoundingMode.HALF_UP).unscaledValue().longValueExact() }.getOrNull()?.takeIf { it > 0 }
    }

    /** A code's amount must fit the coin's decimals: "1.0000001" USDC (6 decimals) is a broken code, and is never rounded. */
    fun fit(c: CoinCheck, amount: BigDecimal?): CoinCheck =
        if (!c.ok || amount == null || units(amount, c.decimals) != null) c
        else c.copy(ok = false, say = "This code asks for ${amount.toPlainString()} ${c.symbol}, but ${c.symbol} has only ${c.decimals} decimals. The code may be broken, so Price Lens won't round it. Nothing was sent.")

    /** Checks the coin's own account on the network being paid: it must be a coin of the classic token program with the
     *  decimals the check expects. Returns why it can't be paid, or null when it can. */
    fun mintRefusal(program: String?, data: ByteArray?, decimals: Int): String? = when {
        program == null || data == null -> "That coin doesn't exist on this network. Nothing was sent."
        program == TOKEN_2022 -> "This coin uses Solana's newer token program (Token-2022), which Price Lens doesn't pay yet. Nothing was sent."
        program != TOKEN || data.size != 82 || data[45].toInt() != 1 -> "That address isn't a coin. Nothing was sent."
        data[44].toInt() != decimals -> "The coin on Solana has ${data[44]} decimals, but the check said $decimals, so the amount can't be trusted. Nothing was sent."
        else -> null
    }

    /** Reads a classic token account (165 bytes): coin, owner, amount, and state (1 open, 2 frozen). */
    fun account(program: String?, data: ByteArray?): TokenAccount? {
        if (program != TOKEN || data == null || data.size != 165) return null
        val state = data[108].toInt(); if (state != 1 && state != 2) return null
        return TokenAccount(Base58.encodeToString(data.copyOfRange(0, 32)), Base58.encodeToString(data.copyOfRange(32, 64)),
            ByteBuffer.wrap(data, 64, 8).order(ByteOrder.LITTLE_ENDIAN).long, state == 2)
    }

    /** The whole check for a code's coin: on the main network it asks CoinGecko through our server; on devnet the list decides. */
    suspend fun check(mint: String, mainnet: Boolean, server: String = BuildConfig.SERVER): CoinCheck =
        if (!mainnet) judge(mint, false, null) else judge(mint, true, runCatching { Net.token(mint, server) }.getOrNull())
}
