package com.price_lens

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** Splitting a bill: exact shares, one Solana Pay code each, and ticking a share off only for a confirmed payment that pays it
 *  in full to the user, in the right coin. Payments are checked against two real transactions (recorded from Solana on Dec 12
 *  2026, in src/test/resources/rpc/) and hand-written ones. */
class SplitTest {
    @Test fun sharesAddUpToTheTotalExactly() {
        assertEquals(listOf(4L, 3L, 3L), Splits.cut(10, 3))
        assertEquals(listOf(5L, 5L), Splits.cut(10, 2))
        for (total in listOf(10L, 11L, 999L, 1_000_000_001L, 75_123_457L, 29_411_765L, Long.MAX_VALUE / 2)) for (n in 2..10) {
            val s = Splits.cut(total, n)!!
            assertEquals(n, s.size); assertEquals(total, s.sum())
            assertTrue(s.max() - s.min() <= 1) // nobody pays more than one unit extra
        }
        assertNull(Splits.cut(10, 1)); assertNull(Splits.cut(10, 11)) // 2 to 10 people
        assertNull(Splits.cut(3, 4)) // too few units for everyone to pay one
    }

    @Test fun usdcSharesUseItsSixDecimals() {
        // A$45.00 at A$1.53 a USDC (CoinGecko, Dec 12 2026) is 29.411765 USDC, to the unit; four people.
        val total = Tokens.unitsFor(45.0, 1.53, 6)!!
        assertEquals(29_411_765L, total)
        val sp = Splits.make(0, "devnet", T, "USDC", Tokens.DEVNET_USDC, 6, 45.0, "aud", 4, includesMe = false, total = total, reference = refs())!!
        assertEquals(listOf(7_352_942L, 7_352_941L, 7_352_941L, 7_352_941L), sp.shares.map { it.units })
        assertEquals("7.352942", sp.exact(sp.shares[0].units)); assertEquals("7.352941", sp.exact(sp.shares[1].units))
        assertEquals(45.0, sp.shares.sumOf { sp.moneyOf(it.units) }, 1e-9) // the shares in your money add up to the bill
        assertNull(sp.mine)
    }

    @Test fun includingYourselfAsksOnlyYourFriends() {
        val sp = Splits.make(0, "mainnet", T, "SOL", null, 9, 20.0, "usd", 3, includesMe = true, total = 1_000_000_001L, reference = refs())!!
        assertEquals(listOf(2, 3), sp.shares.map { it.n }) // share 1 is yours
        assertEquals(333_333_334L, sp.mine); assertEquals(1_000_000_001L, sp.mine!! + sp.shares.sumOf { it.units })
        assertTrue(sp.real); assertEquals(0, sp.paidCount); assertFalse(sp.done)
    }

    @Test fun eachShareHasItsOwnFreshReference() {
        val r = List(50) { Splits.reference() }
        assertEquals(50, r.toSet().size)
        assertTrue(r.all { Pay.isAddress(it) })
    }

    @Test fun eachCodeIsASolanaPayLinkForExactlyTheShare() {
        val sp = Splits.make(0, "devnet", T, "SOL", null, 9, 12.0, "aud", 3, includesMe = true, total = 135_000_001L, reference = refs())!!
        val x = sp.shares[0]
        assertEquals("solana:$T?amount=0.045&reference=$R1&label=Price%20Lens%20split&message=Share%202%20of%203", sp.link(x))
        val a = Pay.parse(sp.link(x))!! // read back as any wallet would
        assertEquals(T, a.to); assertEquals(45_000_000L, a.lamports); assertEquals(listOf(R1), a.reference)
        assertEquals("Price Lens split", a.label); assertEquals("Share 2 of 3", a.message); assertNull(a.token)
        // USDC: the coin's address rides along, and the amount is in USDC.
        val u = Splits.make(0, "devnet", T, "USDC", Tokens.DEVNET_USDC, 6, 3.0, "usd", 2, includesMe = false, total = 3_000_001L, reference = refs())!!
        val b = Pay.parse(u.link(u.shares[0]))!!
        assertEquals(Tokens.DEVNET_USDC, b.token); assertEquals(BigDecimal("1.500001"), b.amount); assertNull(b.lamports); assertEquals("Share 1 of 2", b.message)
    }

