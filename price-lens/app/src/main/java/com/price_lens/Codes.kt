package com.price_lens

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** A second reader for QR codes in photos, for the pictures the first one misses. A photo of a code on a monitor is the
 *  usual one: at full size the screen's own dots (moire) drown the code's squares, and the same picture made smaller,
 *  each dot the average of a block, reads at once. Plain arithmetic on pixels, so it is tested off the phone. */
object Codes {
    /** The picture made [n] times smaller: each new dot is the average of an n by n block of the old ones. */
    fun shrink(p: IntArray, w: Int, h: Int, n: Int): IntArray {
        val ow = w / n; val oh = h / n; val out = IntArray(ow * oh); val d = n * n
        for (y in 0 until oh) for (x in 0 until ow) {
            var r = 0; var g = 0; var b = 0
            for (j in 0 until n) { var i = (y * n + j) * w + x * n; repeat(n) { val c = p[i++]; r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255 } }
            out[y * ow + x] = (0xff shl 24) or ((r / d) shl 16) or ((g / d) shl 8) or (b / d)
        }
        return out
    }

    /** How many times smaller to try, in order: sizes from about 2,000 dots on the long side down to about 300. */
    fun steps(w: Int, h: Int): List<Int> {
        val long = maxOf(w, h)
        return listOf(2000, 1400, 1000, 700, 500, 350).map { maxOf(1, Math.round(long / it.toFloat())) }.distinct()
    }

    private fun once(p: IntArray, w: Int, h: Int): String? {
        val source = RGBLuminanceSource(w, h, p)
        for (bits in listOf(BinaryBitmap(HybridBinarizer(source)), BinaryBitmap(GlobalHistogramBinarizer(source))))
            runCatching { QRCodeReader().decode(bits).text }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        return null
    }

    /** The QR code in a picture of [w] by [h] dots (ARGB), or null when none can be read at any size. */
    fun read(p: IntArray, w: Int, h: Int): String? {
        if (w < 21 || h < 21 || p.size < w * h) return null
        for (n in steps(w, h)) {
            val found = if (n == 1) once(p, w, h) else once(shrink(p, w, h, n), w / n, h / n)
            if (found != null) return found
        }
        return null
    }
}
