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
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToLong

/** One payment the user made, kept on the phone: [amount] of [coin] (SOL or USDC). [net] is "mainnet" (real money) or "devnet" (play money). */
data class Paid(val at: Long, val money: Double, val currency: String, val amount: Double, val to: String, val label: String?, val tx: String, val net: String = "devnet", val coin: String = "SOL")

/** A price held still while you decide: exactly [units] of [coin] (its smallest units: lamports for SOL, with [decimals]
 *  decimals) will be sent if you pay before [until]. [money] in [currency] is what it's for. */
data class Quote(val units: Long, val money: Double, val currency: String, val usd: Double?, val until: Long, val fromCamera: Boolean,
                 val coin: String = "SOL", val decimals: Int = 9) {
    /** The exact amount, as people write it: "0.0741", "4.2". */
    val exact: String get() = BigDecimal.valueOf(units, decimals).stripTrailingZeros().toPlainString()
    val amount: Double get() = BigDecimal.valueOf(units, decimals).toDouble()
}

/** A payment that went out: what was paid, how long Solana took to confirm it ([secs], null when it has not confirmed yet). */
data class Done(val paid: Paid, val exact: String, val secs: Int?, val fee: String = "0.000005 SOL",
    /** An earlier payment opened from Activity ([old]), and what Solana says about it now ([chain]: "finalized", "confirmed", "failed", "not found", "unreachable"; null while asking). */
    val old: Boolean = false, val chain: String? = null)

/** A payment stopped before the wallet was asked; its message says why. */
class Refused(message: String) : Exception(message)
private fun refuse(message: String): Nothing = throw Refused(message)

/** Real payments are kept small while Price Lens is new. */
const val REAL_LIMIT_USD = 50.0
/** How long a price is held before you must look at a new one. */
const val HOLD_MS = 60_000L

