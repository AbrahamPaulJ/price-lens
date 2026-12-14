package com.price_lens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.price_lens.ui.theme.*
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Currency
import java.util.Date
import java.util.Locale

/** "13 Dec" or "Dec 13", as the phone writes dates; "today" for today. The space does not break across lines. */
fun day(at: Long): String { val zone = java.time.ZoneId.systemDefault()
    return if (java.time.Instant.ofEpochSecond(at).atZone(zone).toLocalDate() == java.time.LocalDate.now(zone)) "today"
    else SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "dMMM"), Locale.getDefault()).format(Date(at * 1000)).replace(' ', '\u00A0') }
fun clock(at: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at * 1000))
/** "today 9:12", "yesterday", "9 Dec". */
fun whenWas(at: Long): String { val zone = java.time.ZoneId.systemDefault(); val days = java.time.temporal.ChronoUnit.DAYS.between(java.time.Instant.ofEpochSecond(at).atZone(zone).toLocalDate(), java.time.LocalDate.now(zone)).toInt(); return when { days <= 0 -> "today ${clock(at)}"; days == 1 -> "yesterday"; else -> day(at) } }
fun moneyName(code: String): String = runCatching { Currency.getInstance(code.uppercase()).displayName }.getOrDefault(code.uppercase())

/** The network a wallet is on, as a badge: grey for devnet (play money), red for real money. */
@Composable
fun NetBadge(mainnet: Boolean, long: Boolean = false) = if (mainnet) Badge("Real money", Real, dot = true) else Badge(if (long) "Devnet · play money" else "Devnet", Dim, dot = true)

/** The header of a tab: the app's name or the tab's, and what is always in reach. */
@Composable
fun TabHeader(title: String, content: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Num(title, 21.sp); content() }