    @Test fun aRealSolPaymentCountsOnlyInFull() {
        // 0.0035 SOL to Corner Cafe on Solana's main network, Dec 12 2026, with its reference (README).
        val tx = rpc("mainnet-sol-payment.json")
        Splits.verify("finalized", tx, CAFE, 3_500_000, null, SOL_REF).let { assertTrue(it.why, it.ok); assertEquals(PAYER, it.payer) }
        assertTrue(Splits.verify("confirmed", tx, CAFE, 3_000_000, null, SOL_REF).ok) // more than the share is fine
        // Too little: one lamport short.
        Splits.verify("finalized", tx, CAFE, 3_500_001, null, SOL_REF).let { assertFalse(it.ok); assertTrue(it.why, it.why.contains("less than the share")) }
        // Wrong payee: it paid the cafe, not you.
        Splits.verify("finalized", tx, T, 1, null, SOL_REF).let { assertFalse(it.ok); assertTrue(it.why, it.why.contains("another address")) }
        // The payer's own balance went down, not up.
        assertFalse(Splits.verify("finalized", tx, PAYER, 1, null, SOL_REF).ok)
        // Another share's reference.
        Splits.verify("finalized", tx, CAFE, 3_500_000, null, R1).let { assertFalse(it.ok); assertTrue(it.why, it.why.contains("doesn't carry this share's code")) }
        // Not yet confirmed.
        assertFalse(Splits.verify("processed", tx, CAFE, 3_500_000, null, SOL_REF).ok); assertFalse(Splits.verify(null, tx, CAFE, 3_500_000, null, SOL_REF).ok)
        // Failed on Solana.
        val failed = rpc("mainnet-sol-payment.json").also { it.getJSONObject("meta").put("err", JSONObject("""{"InstructionError":[1,{"Custom":1}]}""")) }
        Splits.verify("finalized", failed, CAFE, 3_500_000, null, SOL_REF).let { assertFalse(it.ok); assertTrue(it.why, it.why.contains("failed")) }
        // No transaction yet.
        assertFalse(Splits.verify("confirmed", null, CAFE, 1, null, SOL_REF).ok)
        // A SOL share isn't paid by a USDC payment: the cafe's SOL balance didn't move.
        assertFalse(Splits.verify("finalized", rpc("devnet-usdc-payment.json"), CAFE, 1, null, USDC_REF).ok)
    }

    @Test fun aUsdcPaymentCountsOnlyInTheRightCoinToYourAccount() {
        // 1.5 devnet test USDC to Corner Cafe, Dec 12 2026 (README). Its USDC account is the one Price Lens works out.
        val tx = rpc("devnet-usdc-payment.json")
        assertEquals("5XsMNBmoMs8QTJUaHvnCkeCSo9896ZafDoV9bJZhhrWh", Tokens.ata(CAFE, Tokens.DEVNET_USDC))
        Splits.verify("confirmed", tx, CAFE, 1_500_000, Tokens.DEVNET_USDC, USDC_REF).let { assertTrue(it.why, it.ok); assertEquals(USDC_PAYER, it.payer) }
        Splits.verify("confirmed", tx, CAFE, 1_500_001, Tokens.DEVNET_USDC, USDC_REF).let { assertFalse(it.ok); assertTrue(it.why, it.why.contains("less than the share")) }
        // Wrong mint: the share asked for real USDC, this paid devnet test USDC.
        Splits.verify("confirmed", tx, CAFE, 1, Tokens.USDC, USDC_REF).let { assertFalse(it.ok); assertTrue(it.why, it.why.contains("USDC account")) }
        // Wrong payee: the payer's own USDC account went down.
        assertFalse(Splits.verify("confirmed", tx, USDC_PAYER, 1, Tokens.DEVNET_USDC, USDC_REF).ok)
        assertFalse(Splits.verify("confirmed", tx, T, 1, Tokens.DEVNET_USDC, USDC_REF).ok)
        // The right account, but its balance entry names another coin (a forged record): refused.
        val odd = rpc("devnet-usdc-payment.json").also { t -> val l = t.getJSONObject("meta").getJSONArray("postTokenBalances"); for (i in 0 until l.length()) l.getJSONObject(i).put("mint", Tokens.USDC) }
        Splits.verify("confirmed", odd, CAFE, 1, Tokens.DEVNET_USDC, USDC_REF).let { assertFalse(it.ok); assertTrue(it.why, it.why.contains("another coin")) }
    }

