package com.price_lens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Which of my coins covers it": what counts as held on each network, who covers a price, and the order. */
class CoverTest {
    // A $6.50 price; SOL at $57.49, USDC at $1, a small coin at $0.0005.
    private fun sol(have: Double, move: Double? = -31.0) = Covers.of("solana", "sol", have, 6.5, 57.49, move)!!
    private fun usdc(have: Double) = Covers.of(Tokens.USDC_ID, "usdc", have, 6.5, 1.0, 0.02)!!
    private fun small(have: Double, move: Double? = 4.0) = Covers.of("pnut", "pnut", have, 6.5, 0.0005, move, thin = true)!!
    private fun jup(have: Double, move: Double?) = Covers.of("jupiter", "jup", have, 6.5, 0.5, move)!!

    @Test fun aCoinCoversWhenThereIsEnoughOfItAndSolCountsItsFee() {
        val need = 6.5 / 57.49
        assertFalse(sol(need).covers)                       // exactly the price, nothing for the fee
        assertTrue(sol(need + Covers.FEE_SOL).covers)
        assertEquals(need + Covers.FEE_SOL - 0.05, sol(0.05).shortBy, 1e-12)
        assertTrue(usdc(6.5).covers); assertFalse(usdc(6.49).covers); assertEquals(3.5, usdc(3.0).shortBy, 1e-12)
        assertEquals(0.5f, usdc(3.25).part, 1e-6f); assertEquals(1f, usdc(100.0).part, 0f); assertEquals(0f, usdc(0.0).part, 0f)
        assertNull(Covers.of("x", "x", 1.0, 6.5, null, null)); assertNull(Covers.of("x", "x", 1.0, 6.5, 0.0, null))
    }

    @Test fun theOrderIsEnoughThenNotSmallThenSteadier() {
        // All four cover. The digital dollar is steadiest; then the smaller 30-day move; the small coin is last though it moved least.
        val r = Covers.rank(listOf(small(1e6, 1.0), sol(1.0, -31.0), jup(100.0, 12.0), usdc(20.0)))
        assertEquals(listOf("usdc", "jup", "sol", "pnut"), r.map { it.symbol })
        assertEquals("USDC first: it covers this price and holds its value (a digital dollar).", Covers.why(r))
        // A coin that falls short goes after every coin that covers, however steady it is.
        val s = Covers.rank(listOf(usdc(3.0), sol(1.0, -31.0), jup(100.0, 12.0)))
        assertEquals(listOf("jup", "sol", "usdc"), s.map { it.symbol })
        assertEquals("JUP first: of your 2 coins that cover this price, it moved least in 30 days (+12.0%, CoinGecko).", Covers.why(s))
        // A coin with no 30-day figure from CoinGecko is never called the steadier one.
        assertEquals(listOf("sol", "jup"), Covers.rank(listOf(jup(100.0, null), sol(1.0, -31.0))).map { it.symbol })
    }

    @Test fun shortCoinsAreOrderedByHowMuchTheyCover() {
        val none = Covers.rank(listOf(sol(0.05), usdc(3.0)))  // SOL covers 44% of it, USDC 46%
        assertEquals(listOf("usdc", "sol"), none.map { it.symbol })
        assertEquals("None of your coins covers this price. USDC comes closest: short by 3.50 USDC.", Covers.why(none))
        assertEquals("None of your test coins covers this price. USDC comes closest: short by 3.50 USDC.", Covers.why(none, test = true))
        assertEquals("Only your SOL covers this price.", Covers.why(Covers.rank(listOf(usdc(3.0), sol(1.0)))))
        assertEquals("Your SOL covers this price.", Covers.why(Covers.rank(listOf(sol(1.0)))))
        assertTrue(Covers.why(Covers.rank(listOf(sol(0.05))))!!.startsWith("Your SOL does not cover this price: short by 0.0631"))
        assertNull(Covers.why(emptyList()))
    }

    @Test fun onDevnetOnlyTestCoinsCountAndOnTheMainNetworkTheWalletsOwn() {
        val held = listOf(Held("solana", "SOL", 2.0, 115.0), Held("jupiter", "JUP", 40.0, 20.0, "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"), Held("bonk", "BONK", 0.0, 0.0))
        // Devnet: the test SOL Solana reports and the test USDC; the real coins CoinGecko sees are left out.
        assertEquals(mapOf("solana" to 0.05, Tokens.USDC_ID to 0.0), Covers.holdings(false, 50_000_000, held, 0.0))
        assertEquals(mapOf("solana" to 0.05), Covers.holdings(false, 50_000_000, held, null))
        // Main network: SOL from Solana (not CoinGecko's copy of it), then the coins CoinGecko sees, without empty ones.
        assertEquals(mapOf("solana" to 1.5, "jupiter" to 40.0), Covers.holdings(true, 1_500_000_000, held, 3.0))
        assertEquals(mapOf("jupiter" to 40.0), Covers.holdings(true, null, held, null))
    }
}