@Composable
fun Home(s: UiState, vm: MainViewModel, host: ComponentActivity, onScan: () -> Unit, onType: (TypeFor) -> Unit, onPhoto: () -> Unit, onSample: () -> Unit, onSettings: () -> Unit, onAll: () -> Unit) {
    val context = LocalContext.current
    val sol = s.price("solana", s.home); val move = s.homeTrend?.takeIf { it.currency == s.home }?.coins?.get("solana")
    val today = s.rates?.coins?.firstOrNull { it.id == "solana" }?.change?.get(s.home)
    Column(Modifier.fillMaxSize()) {
        TabHeader("Price Lens") {
            NetBadge(s.mainnet, long = s.address == null); Spacer(Modifier.weight(1f))
            if (s.address != null) Chip(s.me?.name ?: short(s.address), icon = Icons.Wallet, onClick = onSettings)
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Settings", onClick = onSettings), contentAlignment = Alignment.Center) { Ic(Icons.Gear) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 56.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            s.message?.let { Notice(it) { vm.clearMessage() } }
            // The tag: your wallet in your own money, or one SOL's price before a wallet is connected.
            PriceTag {
                val balance = s.solBalance?.let { it / 1e9 }
                if (s.address != null && balance != null && sol != null) {
                    // On devnet the SOL is play money, so it is valued at SOL's real price and said to be test SOL; the coins CoinGecko sees are the main network's and count only there.
                    val coins = if (s.mainnet) s.held.filter { it.id != "solana" } else emptyList()
                    val rest = coins.sumOf { h -> s.price(h.id, s.home)?.let { h.amount * it } ?: (s.price(Tokens.USDC_ID, s.home)?.let { h.usd * it } ?: 0.0) }
                    Label(if (s.mainnet) "Your wallet, in your currency" else "Your test wallet · play money", TagDim)
                    // Play money is not given a big price: the test SOL is the headline, and what that much real SOL would cost is the small print.
                    Num(if (s.mainnet) money(balance * sol + rest, s.home) else "${coins(balance)} test SOL", if (s.mainnet) 42.sp else 34.sp, OnTag, Modifier.padding(top = 4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Small(if (s.mainnet) "${coins(balance)} SOL" + (if (coins.isNotEmpty()) " · ${coins.size} more ${if (coins.size == 1) "coin" else "coins"}" else "") else "worth nothing; real SOL: ${money(balance * sol, s.home)}", TagDim, Modifier.weight(1f), maxLines = 1)
                        today?.let { Change(it, " today", onTag = true) }; Spacer(Modifier.width(8.dp))
                        move?.spark?.let { Sparkline(it, if (s.home == "usd") (if ((it.lastOrNull() ?: 0.0) >= (it.firstOrNull() ?: 0.0)) TagUp else TagDown) else TagDim) }
                    }
                } else {
                    Label("1 SOL right now", TagDim)
                    Num(sol?.let { rate(it, s.home) } ?: "…", 42.sp, OnTag, Modifier.padding(top = 4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (today != null) { Change(today, " today", onTag = true); move?.change7d?.let { Small("  ·  ${Trends.pct(it)} this week", TagDim, maxLines = 1) } }
                        else Small(if (s.rates == null) "Getting CoinGecko's prices…" else moneyName(s.home), TagDim)
                        Spacer(Modifier.weight(1f))
                        move?.spark?.let { Sparkline(it, TagDim) }
                    }
                }
            }
            MainButton("Scan a price or a pay code", icon = Icons.Scan, onClick = onScan)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Quick("Type", Icons.Keys, Modifier.weight(1f)) { onType(TypeFor.Price) }
                Quick("Photo", Icons.Photo, Modifier.weight(1f), onPhoto)
                Quick("Get paid", Icons.Code, Modifier.weight(1f)) { onType(TypeFor.GetPaid) }
                Quick("Split", Icons.People, Modifier.weight(1f)) { onType(TypeFor.Split) }
            }
            s.split?.let { sp -> SplitCard(sp) { vm.openSplit(true) } }
            if (s.watches.isNotEmpty()) Section("Watching", if (s.alerts) "alerts on" else "alerts off") { Panel(pad = 0.dp) { Column(Modifier.padding(horizontal = 14.dp)) { s.watches.take(3).forEachIndexed { i, w -> WatchRow(w, s, i == 0) { vm.open(w.amount, w.currency) } } } } }
            // Someone with nothing to point at and no money to spend: the reader on a sample, and a payment in play money.
            if (s.history.isEmpty()) TryCard(onSample) { vm.tryCafe() }
            if (s.history.isEmpty() && s.looked.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((amount, cur, what) in listOf(Triple(6.5, s.home, "coffee"), Triple(12.9, "eur", "pizza"), Triple(1200.0, "jpy", "ramen"))) Chip("${money(amount, cur)} $what") { vm.open(amount, cur) }
            }
            if (s.address == null) Panel(onClick = { vm.connect(host) }) {
                Row(verticalAlignment = Alignment.CenterVertically) { Mark(icon = Icons.Wallet); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Bold("Connect a wallet"); Small("to pay, split a bill and get paid") }; Ic(Icons.Chevron, Dim, 18.dp) }
            }
            s.rates?.let { r ->
                Section("Live prices", "CoinGecko · ${clock(r.at)}") {
                    val show = (listOfNotNull(r.coins.firstOrNull { it.id == "solana" }, r.coins.firstOrNull { it.id == Tokens.USDC_ID }, r.coins.firstOrNull { it.symbol.equals("SKR", true) }) + r.coins).distinctBy { it.id }.filter { it.price[s.home] != null }.take(3)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        show.forEach { c -> Panel(Modifier.weight(1f), pad = 12.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) { rememberLogo(c.id)?.let { androidx.compose.foundation.Image(it, null, Modifier.size(16.dp).clip(CircleShape)); Spacer(Modifier.width(6.dp)) }; Small(c.symbol.uppercase()) }; Num(rate(c.price[s.home]!!, s.home), 16.sp)
                            if (c.id == Tokens.USDC_ID) Small("steady") else c.change[s.home]?.let { Change(it) } ?: Small(" ")
                        } }
                    }
                }
            }
            val recent = (s.history.take(3).map { it.at to it } + s.looked.take(3).map { it.at to it }).sortedByDescending { it.first }.take(3).map { it.second }
            if (recent.isNotEmpty()) Section("Recent", "See all", onAll) { Panel(pad = 0.dp) { Column(Modifier.padding(horizontal = 14.dp)) { recent.forEachIndexed { i, x ->
                if (x is Paid) PaidRow(x, s, i == 0) { vm.receipt(x) }
                else if (x is Looked) LookedRow(x, s, i == 0) { vm.open(x.amount, x.currency) }
            } } } }
            Small("Prices: Powered by Coingecko API", modifier = Modifier.fillMaxWidth().clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.coingecko.com/en/api"))) }.padding(vertical = 6.dp), align = TextAlign.Center)
        }
    }
}

