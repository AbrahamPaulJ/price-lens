package com.price_lens

import org.junit.Assert.*
import org.junit.Test

/** The one camera: prices and codes read from the same frame, and what a code is said to be. */
class ScanTest {
    private val shop = "AKQ1i4bivf6e2AAY6KCdjRe6rwjWRPckQXaQURTAiLQb"
    private fun line(text: String, cy: Float = .5f, h: Float = .03f, cx: Float = .5f) = TextLine(text, Box(cx - .1f, cy - h / 2, cx + .1f, cy + h / 2))

    @Test fun aPaymentCodeIsAnAsk() {
        val c = Scans.code("solana:$shop?amount=0.02&label=Corner%20Cafe")
        assertNotNull(c.ask); assertEquals("Corner Cafe", Scans.who(c.ask!!)); assertEquals("0.020 SOL", Scans.asks(c.ask!!))
    }
    @Test fun aUsdcCodeNamesUsdcOnlyForTheKnownCoins() {
        assertEquals("1.5 USDC", Scans.asks(Scans.code("solana:$shop?amount=1.5&spl-token=${Tokens.USDC}").ask!!))
        assertEquals("1.5 of a coin", Scans.asks(Scans.code("solana:$shop?amount=1.5&spl-token=DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263").ask!!))
    }
    @Test fun aCodeWithNoAmountAsksNothing() { val a = Scans.code(shop).ask!!; assertNull(Scans.asks(a)); assertEquals("AKQ1…iLQb", Scans.who(a)) }
    @Test fun otherCodesSayWhatTheyAre() {
        assertEquals("A web link, not a payment code.", Scans.code("https://example.com/menu").say)
        assertTrue(Scans.code("solana:https://shop.example/pay").say.startsWith("This code is a transaction request"))
        assertTrue(Scans.code("solana:$shop?amount=1e3").say.contains("broken"))
        assertEquals("A QR code, but not a Solana Pay code.", Scans.code("WIFI:S:cafe;;").say)
        for (x in listOf("https://example.com", "solana:https://x.y/z", "solana:$shop?amount=-1", "hello")) assertNull(Scans.code(x).ask)
    }
    @Test fun aPaymentCodeWinsOverOtherCodesInTheSameFrame() {
        val best = Scans.best(listOf(Scans.code("https://example.com"), Scans.code("solana:$shop?amount=1")))
        assertNotNull(best!!.ask); assertNull(Scans.best(emptyList()))
    }
    @Test fun pricesAreReadPerLineWithTheirPlace() {
        val spots = Scans.prices(listOf(line("Flat white \$6.50", .4f), line("Pizza €12,90", .5f)), "aud")
        // A bare $ is the dollar of the user's own money (here Australian).
        assertEquals(listOf(6.5 to "aud", 12.9 to "eur"), spots.map { it.seen.amount to it.seen.currency })
        assertEquals(.4f, spots[0].box!!.cy, 1e-4f)
    }
    @Test fun pricesOutsideTheAimingAreaOrTooSmallAreIgnored() {
        assertTrue(Scans.prices(listOf(line("\$6.50", .05f)), "usd").isEmpty())
        assertTrue(Scans.prices(listOf(line("\$6.50", .5f, cx = .02f)), "usd").isEmpty())
        assertTrue(Scans.prices(listOf(line("\$6.50", .5f, h = .004f)), "usd").isEmpty())
        assertEquals(1, Scans.prices(listOf(line("\$6.50", .5f)), "usd").size)
    }
    @Test fun aMoneySignOnOneLineIsNotBorrowedByTheNext() {
        val spots = Scans.prices(listOf(line("¥1,200", .4f), line("60.00", .5f)), "inr")
        assertEquals(listOf("jpy", "inr"), spots.map { it.seen.currency })
    }
    @Test fun anOutlineLandsOnAFilledCentredPicture() {
        // A 3:4 picture on a 9:19.5 screen is cut left and right: the picture's centre stays the screen's centre.
        val p = Scans.place(Box(.5f, .5f, .5f, .5f), .75f, 1080f, 2340f)
        assertEquals(540f, p[0], .5f); assertEquals(1170f, p[1], .5f)
        // Full height is shown, so the top of the picture is the top of the screen; its left edge is off screen.
        val q = Scans.place(Box(0f, 0f, 1f, 1f), .75f, 1080f, 2340f)
        assertEquals(0f, q[1], .5f); assertEquals(2340f, q[3], .5f); assertTrue(q[0] < 0 && q[2] > 1080f)
        // A wide view cuts top and bottom instead.
        val r = Scans.place(Box(0f, 0f, 1f, 1f), .75f, 1000f, 1000f)
        assertEquals(0f, r[0], .5f); assertEquals(1000f, r[2], .5f); assertTrue(r[1] < 0 && r[3] > 1000f)
    }
}
