package com.price_lens

import org.junit.Assert.*
import org.junit.Test
import javax.imageio.ImageIO

/** The second reader for codes in photos, on a real photo that the first reader missed on a phone (Dec 13):
 *  a dense Solana Pay code on a monitor, with the screen's dots all over it. */
class CodesTest {
    private val shop = "EetaVutrfKEXeY9zoxinmLjTL1uyBLQXm1bEQKohx1Cb"
    private val reference = "3VcHyrvrAzYquHQZRguHmawh2RbDu3iWLEUvA42VRs3G"

    private fun photo(): Triple<IntArray, Int, Int> {
        val img = ImageIO.read(javaClass.getResourceAsStream("/qr-on-a-monitor.jpg"))
        return Triple(img.getRGB(0, 0, img.width, img.height, null, 0, img.width), img.width, img.height)
    }

    @Test fun aCodePhotographedOffAMonitorIsRead() {
        val (p, w, h) = photo()
        val text = Codes.read(p, w, h)
        assertNotNull("the code in the photo was not read", text)
        val ask = Pay.parse(text!!)
        assertNotNull("the code was read but refused: $text", ask)
        assertEquals(shop, ask!!.to); assertEquals(1_000_000L, ask.lamports); assertEquals(listOf(reference), ask.reference)
        assertNotNull(Scans.code(text).ask)
    }

    @Test fun theSameCodeIsReadWhenItIsOnlyAPartOfABigPhoto() {
        val (p, w, h) = photo()
        val bw = 4000; val bh = 3000; val big = IntArray(bw * bh) { 0xffd2d2c8.toInt() }
        for (y in 0 until h) System.arraycopy(p, y * w, big, (y + 700) * bw + 1100, w)
        assertEquals(shop, Codes.read(big, bw, bh)?.let { Pay.parse(it) }?.to)
    }

    @Test fun aPictureWithNoCodeHasNone() {
        assertNull(Codes.read(IntArray(640 * 480) { if ((it / 640 + it % 640) % 7 == 0) 0xff000000.toInt() else 0xffffffff.toInt() }, 640, 480))
        assertNull(Codes.read(IntArray(4), 2, 2))
    }

    @Test fun shrinkingAveragesBlocksAndTheSizesGoDownFromTwoThousand() {
        val p = intArrayOf(0xff000000.toInt(), 0xffffffff.toInt(), 0xffffffff.toInt(), 0xff000000.toInt())
        assertArrayEquals(intArrayOf(0xff7f7f7f.toInt()), Codes.shrink(p, 2, 2, 2))
        assertEquals(listOf(2, 3, 4, 6, 8, 11), Codes.steps(4000, 3000))
        assertEquals(1, Codes.steps(1462, 1416).first())
    }

    @Test fun aLinkThatEndsInAnAmpersandIsStillAPaymentRequest() {
        val ask = Pay.parse("solana:$shop?amount=0.001&reference=$reference&")
        assertEquals(1_000_000L, ask!!.lamports); assertEquals(listOf(reference), ask.reference)
        assertNotNull(Pay.parse("solana:$shop?amount=0.001&&label=Shop&"))
    }
}