/** What a newcomer (or a judge) can do with nothing in hand: read a sample menu, and pay the demo shop in play money. */
@Composable
fun TryCard(onSample: () -> Unit, onPay: () -> Unit) = Panel(pad = 0.dp, border = Mint.copy(alpha = .6f)) {
    Column(Modifier.padding(horizontal = 14.dp)) {
        Label("New here? Try it with no money", Mint, Modifier.padding(top = 13.dp, bottom = 2.dp))
        ListRow("Try a sample menu", "A picture of our test card goes through the same reader as Photo", { Mark(icon = Icons.Photo) }, first = true, onClick = onSample) { Ic(Icons.Chevron, Dim, 18.dp) }
        ListRow("Try a test payment", "Corner Cafe, our own demo shop: 0.001 test SOL on devnet. Price Lens sends your wallet the test SOL", { Mark(icon = Icons.Code, color = Ink, bg = Mint) }, onClick = onPay) { Ic(Icons.Chevron, Dim, 18.dp) }
    }
}

/** SOL's last 30 days in [currency], from CoinGecko's daily prices, with a dot on each of the user's own moments ([dots], unix
 *  seconds; [dotIs] and [dotsAre] say what one or several of them are). [extra]: one line above the chart. Nothing is shown
 *  until CoinGecko's month for that currency is on the phone. */
@Composable
fun SolMonth(s: UiState, currency: String, dots: List<Long> = emptyList(), dotIs: String? = null, dotsAre: String? = null, extra: String? = null) {
    val m = listOfNotNull(s.trend, s.homeTrend).firstOrNull { it.currency == currency && it.solMonth.size >= 2 }?.solMonth ?: return
    val first = m.first(); val last = m.last(); val inside = dots.count { it in first.first..last.first }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) { Label("SOL, last 30 days", modifier = Modifier.weight(1f)); Change((last.second / first.second - 1) * 100) }
        if (extra != null) Bold(extra, modifier = Modifier.padding(top = 6.dp), maxLines = 4)
        Spacer(Modifier.height(8.dp))
        MonthChart(m, dots)
        Row(Modifier.padding(top = 2.dp)) { Small(day(first.first), modifier = Modifier.weight(1f)); Small("now") }
        Small("Low ${rate(m.minOf { it.second }, currency)} · high ${rate(m.maxOf { it.second }, currency)} · now ${rate(last.second, currency)}." +
            (if (inside == 1 && dotIs != null) " The ringed dot is $dotIs." else if (inside > 1 && dotsAre != null) " The ringed dots are $dotsAre." else "") + " CoinGecko's daily price.", modifier = Modifier.padding(top = 6.dp))
    }
}

/** A switch whose off state can be seen on a dark card. */
@Composable
fun switchColors() = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Mint, checkedThumbColor = Ink, uncheckedTrackColor = Raised, uncheckedThumbColor = Dim, uncheckedBorderColor = Dim)

@Composable
fun Quick(text: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(CardBg).border(1.dp, Line, RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 11.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Ic(icon); Spacer(Modifier.height(6.dp)); Text(text, color = Paper, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }

@Composable
fun Section(title: String, right: String? = null, onRight: (() -> Unit)? = null, content: @Composable () -> Unit) = Column {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(title, modifier = Modifier.weight(1f))
        if (right != null) Small(right, modifier = if (onRight != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onRight).padding(8.dp, 6.dp) else Modifier)
    }
    content()
}

@Composable
fun SplitCard(sp: Split, onClick: () -> Unit) = Panel(onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) { Label(if (sp.done) "Split, all paid" else "Open split", modifier = Modifier.weight(1f)); Badge("${sp.paidCount} of ${sp.shares.size} paid", if (sp.done) Up else Mint) }
    Row(Modifier.padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Num(money(sp.money, sp.currency), 18.sp, modifier = Modifier.weight(1f)); Small("${sp.people} people · ${sp.coin}${if (sp.real) "" else " · devnet"}")
    }
    Meter(sp.paidCount.toFloat() / sp.shares.size, Modifier.fillMaxWidth())
}

