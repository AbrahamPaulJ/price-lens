package com.price_lens

import org.json.JSONObject

/** "Try a test payment": the pay screen for Corner Cafe, Price Lens's own demo shop on devnet, with no second screen.
 *  The code comes from our server (`/api/cafe`, the same link the site's QR holds) and is checked here before it is shown. */
object Trial {
    /** A test payment is small: a code from the server that asks for more than 0.01 SOL is refused. */
    const val MAX_LAMPORTS = 10_000_000L
    /** What the tap gives: 0.05 devnet SOL. */
    const val GIFT_LAMPORTS = 50_000_000L

    /** The server's answer as a payment request, or null when it is not what a test payment may be: it must say devnet, its
     *  link must be a Solana Pay code for SOL (no coin) with a reference, and the amount must be the one the answer names
     *  and no more than [MAX_LAMPORTS]. */
    fun cafe(o: JSONObject): Ask? {
        if (o.optString("network") != "devnet") return null
        val a = Pay.parse(o.optString("link")) ?: return null
        val lamports = a.lamports ?: return null
        if (a.token != null || a.reference.isEmpty() || lamports <= 0 || lamports > MAX_LAMPORTS) return null
        if (o.has("lamports") && o.optLong("lamports") != lamports) return null
        if (o.has("shop") && o.optString("shop") != a.to) return null
        return a
    }

    /** Whether Price Lens should send test SOL by itself: on devnet only, to a connected wallet whose balance is known and
     *  is less than the open payment needs ([need], lamports with the fee; null when no payment is open), and only once per
     *  wallet while the app runs ([asked]). The button "Get test SOL" stays for every other case. */
    fun needsSol(mainnet: Boolean, balance: Long?, need: Long?, asked: Boolean): Boolean =
        !mainnet && !asked && balance != null && need != null && need > 0 && balance < need
}
