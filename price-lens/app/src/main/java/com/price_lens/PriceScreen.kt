package com.price_lens

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.price_lens.ui.theme.*
import kotlin.math.abs

/** A price, in your coins: the amount on its tag (both the amount and the money can be corrected), what it cost in SOL a
 *  month ago, then each coin; what you can do with it is pinned at the bottom. */
@Composable
fun PriceScreen(s: UiState, vm: MainViewModel, host: ComponentActivity, onSplit: () -> Unit) {
    val p = s.picked ?: return; val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }; var fixing by remember { mutableStateOf(false) }; var naming by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }; var watching by remember { mutableStateOf(false) }; var more by remember { mutableStateOf(false) }
    val watched = s.watches.firstOrNull { it.amount == p.amount && it.currency == p.currency }
    BackHandler { vm.pick(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Price", { vm.pick(null) }) {
            if (watched != null) Chip("Watching", bg = Mint.copy(alpha = .14f), fg = Mint, line = Mint.copy(alpha = .5f), icon = Icons.Bell) { vm.unwatch(watched) }
            else Chip("Watch", icon = Icons.Bell) { watching = true }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PriceTag {
                Label(if (p.text.isNotEmpty()) "The camera read \"${p.text}\"" else "Your price", TagDim)
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Num(money(p.amount, p.currency), 42.sp, OnTag, Modifier.weight(1f, fill = false).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Correct the amount") { fixing = true })
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).border(1.dp, OnTag.copy(alpha = .25f), RoundedCornerShape(50)).clickable(role = Role.Button, onClickLabel = "Change the money") { changing = true }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        Text("${p.currency.uppercase()} ▾", color = OnTag, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (p.guessed && p.text.isNotEmpty()) Small("No money was printed with this price, so it was read as ${p.currency.uppercase()}, from your phone's region. Tap ${p.currency.uppercase()} to change it.", TagDown, Modifier.padding(top = 4.dp))
                else Small("Wrong? Tap the amount or ${p.currency.uppercase()} to fix it.", TagDim, Modifier.padding(top = 4.dp))
                // Spend or hold, over a month: what this price cost in SOL at the start of CoinGecko's 30-day chart against today (CoinGecko's daily SOL price).
                s.trend?.takeIf { it.currency == p.currency }?.let { t -> Trends.month(p.amount, t.solMonth, vm.price("solana", p.currency))?.let { (at, then, now) ->
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Small("${day(at)}: ${coins(then)} SOL · today: ${coins(now)} SOL", OnTag)
                            Trends.monthWords(then, now, day(at))?.let { Small(it.replaceFirstChar { c -> c.uppercase() }, if (now > then * 1.005) TagDown else if (now < then * 0.995) TagUp else TagDim) }
                        }
                        Spacer(Modifier.width(8.dp))
                        Sparkline(t.solMonth.map { p.amount / it.second }, TagDim)
                    }
                } }
            }
            // The watch is its own story (since the day you saved it), so it sits under the tag, apart from the month.
            watched?.let { w -> Watches.change(w, vm.price("solana", w.currency))?.let { pct ->
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Bell, Mint, 15.dp); Spacer(Modifier.width(8.dp))
                    Small("Your watch, since ${day(w.at).let { d -> if (d == "today") "earlier today" else d }}: " + Watches.words(pct).let { x -> if (x == "the same") "it costs the same in SOL as when you saved it." else "$x in SOL than when you saved it." }, if (pct <= -0.5) Up else if (pct >= 0.5) Down else Dim) }
            } }
            val moves = s.trend?.takeIf { it.currency == p.currency }?.coins.orEmpty()
            val heldIds = s.held.map { it.id }.toSet()
            val list = s.rates?.coins.orEmpty().filter { it.price[p.currency] != null }.sortedWith(compareBy({ it.id != "solana" }, { it.id != Tokens.USDC_ID }, { it.id !in heldIds }, { !it.symbol.equals("SKR", true) }))
            // With a wallet connected: which of your coins covers this price, best first (Covers.rank: enough of it, not a small
            // coin, the steadier 30 days). SOL and USDC always get an answer; other coins only when the wallet holds them.
            val have = if (s.address == null) emptyMap() else Covers.holdings(s.mainnet, s.solBalance, s.held, s.devnetUsdc)
            val ranked = Covers.rank(list.mapNotNull { c -> have[c.id]?.let { h -> Covers.of(c.id, c.symbol, h, p.amount, c.price[p.currency], moves[c.id]?.change30d, s.depth[c.id]?.small == true) } })
            val cover = ranked.associateBy { it.id }
            val order = ranked.map { it.id }
            val sorted = if (ranked.isEmpty()) list else list.sortedBy { c -> order.indexOf(c.id).let { if (it < 0) Int.MAX_VALUE else it } }
            val first = sorted.filter { it.id == "solana" || it.id == Tokens.USDC_ID || it.id in heldIds || it.id in cover || it.symbol.equals("SKR", true) }
            val shown = if (more) sorted else first
            Panel(pad = 0.dp) { Column(Modifier.padding(horizontal = 14.dp)) {
                if (list.isEmpty()) ListRow(if (s.rates == null) "Getting CoinGecko's prices…" else "CoinGecko has no price in ${p.currency.uppercase()} right now", first = true)
                Covers.why(ranked, test = !s.mainnet)?.let { why -> Column(Modifier.padding(top = 12.dp, bottom = 2.dp)) { Label(if (s.mainnet) "Which of your coins covers it" else "Which of your test coins covers it", Mint); Small(why, Paper, Modifier.padding(top = 3.dp)) }
                    Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(1.dp).background(Line)) }
                shown.forEachIndexed { i, c ->
                    val each = c.price[p.currency]!!; val n = p.amount / each; val ch = c.change[p.currency]; val mv = moves[c.id]
                    val steady = c.id == Tokens.USDC_ID; val moved = ch?.let { abs(it) } ?: 0.0
                    val usdLine = p.currency.equals("usd", ignoreCase = true); val cv = cover[c.id]; val unit = (if (!s.mainnet && cv != null) "test " else "") + c.symbol.uppercase()
                    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        CoinMark(c.id, c.symbol); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) { Num("${coins(n)} ${c.symbol.uppercase()}", 19.sp, modifier = Modifier.weight(1f, fill = false))
                                if (cv != null) { Spacer(Modifier.width(8.dp)); if (cv.covers) Badge("Covers it", Up) else Badge("Short by ${coins(cv.shortBy)}", Down) } }
                            if (cv != null) { Small("You hold ${coins(cv.have)} $unit" + (if (c.id == "solana") " · fee counted" else ""), maxLines = 1); Meter(cv.part, Modifier.padding(top = 5.dp, bottom = 4.dp).fillMaxWidth(), fill = if (cv.covers) Up else Down) }
                            listOfNotNull(c.name.takeIf { !it.equals(c.symbol, true) }, if (c.id in heldIds && cv == null) "in your wallet" else null, ch?.takeIf { !steady }?.let { "${Trends.pct(it)} today" }).takeIf { it.isNotEmpty() }?.let { Small(it.joinToString(" · ")) }
                            // What paying in this coin means: a digital dollar holds its value; a coin that moved a lot today may be worth more or less tomorrow.
                            if (steady) Small("Holds its value: a digital dollar", Up) else if (moved >= 8) Small("Moved ${"%.0f".format(moved)}% today: this amount may be worth more or less tomorrow", Down)
                            // A week and a month, from CoinGecko, in the money of the price.
                            listOfNotNull(mv?.change7d?.let { "7 days ${Trends.pct(it)}" }, mv?.change30d?.let { "30 days ${Trends.pct(it)}" }).takeIf { it.isNotEmpty() && !steady }?.let { Small(it.joinToString(" · ") + if (usdLine || mv?.spark.isNullOrEmpty()) "" else " · line in US$") }
                            // A small coin the wallet holds: how much money its top pool holds, so selling a lot of it is not a surprise.
                            s.depth[c.id]?.line()?.let { Small(it) }
                        }
                        // CoinGecko draws the line in US dollars: coloured up or down only when the price is in US dollars too, grey otherwise.
                        mv?.let { Spacer(Modifier.width(8.dp)); Sparkline(it.spark, if (!usdLine) Dim else if ((it.spark.lastOrNull() ?: 0.0) >= (it.spark.firstOrNull() ?: 0.0)) Up else Down) }
                    }
                    if (i < shown.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                }
            } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (list.size > first.size) Chip(if (more) "Fewer coins" else "${list.size - first.size} more coins") { more = !more }
                Chip("Add a coin") { adding = true }
            }
            Small("Prices: Powered by Coingecko API. Coin labels and amounts are worked out by Price Lens.", modifier = Modifier.clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.coingecko.com/en/api"))) })
        }
        // What you can do with this price, always in reach.
        Column(Modifier.fillMaxWidth().background(Ink).navigationBarsPadding().padding(16.dp, 10.dp, 16.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            s.message?.let { Notice(it) { vm.clearMessage() } }
            MainButton("Pay this: scan the shop's code", icon = Icons.Code) { vm.seekCode(true) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("Split", Modifier.weight(1f), Icons.People, onClick = onSplit)
                GhostButton("Get paid", Modifier.weight(1f), Icons.Code) { if (s.address == null) vm.connect(host) else vm.showMine(true) }
                GhostButton("Pay .skr", Modifier.weight(1f)) { naming = true }
            }
        }
    }
    if (adding) AddCoin({ adding = false }) { vm.addCoin(it); adding = false }
    if (naming) NameIt({ naming = false }) { vm.payName(it); naming = false }
    if (fixing) TypeSheet(p.currency, TypeFor.Price, { fixing = false }) { vm.fixPicked(amount = it); fixing = false }
    if (changing) MoneySheet(s, "Which currency is this price in?", { changing = false }) { vm.fixPicked(currency = it); changing = false }
    if (watching) WatchSheet(s, p, { vm.setAlerts(it) }, { watching = false }) { name -> if (vm.watch(name)) watching = false }
}

