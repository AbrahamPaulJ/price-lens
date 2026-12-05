package com.price_lens

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToLong

/** One payment the user made, kept on the phone. */
data class Paid(val at: Long, val money: Double, val currency: String, val sol: Double, val to: String, val label: String?, val tx: String)

data class UiState(
    val address: String? = null,
    val home: String = Prices.local(),
    val rates: Rates? = null,
    val held: List<Held> = emptyList(),
    val seen: List<Seen> = emptyList(),
    val picked: Seen? = null,
    val codes: Boolean = false,
    val ask: Ask? = null,
    val showMine: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val lastTx: String? = null,
    val history: List<Paid> = emptyList(),
    val solBalance: Long? = null,
    /** You, and the person you're about to pay, as Seeker owners (read from Solana's main network). */
    val me: Seeker? = null,
    val payee: Seeker? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val dialogs = SeekerConnectDialogState()
    // Devnet: play money. Judges can try every step with a test wallet.
    private val seeker = SeekerConnect(
        SeekerConnectConfig(identity = DappIdentity("Price Lens", "https://price-lens.whodumpit.workers.dev", "favicon.ico"), chain = "solana:devnet"),
        MwaSeekerLink(application), SharedPreferencesAuthorizationCache(application), dialogs,
    )
    private val prefs = application.getSharedPreferences("price-lens", Context.MODE_PRIVATE)
    private val _ui = MutableStateFlow(UiState(home = prefs.getString("home", null) ?: Prices.local(), history = loadHistory()))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    init {
        seeker.authorization.onEach { a ->
            val address = a?.accounts?.firstOrNull()?.address
            _ui.update { it.copy(address = address) }
            if (address != null) { refreshHeld(address); refreshBalance(); viewModelScope.launch { val m = Seekers.of(address); _ui.update { it.copy(me = m) } } } else _ui.update { it.copy(me = null) }
        }.launchIn(viewModelScope)
        viewModelScope.launch { runCatching { seeker.restore() } }
        viewModelScope.launch { while (true) { refreshRates(); delay(60_000) } }
    }

    private fun extra() = (_ui.value.held.map { it.id } + prefs.getStringSet("extra", emptySet())!!).toSet()
    private suspend fun refreshRates() { runCatching { Net.rates(extra()) }.onSuccess { r -> _ui.update { it.copy(rates = r) } }.onFailure { e -> if (_ui.value.rates == null) say(e.message ?: "No prices yet") } }
    private fun refreshHeld(address: String) = viewModelScope.launch { runCatching { Net.held(address) }.onSuccess { h -> _ui.update { it.copy(held = h) }; refreshRates() } }
    fun refreshBalance() = viewModelScope.launch { val a = _ui.value.address ?: return@launch; runCatching { Net.balance(a) }.onSuccess { b -> _ui.update { it.copy(solBalance = b) } } }

    fun setHome(code: String) { prefs.edit().putString("home", code).apply(); _ui.update { it.copy(home = code, seen = emptyList()) } }
    fun addCoin(id: String) = viewModelScope.launch { prefs.edit().putStringSet("extra", prefs.getStringSet("extra", emptySet())!! + id).apply(); refreshRates() }

    /** Text from the camera: keep the prices it found, newest first, a few at a time. */
    /** Every price read lately: how many frames it was in, and when it was last seen. */
    private val sightings = LinkedHashMap<Pair<Double, String>, Triple<Seen, Int, Long>>()

    /** Text from the camera. A blurry frame can misread "5.20" as "$100.99", so a price only shows once three frames agree,
     *  and it goes away a few seconds after the camera stops seeing it. Prices with their money printed come first. */
    /** While a photo's prices are on screen, the live camera doesn't replace them. */
    private var photoUntil = 0L
    fun sawText(text: String) {
        val now = System.currentTimeMillis()
        if (now < photoUntil) return
        for (p in Prices.read(text, _ui.value.home)) {
            val k = p.amount to p.currency; val old = sightings[k]
            sightings[k] = Triple(p, (old?.second ?: 0) + 1, now)
        }
        sightings.entries.removeAll { now - it.value.third > 4000 }
        val printed = sightings.values.filter { !it.first.guessed }.map { it.first.amount }.toSet() // "€12,90" in one frame, "12,90" in the next: keep the one with its money
        val shown = sightings.values.filter { it.second >= 3 && !(it.first.guessed && it.first.amount in printed) }.sortedWith(compareBy({ it.first.guessed }, { -it.second })).map { it.first }.take(6)
        _ui.update { it.copy(seen = shown) }
    }
    /** A photo is one clear picture, so its prices show straight away, without waiting for three frames. */
    fun sawPhoto(text: String?) {
        val found = text?.let { Prices.read(it, _ui.value.home) }.orEmpty()
        val printed = found.filter { !it.guessed }.map { it.amount }.toSet()
        val shown = found.filter { !(it.guessed && it.amount in printed) }.sortedBy { it.guessed }.take(6)
        photoUntil = if (shown.isEmpty()) 0L else System.currentTimeMillis() + 30_000
        _ui.update { it.copy(seen = shown, message = if (shown.isEmpty()) "No price found in that photo." else null) }
    }
    fun pick(s: Seen?) = _ui.update { it.copy(picked = s, ask = null, showMine = false, message = null) }
    fun typed(amount: Double) = pick(Seen(amount, _ui.value.home, "", true))
    /** The confirm step: fix what the camera read before converting or paying. */
    fun fixPicked(amount: Double? = null, currency: String? = null) = _ui.update { s -> s.copy(picked = s.picked?.let { p -> p.copy(amount = amount ?: p.amount, currency = currency ?: p.currency, guessed = if (currency != null) false else p.guessed) }) }
    fun scanCodes(on: Boolean) = _ui.update { it.copy(codes = on) }
    fun sawCode(text: String) {
        val a = Pay.parse(text) ?: return
        _ui.update { it.copy(ask = a, codes = false, payee = null) }
        viewModelScope.launch { val p = Seekers.of(a.to); _ui.update { s -> if (s.ask?.to == a.to) s.copy(payee = p) else s } }
    }
    /** Pay a Seeker owner by their .skr name instead of a code. */
    fun payName(name: String) = viewModelScope.launch {
        val l = Seekers.label(name) ?: return@launch say("Type a .skr name, like alice.skr.")
        perform {
            val owner = Seekers.resolve(l) ?: return@perform "Nobody owns $l.skr."
            _ui.update { it.copy(ask = Ask(owner, null, "$l.skr", null, null), codes = false, payee = Seeker("$l.skr", null)) }
            val g = runCatching { Seekers.genesis(owner) }.getOrNull(); _ui.update { s -> if (s.ask?.to == owner) s.copy(payee = Seeker("$l.skr", g)) else s }
            null
        }
    }
    fun showMine(on: Boolean) = _ui.update { it.copy(showMine = on) }
    fun closeAsk() = _ui.update { it.copy(ask = null, payee = null) }

    /** What one unit of a coin costs in the given money. */
    fun price(id: String, currency: String): Double? = _ui.value.rates?.coins?.firstOrNull { it.id == id }?.price?.get(currency)
    /** The price that was picked, in SOL. */
    fun pickedSol(): Double? = _ui.value.picked?.let { p -> price("solana", p.currency)?.let { p.amount / it } }

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch { perform { seeker.connect(host); null } }
    fun disconnect() = viewModelScope.launch { perform { seeker.disconnect(); _ui.update { it.copy(held = emptyList(), solBalance = null) }; null } }

    fun airdrop() = viewModelScope.launch {
        val a = _ui.value.address ?: return@launch
        perform { Net.airdrop(a); delay(5000); refreshBalance(); "0.05 devnet SOL is on its way. It's play money." }
    }

    /** Pays a Solana Pay code in SOL on devnet. The amount comes from the code, or from the price the camera read. */
    fun pay(host: ComponentActivity) = host.lifecycleScope.launch {
        val s = _ui.value; val ask = s.ask ?: return@launch
        val sol = ask.sol ?: pickedSol() ?: return@launch say("Point the camera at a price first, or scan a code that has an amount.")
        val from = s.address ?: return@launch say("Connect a wallet first.")
        if (ask.token != null) return@launch say("This code asks for a token, not SOL. Price Lens pays in SOL for now.")
        perform {
            val lamports = (sol * Pay.LAMPORTS).roundToLong()
            val tx = Pay.transfer(from, ask.to, lamports, Net.blockhash())
            val sig = Base58.encodeToString(seeker.signAndSendTransactions(host, listOf(tx)).single())
            val money = s.picked?.takeIf { ask.sol == null }?.let { it.amount to it.currency } ?: (price("solana", s.home)?.let { sol * it to s.home } ?: (0.0 to s.home))
            val paid = Paid(System.currentTimeMillis() / 1000, money.first, money.second, sol, ask.to, ask.label, sig)
            _ui.update { it.copy(history = listOf(paid) + it.history, ask = null, lastTx = sig) }; saveHistory(); refreshBalance()
            "Paid ${"%.6f".format(sol).trimEnd('0').trimEnd('.')} SOL on devnet."
        }
    }

    private fun say(m: String) { _ui.update { it.copy(message = m) } }
    private suspend fun perform(action: suspend () -> String?) {
        _ui.update { it.copy(busy = true, message = null) }
        try { action()?.let { say(it) } }
        catch (e: SeekerConnectException) { say(if ((_ui.value.solBalance ?: 0) < 5_000_000) "The payment didn't go through. The wallet has no devnet SOL yet: tap Get test SOL, then try again." else "The payment didn't go through (${e.code}). Nothing was spent.") }
        catch (e: Exception) { say(e.message ?: "Something went wrong.") }
        finally { _ui.update { it.copy(busy = false) } }
    }

    private fun loadHistory(): List<Paid> = runCatching {
        val a = JSONArray(prefs.getString("history", "[]"))
        List(a.length()) { a.getJSONObject(it).let { o -> Paid(o.getLong("at"), o.getDouble("money"), o.getString("currency"), o.getDouble("sol"), o.getString("to"), o.optString("label").ifEmpty { null }, o.getString("tx")) } }
    }.getOrDefault(emptyList())
    private fun saveHistory() {
        val a = JSONArray(); _ui.value.history.take(100).forEach { p -> a.put(JSONObject().put("at", p.at).put("money", p.money).put("currency", p.currency).put("sol", p.sol).put("to", p.to).put("label", p.label ?: "").put("tx", p.tx)) }
        prefs.edit().putString("history", a.toString()).apply()
    }
}