    @Test fun readsAccountsLoadedFromALookupTable() {
        // Hand-written: a v0 transaction in plain json, the payee loaded from a lookup table (index 3, after the 3 own keys).
        val tx = JSONObject("""{"slot":1,"transaction":{"message":{"accountKeys":["$PAYER","$R1","11111111111111111111111111111111"]}},
            "meta":{"err":null,"preBalances":[5000000,0,1,100],"postBalances":[2995000,0,1,2000100],"loadedAddresses":{"writable":["$T"],"readonly":[]}}}""")
        Splits.verify("confirmed", tx, T, 2_000_000, null, R1).let { assertTrue(it.why, it.ok); assertEquals(PAYER, it.payer) }
        assertFalse(Splits.verify("confirmed", tx, T, 2_000_001, null, R1).ok)
    }

    @Test fun aSplitSurvivesARestart() {
        val sp = Splits.make(1797034125, "mainnet", T, "USDC", Tokens.USDC, 6, 45.5, "aud", 3, includesMe = false, total = 29_738_562L, reference = refs())!!
        val half = sp.copy(shares = sp.shares.mapIndexed { i, x -> if (i == 1) x.copy(payer = PAYER, tx = "5aJLarA8", note = null) else if (i == 2) x.copy(note = "too little") else x }, rejected = setOf("sigA", "sigB"))
        assertEquals(half, Splits.load(Splits.save(half)))
        assertEquals(sp, Splits.load(Splits.save(sp)))
        assertEquals(1, half.paidCount)
        assertNull(Splits.load(null)); assertNull(Splits.load("not json"))
        val sol = Splits.make(1, "devnet", T, "SOL", null, 9, 1.0, "usd", 2, includesMe = true, total = 7L, reference = refs())!!
        assertEquals(sol, Splits.load(Splits.save(sol)))
        assertNotEquals(sp.shares[0].reference, sp.shares[1].reference)
    }

    private fun rpc(name: String): JSONObject = JSONObject(javaClass.getResource("/rpc/$name")!!.readText()).getJSONObject("result")
    /** Known references, in order, so links can be compared exactly. */
    private fun refs(): () -> String { val l = ArrayDeque(listOf(R1, R2, R3, R4, R5)); return { l.removeFirst() } }

    companion object {
        const val T = TokenPayTest.T; const val R1 = PricesTest.R1; const val R2 = PricesTest.R2
        const val R3 = "Htgg8GCZV3xh8UfYxAgcDQs6kWogX34xdFjB6kY4ruNV"; const val R4 = "792DTZe3BZL3aYHUrbNwfZtu2gF6BDwB7H8q7pJzxwhW"; const val R5 = "3Jpj5SGuRsTwTHPpisscua8m6XiN9MrjLzSUwj4e6qWA"
        const val CAFE = "EetaVutrfKEXeY9zoxinmLjTL1uyBLQXm1bEQKohx1Cb"
        const val PAYER = "8aP6hexNrALzNhR6fzvNWB4yz3atDzU24LCyGUYKGhgM"; const val SOL_REF = "7jeDgEcT5H6vmtjGQgnzaZQUy2D1Qgpgr7TEtNLunUfK"
        const val USDC_PAYER = "FfHNgQ5d69yt2EEznDXbMs7itQpu1L7iiZLE61iTrsHW"; const val USDC_REF = "AAvsYzF8H2A8soNDmBt47jmp9QtgKApxTiAxVGsWumGz"
    }
}
