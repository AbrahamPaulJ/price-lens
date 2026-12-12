package com.price_lens

import org.junit.Assert.*
import org.junit.Test

/** Watched prices: the cost in SOL then against now, and when an alert is worth sending. */
class WatchTest {
    // ¥52,000 when one SOL was ¥20,000: 2.6 SOL.
    private val w = Watch(1_700_000_000, "Flight to Tokyo", 52_000.0, "jpy", 2.6)

    @Test fun cheaperWhenSolIsWorthMore() {
        assertEquals(2.0, Watches.solNow(w, 26_000.0)!!, 1e-9)
        assertEquals(-23.08, Watches.change(w, 26_000.0)!!, .01)
        assertEquals("23% cheaper", Watches.words(Watches.change(w, 26_000.0)!!))
    }
    @Test fun dearerWhenSolIsWorthLess() { assertEquals("25% dearer", Watches.words(Watches.change(w, 16_000.0)!!)) }
    @Test fun theSameWithinHalfAPercent() { assertEquals("the same", Watches.words(Watches.change(w, 20_050.0)!!)) }
    @Test fun noPriceNoAnswer() { assertNull(Watches.change(w, null)); assertNull(Watches.change(w, 0.0)); assertNull(Watches.change(w.copy(solThen = 0.0), 20_000.0)) }
    @Test fun anAlertNeedsFivePercent() {
        assertFalse(Watches.shouldAlert(w, -4.9)); assertTrue(Watches.shouldAlert(w, -5.0)); assertTrue(Watches.shouldAlert(w, 7.0))
    }
    @Test fun oneMoveIsToldOnce() {
        val told = w.copy(alerted = -6.0)
        assertFalse(Watches.shouldAlert(told, -6.5)); assertFalse(Watches.shouldAlert(told, -10.9))
        assertTrue(Watches.shouldAlert(told, -11.0))  // five more points
        assertTrue(Watches.shouldAlert(told, 5.0))    // it turned round
        assertFalse(Watches.shouldAlert(told, -2.0))  // back under five percent: nothing to say
    }
    @Test fun savedAndLoadedUnchanged() {
        val l = listOf(w, w.copy(at = 2, name = "Head\"phones", alerted = 5.5))
        assertEquals(l, Watches.load(Watches.save(l)))
        assertEquals(emptyList<Watch>(), Watches.load("not json")); assertEquals(emptyList<Watch>(), Watches.load(null))
    }
    @Test fun atMostTwentyAreKept() { assertEquals(Watches.MAX, Watches.load(Watches.save(List(30) { w.copy(at = it.toLong()) })).size) }
    @Test fun aSecondLookWithinTenMinutesReplacesTheFirst() {
        val a = Looked(1000, 6.5, "aud", .045); val b = Looked(1300, 6.5, "aud", .046); val c = Looked(5000, 6.5, "aud", .047)
        assertEquals(listOf(b), Watches.looked(listOf(a), b))
        assertEquals(listOf(c, a), Watches.looked(listOf(a), c))
        assertEquals(listOf(a), Watches.loadLooked(Watches.saveLooked(listOf(a))))
    }
}
