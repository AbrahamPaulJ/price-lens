package com.price_lens

import org.json.JSONArray
import org.json.JSONObject

/** A price the user is watching: [amount] in [currency], named by them, and what it cost in SOL ([solThen]) at CoinGecko's
 *  price when they saved it ([at], unix seconds). [alerted] is the change, in percent, the last alert spoke of. */
data class Watch(val at: Long, val name: String, val amount: Double, val currency: String, val solThen: Double, val alerted: Double? = null)
/** A price that was looked at, kept so Home can show it again: what it cost in SOL then. */
data class Looked(val at: Long, val amount: Double, val currency: String, val sol: Double)

object Watches {
    /** An alert is worth sending from this much change. */
    const val STEP = 5.0
    const val MAX = 20

    /** What the watched price costs in SOL now, at [solPrice] (one SOL in the watch's money). */
    fun solNow(w: Watch, solPrice: Double?): Double? = solPrice?.takeIf { it > 0 }?.let { w.amount / it }
    /** How the cost in SOL moved since it was saved, in percent: negative is cheaper for someone holding SOL. */
    fun change(w: Watch, solPrice: Double?): Double? { val now = solNow(w, solPrice) ?: return null; return if (w.solThen > 0) (now - w.solThen) / w.solThen * 100 else null }
    /** "9% cheaper", "4% dearer", "the same". */
    fun words(pct: Double): String = when { pct <= -0.5 -> "%.0f%% cheaper".format(-pct); pct >= 0.5 -> "%.0f%% dearer".format(pct); else -> "the same" }
    /** Whether to tell the user: the cost moved [STEP] percent or more from when it was saved, and at least [STEP] points
     *  away from what the last alert said, so one move is told once. */
    fun shouldAlert(w: Watch, pct: Double): Boolean = kotlin.math.abs(pct) >= STEP && (w.alerted == null || kotlin.math.abs(pct - w.alerted) >= STEP)

    fun save(l: List<Watch>): String = JSONArray().also { a -> l.take(MAX).forEach { w -> a.put(JSONObject().put("at", w.at).put("name", w.name).put("amount", w.amount).put("currency", w.currency).put("sol", w.solThen).put("alerted", w.alerted ?: JSONObject.NULL)) } }.toString()
    fun load(text: String?): List<Watch> = runCatching {
        val a = JSONArray(text ?: "[]")
        List(a.length()) { a.getJSONObject(it).let { o -> Watch(o.getLong("at"), o.getString("name"), o.getDouble("amount"), o.getString("currency"), o.getDouble("sol"), if (o.isNull("alerted")) null else o.getDouble("alerted")) } }
    }.getOrDefault(emptyList())

    fun saveLooked(l: List<Looked>): String = JSONArray().also { a -> l.take(30).forEach { x -> a.put(JSONObject().put("at", x.at).put("amount", x.amount).put("currency", x.currency).put("sol", x.sol)) } }.toString()
    fun loadLooked(text: String?): List<Looked> = runCatching {
        val a = JSONArray(text ?: "[]")
        List(a.length()) { a.getJSONObject(it).let { o -> Looked(o.getLong("at"), o.getDouble("amount"), o.getString("currency"), o.getDouble("sol")) } }
    }.getOrDefault(emptyList())
    /** Adds a look, newest first; the same price looked at again within ten minutes replaces the earlier one. */
    fun looked(l: List<Looked>, x: Looked): List<Looked> = (listOf(x) + l.filterNot { it.amount == x.amount && it.currency == x.currency && x.at - it.at < 600 }).take(30)
}