/** Naming a price to watch. Says exactly what is kept and what the user will be told. */
@Composable
fun WatchSheet(s: UiState, p: Seen, alerts: (Boolean) -> Unit, close: () -> Unit, done: (String) -> Unit) {
    var t by remember { mutableStateOf("") }; val context = LocalContext.current
    val notify = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok -> alerts(ok) }
    val sol = s.price("solana", p.currency)?.let { p.amount / it }
    Sheet(close) {
        Num("Watch ${money(p.amount, p.currency)}", 22.sp)
        Small("Price Lens keeps what this costs in SOL today" + (sol?.let { " (${coins(it)} SOL at CoinGecko's price)" } ?: "") + " and shows you, on Home, whether it has become cheaper or dearer for someone holding SOL." +
            " It compares SOL's price on two days; it does not know what the shop charges today.")
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Bold("Also alert me"); Small("when it moves 5% (checked about every 15 minutes)") }
            androidx.compose.material3.Switch(s.alerts, { on -> if (on && android.os.Build.VERSION.SDK_INT >= 33 && !Alerts.allowed(context)) notify.launch(android.Manifest.permission.POST_NOTIFICATIONS) else alerts(on) }, colors = switchColors())
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(t, { t = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("What is it? (so you know it later)") }, placeholder = { Text("Flight to Tokyo") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { done(t) }))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (x in listOf("Flight", "Headphones", "Rent")) Chip(x) { t = x } }
        Spacer(Modifier.height(14.dp))
        MainButton("Watch it", icon = Icons.Bell) { done(t) }
    }
}