/** A watched price: what it costs in SOL now against the day it was saved, at CoinGecko's price at both moments. */
@Composable
fun WatchRow(w: Watch, s: UiState, first: Boolean, onClick: () -> Unit) {
    val p = s.price("solana", w.currency); val pct = Watches.change(w, p); val now = Watches.solNow(w, p)
    ListRow(w.name, "${money(w.amount, w.currency)} = ${now?.let { coins(it) } ?: "…"} SOL · was ${coins(w.solThen)} ${day(w.at).let { if (it == "today") "earlier today" else "on $it" }}", { Mark(runCatching { Currency.getInstance(w.currency.uppercase()).symbol }.getOrDefault(w.currency.uppercase())) }, first, onClick) {
        if (pct != null) Text(Watches.words(pct), color = if (pct <= -0.5) Up else if (pct >= 0.5) Down else Dim, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
fun PaidRow(p: Paid, s: UiState, first: Boolean, onClick: () -> Unit) {
    // A real payment, then and now: what the coin that was paid is worth today, at CoinGecko's price.
    val id = if (p.coin == "SOL") "solana" else Tokens.USDC_ID
    val today = if (p.net == "mainnet") s.price(id, p.currency)?.let { " · worth ${money(p.amount * it, p.currency)} now" } ?: "" else ""
    ListRow(p.label ?: short(p.to), "Paid · ${whenWas(p.at)}" + (if (p.net == "devnet") " · devnet" else " · real money") + today, { Mark(icon = Icons.Ok, color = if (p.net == "mainnet") Real else Mint) }, first, onClick) {
        Column(horizontalAlignment = Alignment.End) { Num(money(p.money, p.currency), 14.sp); Small("${coins(p.amount)} ${p.coin}", maxLines = 1) }
    }
}

@Composable
fun LookedRow(x: Looked, s: UiState, first: Boolean, onClick: () -> Unit) {
    val now = s.price("solana", x.currency)?.let { x.amount / it }
    ListRow(money(x.amount, x.currency), "Looked at · ${whenWas(x.at)} · ${coins(x.sol)} SOL then", { Mark(icon = Icons.Scan) }, first, onClick) {
        Column(horizontalAlignment = Alignment.End) { Num("${coins(now ?: x.sol)} SOL", 14.sp); Small("now", maxLines = 1) }
    }
}

/** The first launch, once: what the app does, in the user's own money, before anything is asked of them. */
@Composable
fun Welcome(s: UiState, onMoney: () -> Unit, start: () -> Unit) {
    val sol = s.price("solana", s.home); val usdc = s.price(Tokens.USDC_ID, s.home)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp, 28.dp, 20.dp, 20.dp)) {
        PriceTag(Modifier.width(250.dp).rotate(-2f)) {
            Label("Flat white", TagDim); Num(money(6.5, s.home), 40.sp, OnTag)
            Text(if (sol != null && usdc != null) "= ${coins(6.5 / sol)} SOL · ${coins(6.5 / usdc)} USDC" else "= SOL · USDC", color = OnTag, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(26.dp))
        Num("See any price in crypto. Then pay it.", 30.sp, maxLines = 3)
        Spacer(Modifier.height(18.dp))
        for ((icon, title, text) in listOf(Triple(Icons.Scan, "Point the camera", "at a price tag, a menu or a Solana Pay code. It is read on your phone; nothing is uploaded."),
            Triple(Icons.People, "Pay, split or get paid", "in SOL or USDC, at CoinGecko's live price."), Triple(Icons.Bell, "Watch a price", "Save it and see whether it gets cheaper in SOL. Turn alerts on to be told."))) {
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Mark(icon = icon); Spacer(Modifier.width(12.dp)); Column { Bold(title, size = 15.sp); Small(text) } }
        }
        Spacer(Modifier.weight(1f)); Spacer(Modifier.height(18.dp))
        Panel(onClick = onMoney, pad = 12.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Label("Your currency"); Bold("${moneyName(s.home)} (${s.home.uppercase()})") }; Small("Change") } }
        Spacer(Modifier.height(12.dp))
        MainButton("Start", onClick = start)
        Small("Starts on devnet: play money, nothing real is spent.", modifier = Modifier.fillMaxWidth().padding(top = 10.dp), align = TextAlign.Center)
    }
}

