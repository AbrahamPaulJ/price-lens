package com.price_lens

/** Where something sits in the camera's picture, as shares of the upright frame (0 to 1). */
data class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
    val cx get() = (l + r) / 2; val cy get() = (t + b) / 2; val h get() = b - t
}
/** One line of text the camera read, and where. */
data class TextLine(val text: String, val box: Box)
/** A price the camera is showing, and where it was last seen (null for a photo or a typed price). */
data class Spot(val seen: Seen, val box: Box?)
/** A QR code the camera read: a payment request ([ask]) or, when it is none, [say] tells the user what it is instead. */
data class CodeSeen(val raw: String, val ask: Ask?, val say: String, val box: Box? = null)
/** What a picked or shared photo held. */
data class PhotoFound(val prices: List<Seen>, val code: CodeSeen?, val sample: Boolean = false)

object Scans {
    /** The aiming area, as shares of the picture: only prices inside it are read (stray small text is where misreadings
     *  come from). Codes are read anywhere. The corner marks on screen are drawn with the same numbers. */
    const val LEFT = 0.08f; const val TOP = 0.20f
    /** Text smaller than this share of the picture's height is not a price people point at. */
    const val MIN_HEIGHT = 0.008f

    fun aimed(b: Box) = b.cx in LEFT..(1 - LEFT) && b.cy in TOP..(1 - TOP) && b.h >= MIN_HEIGHT

    /** What a QR code is: a Solana Pay request Price Lens can pay, or a plain sentence saying why not. Never silence. */
    fun code(raw: String, box: Box? = null): CodeSeen {
        val t = raw.trim()
        Pay.parse(t)?.let { return CodeSeen(t, it, "", box) }
        val say = when {
            t.startsWith("solana:http", ignoreCase = true) -> "This code is a transaction request: it needs a wallet app to open it. Price Lens pays Solana Pay transfer codes."
            t.startsWith("solana:", ignoreCase = true) -> "A Solana Pay code, but a broken one (its address, amount or reference is wrong), so Price Lens won't pay it."
            t.startsWith("http://", ignoreCase = true) || t.startsWith("https://", ignoreCase = true) -> "A web link, not a payment code."
            else -> "A QR code, but not a Solana Pay code."
        }
        return CodeSeen(t, null, say, box)
    }

    /** Where a place in the picture lands on a screen of [vw] by [vh] that shows the picture filled and centred (the picture
     *  is [aspect] wide for 1 high): left, top, right, bottom in screen units. */
    fun place(b: Box, aspect: Float, vw: Float, vh: Float): FloatArray {
        val scale = maxOf(vw / aspect, vh); val dx = (vw - aspect * scale) / 2; val dy = (vh - scale) / 2
        return floatArrayOf(dx + b.l * aspect * scale, dy + b.t * scale, dx + b.r * aspect * scale, dy + b.b * scale)
    }

    /** Of several codes in one picture, the one to show: a payment request before anything else. */
    fun best(codes: List<CodeSeen>): CodeSeen? = codes.firstOrNull { it.ask != null } ?: codes.firstOrNull()

    /** Who a request pays: its label, or the short address. */
    fun who(a: Ask) = a.label?.takeIf { it.isNotBlank() } ?: short(a.to)
    /** What a request asks for, in its own coin: "0.02 SOL", "1.5 USDC" (a coin is named only once it has passed its check,
     *  so before that it is "a coin"), or null when the code names no amount. */
    fun asks(a: Ask): String? = when {
        a.lamports != null -> "${coins(a.sol!!)} SOL"
        a.amount != null -> "${a.amount.stripTrailingZeros().toPlainString()} ${if (a.token == Tokens.USDC || a.token == Tokens.DEVNET_USDC) "USDC" else "of a coin"}"
        else -> null
    }

    /** The prices in the lines the camera read, each with the place of its line. */
    fun prices(lines: List<TextLine>, home: String): List<Spot> = lines.filter { aimed(it.box) }.flatMap { l -> Prices.read(l.text, home).map { Spot(it, l.box) } }
}