@Composable
fun NameIt(close: () -> Unit, done: (String) -> Unit) {
    var t by remember { mutableStateOf("") }
    Sheet(close) {
        Num("Pay a .skr name", 22.sp)
        Small("Seeker owners can be paid by name. Price Lens looks the name up on Solana and shows who it belongs to before anything is paid.")
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("A .skr name") }, placeholder = { Text("alice.skr") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { done(t) }))
        Spacer(Modifier.height(14.dp))
        MainButton("Find", enabled = t.isNotBlank()) { done(t) }
    }
}

@Composable
fun AddCoin(close: () -> Unit, done: (String) -> Unit) {
    var t by remember { mutableStateOf("") }; var found by remember { mutableStateOf<List<Found>>(emptyList()) }
    LaunchedEffect(t) { if (t.length >= 2) { kotlinx.coroutines.delay(300); found = runCatching { Net.search(t) }.getOrDefault(emptyList()) } }
    Sheet(close) {
        Num("Add a coin", 22.sp)
        Small("Any coin CoinGecko lists. It is shown with every price from now on.")
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Name or symbol") }, placeholder = { Text("bonk") })
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (x in listOf("Bonk", "Jupiter", "Bitcoin")) Chip(x) { t = x } }
        found.take(6).forEachIndexed { i, f -> ListRow("${f.symbol.uppercase()}  ${f.name}", first = i == 0, onClick = { done(f.id) }) }
    }
}

/** Asking to be paid: a Solana Pay code for the price on screen, in SOL at CoinGecko's price now, paying the connected wallet. */
@Composable
fun GetPaidScreen(s: UiState, vm: MainViewModel) {
    val p = s.picked ?: return; val to = s.address
    BackHandler { vm.showMine(false) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Get paid", { vm.showMine(false) }) { NetBadge(s.mainnet) }
        Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val sol = vm.pickedSol()
            if (to == null || sol == null) Notice(if (to == null) "Connect a wallet first: the code pays it." else "There's no CoinGecko price for this right now. Try again in a minute.")
            else PriceTag(hole = false) {
                val link = remember(to, sol, p) { Pay.link(to, sol, "Price Lens: ${money(p.amount, p.currency)}") }
                Label("Show this to the person paying", TagDim, Modifier.align(Alignment.CenterHorizontally))
                val code = rememberQr(link)
                if (code != null) Image(code, "A Solana Pay code for ${coins(sol)} SOL", Modifier.padding(vertical = 10.dp).size(230.dp).align(Alignment.CenterHorizontally)) else Spacer(Modifier.padding(vertical = 10.dp).size(230.dp))
                Num("${coins(sol)} SOL", 32.sp, OnTag, Modifier.align(Alignment.CenterHorizontally))
                Small("${money(p.amount, p.currency)} at CoinGecko's price now${if (s.mainnet) "" else " · devnet, play money"}", TagDim, Modifier.align(Alignment.CenterHorizontally), align = TextAlign.Center)
            }
            if (to != null) Small("Any Solana wallet can scan it. It pays ${short(to)}${if (s.mainnet) "" else " on devnet"}. To have several people pay their share and see who has paid, use Split.")
        }
    }
}