@Composable
fun ActivityScreen(s: UiState, vm: MainViewModel) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabHeader("Activity")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 36.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Segments(listOf("Paid", "Looked at", "Watching"), tab) { tab = it }
            when (tab) {
                0 -> if (s.history.isEmpty()) Empty(Icons.Ok, "No payments yet", "Scan a Solana Pay code, or open the test shop on a computer and pay its code with play money.") else {
                    // Real money and play money are added up apart.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((net, name) in listOf("mainnet" to "Real money", "devnet" to "Devnet (play money)")) { val l = s.history.filter { it.net == net }
                            Panel(Modifier.weight(1f), pad = 12.dp) { Small(name); Num(if (l.isEmpty()) "none yet" else l.groupBy { it.currency }.entries.joinToString(" + ") { (c, x) -> money(x.sumOf { it.money }, c) }, 16.sp); if (l.isNotEmpty()) Small("${l.size} ${if (l.size == 1) "payment" else "payments"}") } }
                    }
                    Panel(pad = 0.dp) { Column(Modifier.padding(horizontal = 14.dp)) { s.history.take(40).forEachIndexed { i, p -> PaidRow(p, s, i == 0) { vm.receipt(p) } } } }
                    Small("In your currency, at the price when you paid. Tap a payment for its receipt, checked on Solana.")
                    // Where SOL stood when each payment went out: the month, with the payments on it.
                    SolMonth(s, s.home, s.history.filter { it.coin == "SOL" }.map { it.at }, "your payment", "your payments")
                }
                1 -> if (s.looked.isEmpty()) Empty(Icons.Scan, "Nothing looked at yet", "Every price you scan, type or pick from a photo is kept here, with what it cost in SOL then and now.")
                    else { Panel(pad = 0.dp) { Column(Modifier.padding(horizontal = 14.dp)) { s.looked.forEachIndexed { i, x -> LookedRow(x, s, i == 0) { vm.open(x.amount, x.currency) } } } }
                        Small("What each price cost in SOL when you looked, and what it costs now. Tap one to open it again.")
                        SolMonth(s, s.home, s.looked.map { it.at }, "when you looked at a price", "when you looked at prices") }
                else -> if (s.watches.isEmpty()) Empty(Icons.Bell, "Nothing watched yet", "Open any price and tap Watch. Price Lens keeps what it cost in SOL that day and shows whether it got cheaper for you.")
                    else { Panel(pad = 0.dp) { Column(Modifier.padding(horizontal = 14.dp)) { s.watches.forEachIndexed { i, w -> WatchRow(w, s, i == 0) { vm.open(w.amount, w.currency) } } } }
                        Small(if (s.alerts) "Alerts are on: checked about every 15 minutes, told once per 5% move." else "Alerts are off. Turn them on in Settings to hear when a watched price moves 5%.")
                        SolMonth(s, s.home, s.watches.map { it.at }, "when you started watching", "when you started watching each price") }
            }
        }
    }
}