data class UiState(
    val address: String? = null,
    val home: String = Prices.local(),
    val rates: Rates? = null,
    val held: List<Held> = emptyList(),
    /** What the camera is showing now: prices (each where it was seen) and, apart from them, a QR code. */
    val spots: List<Spot> = emptyList(),
    val found: CodeSeen? = null,
    /** The camera picture's width over its height, upright: the outlines on screen are placed with it. */
    val aspect: Float = 0.75f,
    val picked: Seen? = null,
    /** A price is picked and the camera is looking for the shop's code to pay it. */
    val seeking: Boolean = false,
    /** What a picked or shared photo held, while its sheet is open. */
    val photo: PhotoFound? = null,
    /** The payment just made, for its receipt screen. */
    val done: Done? = null,
    val watches: List<Watch> = emptyList(),
    val looked: List<Looked> = emptyList(),
    /** CoinGecko's week and month for the home screen, in the user's own money. */
    val homeTrend: Trend? = null,
    val alerts: Boolean = false,
    val welcomed: Boolean = true,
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
    /** For a code that asks for a coin (USDC): whether that coin passed its check, and what the check said. Null while checking. */
    val coin: CoinCheck? = null,
    /** CoinGecko's 7- and 30-day moves and a month of SOL, in the money of the price on screen. */
    val trend: Trend? = null,
    /** For coins the wallet holds, by coin id: CoinGecko's market cap and top pool (only small coins get a line). */
    val depth: Map<String, Depth> = emptyMap(),
    /** The bill being split, kept across restarts until the user ends it, and whether its screen is open. */
    val split: Split? = null,
    val splitOpen: Boolean = false,
    /** The pay screen was opened by "Try a test payment": it pays Corner Cafe, the team's own demo shop, and says so. */
    val trial: Boolean = false,
    /** Test SOL is on its way to the wallet (devnet), and whether Price Lens has sent this wallet some since the app started. */
    val dripping: Boolean = false,
    val gifted: Boolean = false,
    /** Devnet only: the wallet's test USDC (null until read). */
    val devnetUsdc: Double? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val dialogs = SeekerConnectDialogState()
    // Two wallet links, one per network, each remembering its own wallet: devnet (play money, the default, so judges can try
    // every step with a test wallet) and mainnet (real money, only when the user turns it on).
    // The identity URI is the project's GitHub page: on Dec 12 2026 Solflare blocked every payment from the workers.dev
    // address as "Scam site detected", and Phantom never showed its approval sheet. Fake Wallet then shows "Verification
    // failed" (no assetlinks on github.com), which only a domain of our own would fix.
    private fun link(chain: String, cache: SharedPreferencesAuthorizationCache) = SeekerConnect(
        SeekerConnectConfig(identity = DappIdentity("Price Lens", "https://github.com/AbrahamPaulJ/price-lens", null), chain = chain),
        MwaSeekerLink(getApplication<Application>()), cache, dialogs,
    )
    private val devnet = link("solana:devnet", SharedPreferencesAuthorizationCache(application))
    private val main = link("solana:mainnet", SharedPreferencesAuthorizationCache(application, "SeekerConnectAuthorizationCache.mainnet"))
    private val seeker get() = if (_ui.value.mainnet) main else devnet
    private val addresses = mutableMapOf<Boolean, String?>()
    private val prefs = application.getSharedPreferences("price-lens", Context.MODE_PRIVATE)
    private val _ui = MutableStateFlow(UiState(home = prefs.getString("home", null) ?: Prices.local(), history = loadHistory(), mainnet = prefs.getBoolean("mainnet", false), split = Splits.load(prefs.getString("split", null)),
        watches = Watches.load(prefs.getString("watches", null)), looked = Watches.loadLooked(prefs.getString("looked", null)),
        alerts = prefs.getBoolean("alerts", false), welcomed = prefs.getBoolean("welcomed", false)))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    // Every field with a value of its own is declared ABOVE init. init restores a remembered wallet, and that can call
    // useWallet before init returns: a field declared below init is still null then. 2.1.0 crashed on every start
    // with a remembered wallet for exactly that reason (dripped). FieldOrderTest keeps it so.
    /** Prices read lately, by amount and currency. */
    private val sightings = LinkedHashMap<Pair<Double, String>, Sighting>()
    private var codeAt = 0L
    private var fetching = false
    /** Wallets Price Lens has sent test SOL to by itself since the app started: each is sent some once. */
    private val dripped = mutableSetOf<String>()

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

    /** Debug builds only: looks at screens that need a wallet, on an emulator that has none. Nothing can be signed with it. */
    fun seedWallet(address: String) { addresses[_ui.value.mainnet] = address; useWallet(address) }
    private fun useWallet(address: String?) {
        _ui.update { it.copy(address = address, solBalance = null, me = null, devnetUsdc = null, gifted = address != null && address in dripped) }
        if (address != null) { refreshHeld(address); refreshBalance(); viewModelScope.launch { val m = Seekers.of(address); _ui.update { s -> if (s.address == address) s.copy(me = m) else s } } }
    }

    /** Switches between play money (devnet) and real money (mainnet). Each network keeps its own wallet connection. */
    fun setMainnet(on: Boolean) {
        if (_ui.value.busy || _ui.value.mainnet == on) return
        prefs.edit().putBoolean("mainnet", on).apply(); Net.mainnet = on
        _ui.update { it.copy(mainnet = on, message = null) }
        useWallet(addresses[on]); _ui.value.ask?.let { checkCoin(it) } ?: requote()
    }

    private fun extra() = (_ui.value.held.map { it.id } + prefs.getStringSet("extra", emptySet())!!).toSet()
    private suspend fun refreshRates() { runCatching { Net.rates(extra()) }.onSuccess { r -> _ui.update { it.copy(rates = r) }; refreshHomeTrend() }.onFailure { e -> if (_ui.value.rates == null) say(e.message ?: "No prices yet") } }
    private fun refreshHeld(address: String) = viewModelScope.launch { runCatching { Net.held(address) }.onSuccess { h -> _ui.update { it.copy(held = h) }; refreshRates(); refreshDepth(h) } }
    /** CoinGecko's market cap and top pool for the tokens the wallet holds, so a small coin can say how thin its market is. */
    private suspend fun refreshDepth(held: List<Held>) {
        val byAddress = held.mapNotNull { h -> h.address?.let { it to h.id } }.toMap()
        if (byAddress.isEmpty()) return _ui.update { it.copy(depth = emptyMap()) }
        runCatching { Net.depth(byAddress.keys) }.onSuccess { l -> _ui.update { it.copy(depth = l.mapNotNull { d -> byAddress[d.address]?.let { id -> id to d } }.toMap()) } }
    }
    /** The 7- and 30-day moves in [currency], fetched again when the money changes or after five minutes. */
    private fun refreshTrend(currency: String) = viewModelScope.launch {
        val t = _ui.value.trend
        if (t != null && t.currency == currency && System.currentTimeMillis() / 1000 - t.at < 300) return@launch
        val ids = (_ui.value.rates?.coins?.map { it.id }.orEmpty() + extra()).toSet().ifEmpty { setOf("solana", Tokens.USDC_ID) }
        runCatching { Net.trend(currency, ids) }.onSuccess { n -> _ui.update { s -> if (s.picked?.currency == currency) s.copy(trend = n) else s } }
    }
    /** The week and month in the user's own money, for Home: fetched again when the money changes or after five minutes. */
    private fun refreshHomeTrend() = viewModelScope.launch {
        val home = _ui.value.home; val t = _ui.value.homeTrend
        if (t != null && t.currency == home && System.currentTimeMillis() / 1000 - t.at < 300) return@launch
        val ids = (_ui.value.rates?.coins?.map { it.id }.orEmpty() + extra()).toSet().ifEmpty { setOf("solana", Tokens.USDC_ID) }
        runCatching { Net.trend(home, ids) }.onSuccess { n -> _ui.update { s -> if (s.home == home) s.copy(homeTrend = n) else s } }
    }
    fun refreshBalance() = viewModelScope.launch {
        val a = _ui.value.address ?: return@launch; val real = _ui.value.mainnet
        runCatching { Net.balance(a) }.onSuccess { b -> _ui.update { s -> if (s.address == a && s.mainnet == real) s.copy(solBalance = b) else s }; maybeDrip() }
        // Devnet: the wallet's test USDC, so a price can say whether it covers it. No account yet means none.
        if (!real) runCatching { Net.account(Tokens.ata(a, Tokens.DEVNET_USDC)).let { Tokens.account(it?.first, it?.second) }?.takeIf { it.mint == Tokens.DEVNET_USDC && it.owner == a }?.amount ?: 0L }
            .onSuccess { u -> _ui.update { s -> if (s.address == a && !s.mainnet) s.copy(devnetUsdc = u / 1e6) else s } }
    }

    fun setHome(code: String) { prefs.edit().putString("home", code).apply(); _ui.update { it.copy(home = code, spots = emptyList()) }; sightings.clear(); refreshHomeTrend() }
    fun addCoin(id: String) = viewModelScope.launch { prefs.edit().putStringSet("extra", prefs.getStringSet("extra", emptySet())!! + id).apply(); refreshRates() }

    /** Every price read lately: how many frames it was in, when it was last seen, and where. */
    private class Sighting(val seen: Seen, val count: Int, val at: Long, val box: Box?)

    /** One frame of the camera: the text lines and the QR codes in it, read together. A blurry frame can misread "5.20" as
     *  "$100.99", so a price only shows once three frames agree, and it goes away a few seconds after the camera stops seeing
     *  it. Prices with their money printed come first. A code shows at once and stays for two and a half seconds after it was
     *  last seen, so its card does not flicker. Nothing opens by itself: the user taps a price or the code's card. */
    fun sawFrame(lines: List<TextLine>, codes: List<Pair<String, Box?>>, aspect: Float, now: Long = System.currentTimeMillis()) {
        for (sp in Scans.prices(lines, _ui.value.home)) {
            val k = sp.seen.amount to sp.seen.currency; val old = sightings[k]
            sightings[k] = Sighting(sp.seen, (old?.count ?: 0) + 1, now, sp.box)
        }
        sightings.entries.removeAll { now - it.value.at > 4000 }
        val printed = sightings.values.filter { !it.seen.guessed }.map { it.seen.amount }.toSet() // "€12,90" in one frame, "12,90" in the next: keep the one with its money
        val shown = sightings.values.filter { it.count >= 3 && !(it.seen.guessed && it.seen.amount in printed) }.sortedWith(compareBy({ it.seen.guessed }, { -it.count })).take(6)
            .map { Spot(it.seen, it.box.takeIf { _ -> now - it.at < 1200 }) }
        val code = Scans.best(codes.map { Scans.code(it.first, it.second) })
        if (code != null) codeAt = now
        _ui.update { s -> s.copy(spots = shown, aspect = aspect, found = code ?: s.found?.takeIf { now - codeAt < 2500 }?.copy(box = null)) }
    }
    /** Leaving the camera: what it saw is forgotten. */
    fun clearScan() { sightings.clear(); _ui.update { it.copy(spots = emptyList(), found = null) } }

    /** A photo is one clear picture, so its prices show straight away, without waiting for three frames, and a QR code in it is
     *  read too. Only a payment code and no price: its pay screen opens. Otherwise a sheet shows what was found. */
    fun sawPhoto(text: String?, codes: List<String> = emptyList(), sample: Boolean = false) {
        val found = text?.let { Prices.read(it, _ui.value.home) }.orEmpty()
        val printed = found.filter { !it.guessed }.map { it.amount }.toSet()
        val prices = found.filter { !(it.guessed && it.amount in printed) }.sortedBy { it.guessed }.take(6)
        val code = Scans.best(codes.map { Scans.code(it) })
        when {
            text == null && codes.isEmpty() -> _ui.update { it.copy(photo = null, message = "That photo could not be opened.") }
            prices.isEmpty() && code == null -> _ui.update { it.copy(photo = null, message = "No price or payment code was found in that photo.") }
            prices.isEmpty() && code?.ask != null && !sample -> { _ui.update { it.copy(photo = null) }; review(code.ask) }
            else -> _ui.update { it.copy(photo = PhotoFound(prices, code, sample), message = null) }
        }
    }
    fun closePhoto() = _ui.update { it.copy(photo = null) }
    fun pick(s: Seen?) {
        _ui.update { it.copy(picked = s, ask = null, showMine = false, message = null, seeking = false, photo = null) }
        if (s != null) { refreshTrend(s.currency); remember(s) }
    }
    /** Keeps the price that was looked at, with its cost in SOL now, for Home and Activity. */
    private fun remember(s: Seen) {
        val sol = price("solana", s.currency)?.let { s.amount / it } ?: return
        _ui.update { it.copy(looked = Watches.looked(it.looked, Looked(System.currentTimeMillis() / 1000, s.amount, s.currency, sol))) }
        prefs.edit().putString("looked", Watches.saveLooked(_ui.value.looked)).apply()
    }
    /** Opens a price again (from Home, Activity or an alert) in the money it was in. */
    fun open(amount: Double, currency: String) = pick(Seen(amount, currency, "", true))
    /** From a price: the camera now looks for the shop's code, to pay that price. */
    fun seekCode(on: Boolean) = _ui.update { it.copy(seeking = on && it.picked != null, message = null) }

    /** Watches the price on screen under [name]: its cost in SOL at CoinGecko's price now is kept, to compare with later. */
    fun watch(name: String): Boolean {
        val p = _ui.value.picked ?: return false
        val sol = price("solana", p.currency)?.let { p.amount / it } ?: return false.also { say("There's no CoinGecko price for that right now. Try again in a minute.") }
        val w = Watch(System.currentTimeMillis() / 1000, name.trim().ifEmpty { money(p.amount, p.currency) }, p.amount, p.currency, sol)
        _ui.update { it.copy(watches = (listOf(w) + it.watches).take(Watches.MAX)) }; saveWatches(); return true
    }
    fun unwatch(w: Watch) { _ui.update { it.copy(watches = it.watches.filterNot { x -> x.at == w.at }) }; saveWatches() }
    private fun saveWatches() = prefs.edit().putString("watches", Watches.save(_ui.value.watches)).apply()
    /** Alerts for watched prices, checked in the background about every 15 minutes (Android's shortest). */
    fun setAlerts(on: Boolean) { prefs.edit().putBoolean("alerts", on).apply(); _ui.update { it.copy(alerts = on) }; Alerts.schedule(getApplication(), on) }
    fun welcomed() { prefs.edit().putBoolean("welcomed", true).apply(); _ui.update { it.copy(welcomed = true) } }
    /** Back in front: the background check may have marked watches as told, and the balance may have moved. */
    fun resumed() { _ui.update { it.copy(watches = Watches.load(prefs.getString("watches", null)).ifEmpty { it.watches }) }; refreshBalance() }
    fun clearMessage() = _ui.update { it.copy(message = null) }
    fun closeDone() = _ui.update { if (it.done?.old == true) it.copy(done = null) else it.copy(done = null, picked = null, seeking = false) }
    /** An earlier payment's receipt. Solana is asked, now, where the payment stands and what fee it paid: the receipt shows the network's answer, not the phone's memory. */
    fun receipt(p: Paid) {
        _ui.update { it.copy(done = Done(p, coins(p.amount), null, fee = "…", old = true)) }
        viewModelScope.launch {
            val real = p.net == "mainnet"
            val chain = runCatching { Net.status(p.tx, real) ?: "not found" }.getOrDefault("unreachable")
            val fee = runCatching { Net.transaction(p.tx, real)?.getJSONObject("meta")?.getLong("fee") }.getOrNull()
            _ui.update { s -> if (s.done?.paid?.tx == p.tx) s.copy(done = s.done.copy(chain = chain, fee = fee?.let { "${java.math.BigDecimal.valueOf(it, 9).stripTrailingZeros().toPlainString()} SOL" } ?: "not read")) else s }
        }
    }
    /** Debug builds only (screen checks on an emulator, which has no wallet): puts a payment that really happened into Activity.
     *  The amount, the payee and the time are read from Solana; only its label and its value in money are passed in. */
    fun seedPaid(tx: String, real: Boolean, label: String?, money: Double, currency: String) = viewModelScope.launch {
        val t = runCatching { Net.transaction(tx, real) }.getOrNull() ?: return@launch say("Solana has no transaction $tx")
        val keys = t.getJSONObject("transaction").getJSONObject("message").getJSONArray("accountKeys"); val meta = t.getJSONObject("meta")
        val pre = meta.getJSONArray("preBalances"); val post = meta.getJSONArray("postBalances")
        val i = (0 until keys.length()).maxByOrNull { post.getLong(it) - pre.getLong(it) } ?: return@launch
        val paid = Paid(t.getLong("blockTime"), money, currency, (post.getLong(i) - pre.getLong(i)) / 1e9, keys.getJSONObject(i).getString("pubkey"), label, tx, if (real) "mainnet" else "devnet", "SOL")
        _ui.update { it.copy(history = (listOf(paid) + it.history.filter { h -> h.tx != tx }).sortedByDescending { h -> h.at }) }; saveHistory()
    }
    fun typed(amount: Double) = pick(Seen(amount, _ui.value.home, "", true))
    /** The confirm step: fix what the camera read before converting or paying. */
    fun fixPicked(amount: Double? = null, currency: String? = null) = _ui.update { s -> s.copy(picked = s.picked?.let { p -> p.copy(amount = amount ?: p.amount, currency = currency ?: p.currency, guessed = if (currency != null) false else p.guessed) }) }.also { currency?.let { refreshTrend(it) } }
    /** A payment link opened from another app. */
    fun sawCode(text: String) { Pay.parse(text)?.let { review(it) } }
    /** Opens the pay screen for a request the user chose (the code's card, a photo, a link). */
    fun review(a: Ask, trial: Boolean = false) {
        _ui.update { it.copy(ask = a, seeking = false, photo = null, payee = null, message = null, coin = null, quote = null, done = null, trial = trial) }
        checkCoin(a)
        viewModelScope.launch { val p = Seekers.of(a.to); _ui.update { s -> if (s.ask?.to == a.to) s.copy(payee = p) else s } }
    }
    /** Pay a Seeker owner by their .skr name instead of a code. */
    fun payName(name: String) = viewModelScope.launch {
        val l = Seekers.label(name) ?: return@launch say("Type a .skr name, like alice.skr.")
        perform {
            val owner = Seekers.resolve(l) ?: return@perform "Nobody owns $l.skr."
            _ui.update { it.copy(ask = Ask(owner, null, "$l.skr", null, null), seeking = false, payee = Seeker("$l.skr", null)) }; requote()
            val g = runCatching { Seekers.genesis(owner) }.getOrNull(); _ui.update { s -> if (s.ask?.to == owner) s.copy(payee = Seeker("$l.skr", g)) else s }
            null
        }
    }
    fun showMine(on: Boolean) = _ui.update { it.copy(showMine = on) }
    fun closeAsk() = _ui.update { it.copy(ask = null, payee = null, quote = null, coin = null, trial = false) }

    /** "Try a test payment": opens the pay screen for a fresh Corner Cafe code from our server, as if its QR had been scanned.
     *  Devnet only. Corner Cafe is a demo shop wallet the Price Lens team holds; the screen says so. */
    fun tryCafe() {
        if (_ui.value.mainnet) return say("The test payment uses devnet play money. Switch to Devnet in Settings, then try again.")
        if (fetching || _ui.value.ask != null) return
        fetching = true; _ui.update { it.copy(message = null) }
        viewModelScope.launch {
            runCatching { Net.cafe() }.onSuccess { a -> if (!_ui.value.mainnet) review(a, trial = true) }
                .onFailure { e -> say("The test shop could not be reached (${e.message ?: "no answer"}). Check the connection and try again.") }
            fetching = false
        }
    }

    /** A code that asks for a coin is checked before any price is shown: on Solana's main network against CoinGecko (the USD Coin
     *  CoinGecko lists, at exactly the address CoinGecko gives it), on devnet against Price Lens's list (CoinGecko has no devnet data).
     *  A SOL code needs no check. */
    private fun checkCoin(a: Ask) = viewModelScope.launch {
        val mint = a.token
        if (mint == null) { requote(); return@launch }
        val real = _ui.value.mainnet
        _ui.update { it.copy(coin = null, quote = null) }
        val c = Tokens.fit(Tokens.check(mint, real), a.amount)
        _ui.update { s -> if (s.ask?.token == mint && s.mainnet == real) s.copy(coin = c) else s }
        requote()
    }

    /** The user asked for a new price: what was said about the old one no longer applies. */
    fun newPrice() { _ui.update { it.copy(message = null) }; requote() }

    /** Holds a price for a minute: the exact SOL the code asks for, or the price the camera read turned into SOL at CoinGecko's
     *  price now. Paying sends exactly what's held; after a minute you must look at a new price before paying. */
    fun requote() = viewModelScope.launch {
        if (_ui.value.ask == null) return@launch
        val stale = _ui.value.rates?.let { System.currentTimeMillis() / 1000 - it.at > 90 } ?: true
        if (stale) refreshRates()
        val s = _ui.value; val a = s.ask ?: return@launch
        if (a.token != null) return@launch _ui.update { it.copy(quote = coinQuote(it, a)) }
        val lamports = a.lamports ?: s.picked?.let { p -> price("solana", p.currency)?.let { (p.amount / it * Pay.LAMPORTS).roundToLong() } }
        if (lamports == null || lamports <= 0) return@launch _ui.update { it.copy(quote = null) }
        val sol = lamports.toDouble() / Pay.LAMPORTS
        val (m, c) = if (a.lamports == null) s.picked!!.amount to s.picked.currency else (price("solana", s.home)?.let { sol * it } ?: 0.0) to s.home
        _ui.update { it.copy(quote = Quote(lamports, m, c, price("solana", "usd")?.let { sol * it }, System.currentTimeMillis() + HOLD_MS, a.lamports == null)) }
        maybeDrip()
    }

    /** A quote for a code that asks for a coin, once the coin has passed its check: exactly the code's amount, or the price the
     *  camera read at CoinGecko's price of USDC, rounded to the coin's decimals. Devnet test USDC is priced as USDC. */
    private fun coinQuote(s: UiState, a: Ask): Quote? {
        val c = s.coin?.takeIf { it.ok && it.mint == a.token } ?: return null
        val id = Tokens.USDC_ID
        val units = if (a.amount != null) Tokens.units(a.amount, c.decimals) ?: return null
            else s.picked?.let { p -> Tokens.unitsFor(p.amount, price(id, p.currency), c.decimals) } ?: return null
        if (units <= 0) return null
        val n = BigDecimal.valueOf(units, c.decimals).toDouble()
        val (m, cur) = if (a.amount == null) s.picked!!.amount to s.picked.currency else (price(id, s.home)?.let { n * it } ?: 0.0) to s.home
        return Quote(units, m, cur, price(id, "usd")?.let { n * it }, System.currentTimeMillis() + HOLD_MS, a.amount == null, c.symbol, c.decimals)
    }

    /** What one unit of a coin costs in the given money. */
    fun price(id: String, currency: String): Double? = _ui.value.rates?.coins?.firstOrNull { it.id == id }?.price?.get(currency)
    /** The price that was picked, in SOL. */
    fun pickedSol(): Double? = _ui.value.picked?.let { p -> price("solana", p.currency)?.let { p.amount / it } }

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch { perform(paying = false) { seeker.connect(host); null } }
    fun disconnect() = viewModelScope.launch { perform { seeker.disconnect(); _ui.update { it.copy(held = emptyList(), solBalance = null) }; null } }

    fun airdrop() { viewModelScope.launch { giveSol(auto = false) } }

    /** A devnet wallet that holds less than the open payment needs is sent test SOL without being asked ([Trial.needsSol]). */
    private fun maybeDrip() {
        val s = _ui.value; val a = s.address ?: return
        if (s.ask == null || s.busy || s.dripping) return
        val need = s.quote?.let { if (it.coin == "SOL") it.units + Pay.FEE else Pay.FEE }
        if (!Trial.needsSol(s.mainnet, s.solBalance, need, a in dripped)) return
        dripped += a
        viewModelScope.launch { giveSol(auto = true) }
    }
    /** 0.05 devnet SOL from Price Lens's tap (our server signs the gift, the phone sends it), then the balance is read until
     *  it has arrived, for up to about 20 seconds. */
    private suspend fun giveSol(auto: Boolean) {
        val a = _ui.value.address ?: return
        if (_ui.value.mainnet || _ui.value.dripping) return
        val before = _ui.value.solBalance ?: 0L
        _ui.update { it.copy(dripping = true, message = if (auto) "This test wallet has too little SOL for the payment, so Price Lens is sending it 0.05 test SOL. It's play money." else "Sending 0.05 test SOL. It's play money.") }
        try {
            Net.airdrop(a); dripped += a
            var now = before
            for (i in 0 until 14) { delay(1500); now = runCatching { Net.balance(a) }.getOrDefault(now); if (now > before) break }
            _ui.update { s -> if (s.address == a && !s.mainnet) s.copy(solBalance = now, gifted = true, message = if (now > before) null else "0.05 test SOL is on its way. Devnet can take a minute.") else s }
        } catch (e: Exception) { say(e.message ?: "The test SOL could not be sent. Try Get test SOL in a minute.") }
        finally { _ui.update { it.copy(dripping = false) } }
    }

    /** Pays a Solana Pay code: exactly the amount held in the quote, in SOL or in the coin the code asks for (USDC, once it has
     *  passed its check), to the code's address, with its references and memo.
     *  With real money: the price must be under a minute old, the payment at most $50, and the wallet must hold enough
     *  before it is even asked. Then the wallet asks the user to approve, and Price Lens waits for Solana to confirm. */
    fun pay(host: ComponentActivity) = host.lifecycleScope.launch {
        val s = _ui.value; val ask = s.ask ?: return@launch
        val from = s.address ?: return@launch say("Connect a wallet first.")
        val q = s.quote ?: return@launch say(when {
            ask.token != null && s.coin == null -> "Still checking this coin. Try again in a moment."
            ask.token != null && s.coin?.ok == false -> s.coin.say
            else -> "Point the camera at a price first, or scan a code that has an amount."
        })
        if (System.currentTimeMillis() > q.until) { requote(); return@launch say("That price was over a minute old, so here is a new one. Check it, then pay.") }
        val real = s.mainnet; val net = if (real) "mainnet" else "devnet"
        // The held amount must be in what the code asks for: lamports are never sent as USDC units, or the other way round.
        if ((ask.token == null) != (q.coin == "SOL" && q.decimals == 9)) { _ui.update { it.copy(quote = null) }; checkCoin(ask); return@launch say("The price changed while the code was checked. Check the new one, then pay.") }
        if (real) {
            val usd = q.usd ?: return@launch say("There's no dollar price for ${q.coin} right now, so Price Lens can't check the limit. Try again in a minute.")
            if (usd > REAL_LIMIT_USD) return@launch say("Real payments are limited to US$${REAL_LIMIT_USD.toInt()} for now, and this one is about US$${"%.2f".format(usd)}. Nothing was sent.")
        }
        perform {
            val tx = if (ask.token == null) solTransfer(from, ask, q, real) else coinTransfer(from, ask, q, s.coin, real)
            val sig = Base58.encodeToString(seeker.signAndSendTransactions(host, listOf(tx)).single())
            val sent = System.currentTimeMillis()
            _ui.update { it.copy(lastTx = sig, message = "Sent. Waiting for Solana to confirm it…") }
            val status = confirm(sig); refreshBalance()
            if (status == "failed") { _ui.update { it.copy(ask = null, quote = null, coin = null) }; return@perform "Solana refused this payment, so it didn't go through. Only the network fee may have been charged." }
            val paid = Paid(System.currentTimeMillis() / 1000, q.money, q.currency, q.amount, ask.to, ask.label, sig, net, q.coin)
            _ui.update { it.copy(history = listOf(paid) + it.history, ask = null, quote = null, coin = null, message = null, trial = false,
                done = Done(paid, q.exact, if (status != null) ((System.currentTimeMillis() - sent) / 1000).toInt().coerceAtLeast(1) else null)) }; saveHistory()
            null
        }
    }

    /** A SOL payment, after checking the wallet can cover it and the fee. */
    private suspend fun solTransfer(from: String, ask: Ask, q: Quote, real: Boolean): ByteArray {
        val balance = Net.balance(from); _ui.update { it.copy(solBalance = balance) }
        if (balance < q.units + Pay.FEE) refuse(if (real) "Your wallet has ${coins(balance / 1e9)} SOL. This payment needs ${coins(q.units / 1e9)} SOL plus a fee of 0.000005 SOL. Nothing was sent."
            else "The wallet has too little devnet SOL: tap Get test SOL, then try again.")
        return Pay.transfer(from, ask.to, q.units, Net.blockhash(), ask.reference, ask.memo)
    }

    /** A coin (USDC) payment. Before the wallet is asked: the coin passed its check; its account on the network being paid is
     *  the classic token program's, with the checked decimals; the wallet has SOL for the fee and enough of the coin; and the
     *  payee already has an account for the coin (Price Lens doesn't open one for them). */
    private suspend fun coinTransfer(from: String, ask: Ask, q: Quote, c: CoinCheck?, real: Boolean): ByteArray {
        val mint = ask.token!!
        if (c == null || c.mint != mint) refuse("Still checking this coin. Try again in a moment.")
        if (!c.ok) refuse(c.say)
        if (!Tokens.forNetwork(c, real)) refuse("This coin was checked for the other network. Close the code and scan it again. Nothing was sent.")
        if (ask.to == from) refuse("This code pays your own wallet, so there is nothing to send.")
        if (q.coin != c.symbol || q.decimals != c.decimals) refuse("The price changed while the coin was checked. Get a new price, then pay.")
        Net.account(mint).let { Tokens.mintRefusal(it?.first, it?.second, c.decimals) }?.let { refuse(it) }
        val sol = Net.balance(from); _ui.update { it.copy(solBalance = sol) }
        if (sol < Pay.FEE) refuse(if (real) "Your wallet has no SOL for the network fee (0.000005 SOL). Nothing was sent." else "The wallet has no devnet SOL for the network fee: tap Get test SOL, then try again.")
        val each = Math.pow(10.0, c.decimals.toDouble())
        val mine = Net.account(Tokens.ata(from, mint)).let { Tokens.account(it?.first, it?.second) }?.takeIf { it.mint == mint && it.owner == from }
        if (mine == null || mine.amount < q.units) refuse("Your wallet has ${coins((mine?.amount ?: 0) / each)} ${c.symbol}. This payment needs ${q.exact} ${c.symbol}. Nothing was sent." +
            if (real) "" else " Devnet test USDC is free from Circle's faucet (faucet.circle.com, Solana Devnet).")
        if (mine.frozen) refuse("Your ${c.symbol} account is frozen by the coin's issuer, so it can't pay. Nothing was sent.")
        val theirs = Net.account(Tokens.ata(ask.to, mint)).let { Tokens.account(it?.first, it?.second) }?.takeIf { it.mint == mint && it.owner == ask.to }
            ?: refuse("The person you're paying has no ${c.symbol} account yet, so the payment couldn't arrive. Ask them for a SOL code instead. Nothing was sent.")
        if (theirs.frozen) refuse("The ${c.symbol} account you're paying is frozen by the coin's issuer, so the payment couldn't arrive. Nothing was sent.")
        return Pay.tokenTransfer(from, ask.to, mint, c.decimals, q.units, Net.blockhash(), ask.reference, ask.memo)
    }

    /** Waits up to about 45 seconds for Solana to confirm a payment. */
    private suspend fun confirm(signature: String): String? {
        repeat(30) { val st = runCatching { Net.status(signature) }.getOrNull(); if (st == "confirmed" || st == "finalized" || st == "failed") return st; delay(1500) }
        return null
    }

    /** Splits the price on screen between [people] (2 to 10), in SOL or USDC: the bill at CoinGecko's price now, cut into exact
     *  shares, each a Solana Pay code that pays the connected wallet with its own reference. Replaces any split before it. */
    fun makeSplit(people: Int, includesMe: Boolean, usdc: Boolean) = viewModelScope.launch {
        val p = _ui.value.picked ?: return@launch
        val to = _ui.value.address ?: return@launch say("Connect a wallet first: each share is paid to it.")
        perform {
            if (_ui.value.rates?.let { System.currentTimeMillis() / 1000 - it.at > 90 } != false) refreshRates()
            val real = _ui.value.mainnet; val net = if (real) "mainnet" else "devnet"
            val decimals = if (usdc) 6 else 9
            val total = Tokens.unitsFor(p.amount, price(if (usdc) Tokens.USDC_ID else "solana", p.currency), decimals)
                ?: return@perform "There's no CoinGecko price for that right now. Try again in a minute."
            val mint = if (!usdc) null else if (real) Tokens.USDC else Tokens.DEVNET_USDC
            // A USDC share can only arrive in the wallet's USDC account; Solana Pay wallets don't open one for the person paid.
            if (mint != null && Net.account(Tokens.ata(to, mint)).let { Tokens.account(it?.first, it?.second) }?.takeIf { it.mint == mint && it.owner == to } == null)
                return@perform "Your wallet has no ${if (real) "" else "devnet test "}USDC account yet, so USDC sent to it couldn't arrive. Split in SOL, or " +
                    (if (real) "receive some USDC once first." else "get test USDC once (faucet.circle.com, Solana Devnet).")
            val split = Splits.make(System.currentTimeMillis() / 1000, net, to, if (usdc) "USDC" else "SOL", mint, decimals, p.amount, p.currency, people, includesMe, total)
                ?: return@perform "That amount is too small to split between $people people."
            _ui.update { it.copy(split = split, splitOpen = true, picked = null) }; saveSplit()
            null
        }
    }
    fun openSplit(on: Boolean) = _ui.update { it.copy(splitOpen = on && it.split != null) }
    fun endSplit() { _ui.update { it.copy(split = null, splitOpen = false) }; saveSplit() }

    /** Looks once on Solana for payments to the split's unpaid shares: the latest transactions that name each share's reference,
     *  then each confirmed one is checked (it succeeded, and paid at least the share to this wallet, in the right coin).
     *  Returns whether any share is still unpaid. The split screen calls it every few seconds while it is open. */
    suspend fun checkSplit(): Boolean {
        val start = _ui.value.split ?: return false
        var sp = start
        val used = sp.shares.mapNotNull { it.tx }.toMutableSet()
        for (share in start.shares.filter { !it.paid }) {
            val sigs = runCatching { Net.signatures(share.reference, sp.real) }.getOrNull() ?: continue
            for (i in 0 until sigs.length()) {
                val e = sigs.getJSONObject(i); val sig = e.getString("signature")
                if (sig in used || sig in sp.rejected) continue
                val status = e.optString("confirmationStatus")
                if (e.isNull("err") && status != "confirmed" && status != "finalized") continue // look again next time
                val tx = if (e.isNull("err")) runCatching { Net.transaction(sig, sp.real) }.getOrNull() ?: continue else null
                val v = if (tx == null) Verdict(false, null, "A payment with this code failed on Solana, so it isn't counted.")
                    else Splits.verify(status, tx, sp.to, share.units, sp.mint, share.reference)
                val now = sp.shares.first { it.n == share.n }
                if (v.ok) { used += sig; sp = sp.copy(shares = sp.shares.map { if (it.n == share.n) now.copy(payer = v.payer, tx = sig, note = null) else it }); break }
                sp = sp.copy(rejected = sp.rejected + sig, shares = sp.shares.map { if (it.n == share.n) now.copy(note = v.why) else it })
            }
        }
        if (sp != start) { _ui.update { s -> if (s.split?.at == start.at && s.split.to == start.to) s.copy(split = sp) else s }; saveSplit() }
        return !sp.done
    }
    private fun saveSplit() { _ui.value.split?.let { prefs.edit().putString("split", Splits.save(it)).apply() } ?: prefs.edit().remove("split").apply() }

    private fun say(m: String) { _ui.update { it.copy(message = m) } }
    private suspend fun perform(paying: Boolean = true, action: suspend () -> String?) {
        _ui.update { it.copy(busy = true, message = null) }
        try { action()?.let { say(it) } }
        catch (e: SeekerConnectException) { say(if (!paying) (if (_ui.value.mainnet) "No wallet was connected (${e.code}). Install a Solana wallet such as Solflare, then try again."
                else "No wallet was connected (${e.code}). Price Lens asked for devnet, Solana's test network: if your wallet has a network setting, switch it to Devnet and try again. No wallet yet? Install one such as Solflare.") else if (!_ui.value.mainnet && (_ui.value.solBalance ?: 0) < 5_000_000) "The payment didn't go through. The wallet has no devnet SOL yet: tap Get test SOL, then try again." else "The wallet didn't send it (${e.code}). Nothing was spent.") }
        catch (e: Exception) { say(e.message ?: "Something went wrong.") }
        finally { _ui.update { it.copy(busy = false) } }
    }

    private fun loadHistory(): List<Paid> = runCatching {
        val a = JSONArray(prefs.getString("history", "[]"))
        // "sol" is the amount paid, in "coin" (SOL when missing: payments saved before coins could be paid).
        List(a.length()) { a.getJSONObject(it).let { o -> Paid(o.getLong("at"), o.getDouble("money"), o.getString("currency"), o.getDouble("sol"), o.getString("to"), o.optString("label").ifEmpty { null }, o.getString("tx"), o.optString("net").ifEmpty { "devnet" }, o.optString("coin").ifEmpty { "SOL" }) } }
    }.getOrDefault(emptyList())
    private fun saveHistory() {
        val a = JSONArray(); _ui.value.history.take(100).forEach { p -> a.put(JSONObject().put("at", p.at).put("money", p.money).put("currency", p.currency).put("sol", p.amount).put("to", p.to).put("label", p.label ?: "").put("tx", p.tx).put("net", p.net).put("coin", p.coin)) }
        prefs.edit().putString("history", a.toString()).apply()
    }
}
