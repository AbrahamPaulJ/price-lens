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

/** One payment the user made, kept on the phone. [net] is "mainnet" (real money) or "devnet" (play money). */
data class Paid(val at: Long, val money: Double, val currency: String, val sol: Double, val to: String, val label: String?, val tx: String, val net: String = "devnet")

/** A price held still while you decide: exactly [lamports] will be sent if you pay before [until]. [money] in [currency] is what it's for. */
data class Quote(val lamports: Long, val money: Double, val currency: String, val usd: Double?, val until: Long, val fromCamera: Boolean)

/** Real payments are kept small while Price Lens is new. */
const val REAL_LIMIT_USD = 50.0
/** How long a price is held before you must look at a new one. */
const val HOLD_MS = 60_000L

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
    /** Real money: Solana's main network. Off unless the user turns it on. */
    val mainnet: Boolean = false,
    val quote: Quote? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val dialogs = SeekerConnectDialogState()
    // Two wallet links, one per network, each remembering its own wallet: devnet (play money, the default, so judges can try
    // every step with a test wallet) and mainnet (real money, only when the user turns it on).
    private fun link(chain: String, cache: SharedPreferencesAuthorizationCache) = SeekerConnect(
        SeekerConnectConfig(identity = DappIdentity("Price Lens", "https://price-lens.longtail-apps.workers.dev", "favicon.ico"), chain = chain),
        MwaSeekerLink(getApplication<Application>()), cache, dialogs,
    )
    private val devnet = link("solana:devnet", SharedPreferencesAuthorizationCache(application))
    private val main = link("solana:mainnet", SharedPreferencesAuthorizationCache(application, "SeekerConnectAuthorizationCache.mainnet"))
    private val seeker get() = if (_ui.value.mainnet) main else devnet
    private val addresses = mutableMapOf<Boolean, String?>()
    private val prefs = application.getSharedPreferences("price-lens", Context.MODE_PRIVATE)
    private val _ui = MutableStateFlow(UiState(home = prefs.getString("home", null) ?: Prices.local(), history = loadHistory(), mainnet = prefs.getBoolean("mainnet", false)))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    init {
        Net.mainnet = _ui.value.mainnet
        for ((real, link) in listOf(false to devnet, true to main)) {
            link.authorization.onEach { a ->
                addresses[real] = a?.accounts?.firstOrNull()?.address
                if (_ui.value.mainnet == real) useWallet(addresses[real])
            }.launchIn(viewModelScope)
            viewModelScope.launch { runCatching { link.restore() } }
        }
        viewModelScope.launch { while (true) { refreshRates(); delay(60_000) } }
    }

    private fun useWallet(address: String?) {
        _ui.update { it.copy(address = address, solBalance = null, me = null) }
        if (address != null) { refreshHeld(address); refreshBalance(); viewModelScope.launch { val m = Seekers.of(address); _ui.update { s -> if (s.address == address) s.copy(me = m) else s } } }
    }

    /** Switches between play money (devnet) and real money (mainnet). Each network keeps its own wallet connection. */
    fun setMainnet(on: Boolean) {
        if (_ui.value.busy || _ui.value.mainnet == on) return
        prefs.edit().putBoolean("mainnet", on).apply(); Net.mainnet = on
        _ui.update { it.copy(mainnet = on, message = null) }
        useWallet(addresses[on]); requote()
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
        _ui.update { it.copy(ask = a, codes = false, payee = null, message = null) }
        requote()
        viewModelScope.launch { val p = Seekers.of(a.to); _ui.update { s -> if (s.ask?.to == a.to) s.copy(payee = p) else s } }
    }
    /** Pay a Seeker owner by their .skr name instead of a code. */
    fun payName(name: String) = viewModelScope.launch {
        val l = Seekers.label(name) ?: return@launch say("Type a .skr name, like alice.skr.")
        perform {
            val owner = Seekers.resolve(l) ?: return@perform "Nobody owns $l.skr."
            _ui.update { it.copy(ask = Ask(owner, null, "$l.skr", null, null), codes = false, payee = Seeker("$l.skr", null)) }; requote()
            val g = runCatching { Seekers.genesis(owner) }.getOrNull(); _ui.update { s -> if (s.ask?.to == owner) s.copy(payee = Seeker("$l.skr", g)) else s }
            null
        }
    }
    fun showMine(on: Boolean) = _ui.update { it.copy(showMine = on) }
    fun closeAsk() = _ui.update { it.copy(ask = null, payee = null, quote = null) }

    /** The user asked for a new price: what was said about the old one no longer applies. */
    fun newPrice() { _ui.update { it.copy(message = null) }; requote() }

    /** Holds a price for a minute: the exact SOL the code asks for, or the price the camera read turned into SOL at CoinGecko's
     *  price now. Paying sends exactly what's held; after a minute you must look at a new price before paying. */
    fun requote() = viewModelScope.launch {
        if (_ui.value.ask == null) return@launch
        val stale = _ui.value.rates?.let { System.currentTimeMillis() / 1000 - it.at > 90 } ?: true
        if (stale) refreshRates()
        val s = _ui.value; val a = s.ask ?: return@launch
        val lamports = a.lamports ?: s.picked?.let { p -> price("solana", p.currency)?.let { (p.amount / it * Pay.LAMPORTS).roundToLong() } }
        if (lamports == null || lamports <= 0) return@launch _ui.update { it.copy(quote = null) }
        val sol = lamports.toDouble() / Pay.LAMPORTS
        val (m, c) = if (a.lamports == null) s.picked!!.amount to s.picked.currency else (price("solana", s.home)?.let { sol * it } ?: 0.0) to s.home
        _ui.update { it.copy(quote = Quote(lamports, m, c, price("solana", "usd")?.let { sol * it }, System.currentTimeMillis() + HOLD_MS, a.lamports == null)) }
    }

    /** What one unit of a coin costs in the given money. */
    fun price(id: String, currency: String): Double? = _ui.value.rates?.coins?.firstOrNull { it.id == id }?.price?.get(currency)
    /** The price that was picked, in SOL. */
    fun pickedSol(): Double? = _ui.value.picked?.let { p -> price("solana", p.currency)?.let { p.amount / it } }

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch { perform { seeker.connect(host); null } }
    fun disconnect() = viewModelScope.launch { perform { seeker.disconnect(); _ui.update { it.copy(held = emptyList(), solBalance = null) }; null } }

    fun airdrop() = viewModelScope.launch {
        val a = _ui.value.address ?: return@launch
        if (_ui.value.mainnet) return@launch
        perform { Net.airdrop(a); delay(5000); refreshBalance(); "0.05 devnet SOL is on its way. It's play money." }
    }

    /** Pays a Solana Pay code in SOL: exactly the amount held in the quote, to the code's address, with its references and memo.
     *  With real money: the price must be under a minute old, the payment at most $50, and the wallet must hold enough
     *  before it is even asked. Then the wallet asks the user to approve, and Price Lens waits for Solana to confirm. */
    fun pay(host: ComponentActivity) = host.lifecycleScope.launch {
        val s = _ui.value; val ask = s.ask ?: return@launch
        val from = s.address ?: return@launch say("Connect a wallet first.")
        if (ask.token != null) return@launch say("This code asks for a token, not SOL. Price Lens pays in SOL for now.")
        val q = s.quote ?: return@launch say("Point the camera at a price first, or scan a code that has an amount.")
        if (System.currentTimeMillis() > q.until) { requote(); return@launch say("That price was over a minute old, so here is a new one. Check it, then pay.") }
        val real = s.mainnet; val net = if (real) "mainnet" else "devnet"
        if (real) {
            val usd = q.usd ?: return@launch say("There's no dollar price for SOL right now, so Price Lens can't check the limit. Try again in a minute.")
            if (usd > REAL_LIMIT_USD) return@launch say("Real payments are limited to US$${REAL_LIMIT_USD.toInt()} for now, and this one is about US$${"%.2f".format(usd)}. Nothing was sent.")
        }
        perform {
            val balance = Net.balance(from); _ui.update { it.copy(solBalance = balance) }
            if (balance < q.lamports + Pay.FEE) return@perform if (real) "Your wallet has ${coins(balance / 1e9)} SOL. This payment needs ${coins(q.lamports / 1e9)} SOL plus a fee of 0.000005 SOL. Nothing was sent."
                else "The wallet has too little devnet SOL: tap Get test SOL, then try again."
            val tx = Pay.transfer(from, ask.to, q.lamports, Net.blockhash(), ask.reference, ask.memo)
            val sig = Base58.encodeToString(seeker.signAndSendTransactions(host, listOf(tx)).single())
            val sol = q.lamports.toDouble() / Pay.LAMPORTS
            _ui.update { it.copy(lastTx = sig, message = "Sent. Waiting for Solana to confirm it…") }
            val status = confirm(sig); refreshBalance()
            if (status == "failed") { _ui.update { it.copy(ask = null, quote = null) }; return@perform "Solana refused this payment, so it didn't go through. Only the network fee may have been charged." }
            val paid = Paid(System.currentTimeMillis() / 1000, q.money, q.currency, sol, ask.to, ask.label, sig, net)
            _ui.update { it.copy(history = listOf(paid) + it.history, ask = null, quote = null) }; saveHistory()
            val what = "${"%.9f".format(sol).trimEnd('0').trimEnd('.')} SOL${if (real) "" else " on devnet"}"
            if (status != null) "Paid $what. Solana confirmed it." else "Sent $what, but Solana hasn't confirmed it yet. Check it on Solscan before you leave."
        }
    }

    /** Waits up to about 45 seconds for Solana to confirm a payment. */
    private suspend fun confirm(signature: String): String? {
        repeat(30) { val st = runCatching { Net.status(signature) }.getOrNull(); if (st == "confirmed" || st == "finalized" || st == "failed") return st; delay(1500) }
        return null
    }

    private fun say(m: String) { _ui.update { it.copy(message = m) } }
    private suspend fun perform(action: suspend () -> String?) {
        _ui.update { it.copy(busy = true, message = null) }
        try { action()?.let { say(it) } }
        catch (e: SeekerConnectException) { say(if (!_ui.value.mainnet && (_ui.value.solBalance ?: 0) < 5_000_000) "The payment didn't go through. The wallet has no devnet SOL yet: tap Get test SOL, then try again." else "The wallet didn't send it (${e.code}). Nothing was spent.") }
        catch (e: Exception) { say(e.message ?: "Something went wrong.") }
        finally { _ui.update { it.copy(busy = false) } }
    }

    private fun loadHistory(): List<Paid> = runCatching {
        val a = JSONArray(prefs.getString("history", "[]"))
        List(a.length()) { a.getJSONObject(it).let { o -> Paid(o.getLong("at"), o.getDouble("money"), o.getString("currency"), o.getDouble("sol"), o.getString("to"), o.optString("label").ifEmpty { null }, o.getString("tx"), o.optString("net").ifEmpty { "devnet" }) } }
    }.getOrDefault(emptyList())
    private fun saveHistory() {
        val a = JSONArray(); _ui.value.history.take(100).forEach { p -> a.put(JSONObject().put("at", p.at).put("money", p.money).put("currency", p.currency).put("sol", p.sol).put("to", p.to).put("label", p.label ?: "").put("tx", p.tx).put("net", p.net)) }
        prefs.edit().putString("history", a.toString()).apply()
    }
}