@Composable
fun Empty(icon: ImageVector, title: String, text: String) = Column(Modifier.fillMaxWidth().padding(24.dp, 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(64.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) { Ic(icon, Dim, 28.dp) }
    Spacer(Modifier.height(14.dp)); Num(title, 18.sp); Spacer(Modifier.height(6.dp)); Small(text, align = TextAlign.Center)
}

/** Settings: everything the old top row of pills did, each with a line saying what it means. */
@Composable
fun SettingsScreen(s: UiState, vm: MainViewModel, host: ComponentActivity, onMoney: () -> Unit, onSample: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    var leaving by remember { mutableStateOf(false) }; var real by remember { mutableStateOf(false) }; var adding by remember { mutableStateOf(false) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> vm.setAlerts(ok) }
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize()) {
        TopBar("Settings", close)
        Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            s.message?.let { Notice(it) { vm.clearMessage() } }
            Label("Wallet")
            Panel(onClick = { if (s.address == null) vm.connect(host) else leaving = true }) { Row(verticalAlignment = Alignment.CenterVertically) {
                Mark(icon = Icons.Wallet); Spacer(Modifier.width(12.dp))
                if (s.address == null) Column(Modifier.weight(1f)) { Bold("No wallet connected"); Small("Needed to pay, split a bill and get paid. Looking at prices needs none.") }
                else Column(Modifier.weight(1f)) { Bold((s.me?.name ?: short(s.address)) + (s.me?.genesis?.let { " · Seeker #$it" } ?: "")); Small((s.solBalance?.let { "${coins(it / 1e9)} ${if (s.mainnet) "SOL" else "devnet SOL"}" } ?: "…") + " · " + if (s.mainnet) "main network" else "devnet") }
                Small(if (s.address == null) "Connect" else "Disconnect", if (s.address == null) Mint else Dim)
            } }
            Label("Currency and coins", modifier = Modifier.padding(top = 6.dp))
            Panel(pad = 0.dp) { Column(Modifier.padding(horizontal = 14.dp)) {
                ListRow("Your currency", "A price with no symbol is read as this", first = true, onClick = onMoney) { Bold(s.home.uppercase()); Ic(Icons.Chevron, Dim, 16.dp) }
                ListRow("Coins shown", "SOL, USDC, SKR and what your wallet holds, plus any you add", onClick = { adding = true }) { Small("Add", Mint) }
            } }
            Label("Network", modifier = Modifier.padding(top = 6.dp))
            Panel {
                Segments(listOf("Devnet · play money", "Real money"), if (s.mainnet) 1 else 0) { i -> if ((i == 1) != s.mainnet) { if (i == 1) real = true else vm.setMainnet(false) } }
                Small(if (s.mainnet) "Payments spend real SOL or USDC from your wallet, up to US$${REAL_LIMIT_USD.toInt()} each. Your wallet asks you to approve every one."
                    else "Solana's test network: nothing real is spent. Each network keeps its own wallet connection.", modifier = Modifier.padding(top = 9.dp))
            }
            Label("Alerts", modifier = Modifier.padding(top = 6.dp))
            Panel { Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Bold("Tell me when a watched price moves 5%"); Small("Checked about every 15 minutes; Android may wait longer to save battery.") }
                Switch(s.alerts, { on -> if (on && Build.VERSION.SDK_INT >= 33 && !Alerts.allowed(context)) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.setAlerts(on) }, colors = switchColors())
            } }
            Label("Try it with no money", modifier = Modifier.padding(top = 6.dp))
            Panel(pad = 0.dp) { Column(Modifier.padding(horizontal = 14.dp)) {
                ListRow("Try a sample menu", "A picture of our test card, read like any photo", first = true, onClick = onSample) { Ic(Icons.Chevron, Dim, 16.dp) }
                ListRow("Try a test payment", "Corner Cafe, our own demo shop: 0.001 test SOL on devnet", onClick = { vm.tryCafe() }) { Ic(Icons.Chevron, Dim, 16.dp) }
            } }
            Label("About", modifier = Modifier.padding(top = 6.dp))
            Panel(pad = 0.dp) { Column(Modifier.padding(horizontal = 14.dp)) {
                fun web(u: String) = context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
                ListRow("Test shop", "Open it on a computer, point this phone at its code", first = true, onClick = { web(BuildConfig.SITE) }) { Ic(Icons.Open, Dim, 16.dp) }
                ListRow("Privacy", "Camera frames never leave the phone", onClick = { web(BuildConfig.SITE + "/privacy") }) { Ic(Icons.Open, Dim, 16.dp) }
                ListRow("Prices: Powered by Coingecko API", "Coin labels and amounts are worked out by Price Lens", onClick = { web("https://www.coingecko.com/en/api") }) { Ic(Icons.Open, Dim, 16.dp) }
                ListRow("Price Lens ${BuildConfig.VERSION_NAME}", "Open source: github.com/AbrahamPaulJ/price-lens")
            } }
        }
    }
    if (adding) AddCoin({ adding = false }) { vm.addCoin(it); adding = false }
    if (leaving) AlertDialog(onDismissRequest = { leaving = false }, title = { Text("Disconnect this wallet?") }, text = { Text("Price Lens forgets ${s.address?.let { short(it) }} on ${if (s.mainnet) "the main network" else "devnet"}. Your coins stay in your wallet.") },
        confirmButton = { TextButton(onClick = { vm.disconnect(); leaving = false }) { Text("Disconnect") } }, dismissButton = { TextButton(onClick = { leaving = false }) { Text("Keep it", color = Dim) } })
    if (real) AlertDialog(onDismissRequest = { real = false }, title = { Text("Pay with real money?") },
        text = { Text("Payments will spend real SOL from your wallet, on Solana's main network (or real USDC, when a code asks for USDC).\n\nUp to US$${REAL_LIMIT_USD.toInt()} a payment. The price is held for one minute, then you see a new one. Your wallet shows each payment and asks you to approve it.\n\nYou connect your wallet for real money separately.") },
        confirmButton = { TextButton(onClick = { vm.setMainnet(true); real = false }) { Text("Use real money", color = Real) } }, dismissButton = { TextButton(onClick = { real = false }) { Text("Stay on devnet", color = Dim) } })
}
