package com.price_lens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.price_lens.ui.theme.PriceLensTheme
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import kotlin.math.abs
import kotlin.math.log10

val Ink = Color(0xFF0E0F12); val Paper = Color(0xFFF6F1E7); val Mint = Color(0xFF7CF5C4); val Dim = Color(0xFF9AA0A6); val Warn = Color(0xFFFF8A65)

class MainActivity : ComponentActivity() {
    private var vm: MainViewModel? = null
    /** A solana: payment link opened from another app or a QR scanner. */
    private fun link(intent: Intent?) {
        intent?.data?.toString()?.takeIf { it.startsWith("solana:", true) }?.let { vm?.sawCode(it) }
        // A photo shared from another app: read the prices in it.
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            @Suppress("DEPRECATION") (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { u -> readPhoto(this, u) { vm?.sawPhoto(it) } }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); link(intent) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PriceLensTheme(darkTheme = true) {
                val vm: MainViewModel = viewModel()
                LaunchedEffect(vm) { this@MainActivity.vm = vm; link(intent) }
                val s by vm.ui.collectAsStateWithLifecycle()
                App(s, vm, this)
                SeekerConnectDialogs(vm.dialogs)
            }
        }
    }
}

/** A payment on Solscan, on the network it was made on. */
fun solscan(tx: String, net: String) = "https://solscan.io/tx/$tx" + if (net == "devnet") "?cluster=devnet" else ""
/** The red of real money. */
val Real = Color(0xFFB4441C)

/** Money as people write it in that country: "A$6.50", "€12,90", "¥1,200". */
fun money(amount: Double, currency: String): String = runCatching {
    NumberFormat.getCurrencyInstance().apply { this.currency = Currency.getInstance(currency.uppercase()) }.format(amount)
}.getOrDefault("%.2f %s".format(amount, currency.uppercase()))

/** Enough digits to be useful: 0.0741 SOL, 4.28 USDC, 554 SKR, 3,690,000 BONK. */
fun coins(x: Double): String {
    if (x == 0.0) return "0"
    val digits = (3 - log10(abs(x)).toInt()).coerceIn(0, 8)
    return NumberFormat.getNumberInstance().apply { maximumFractionDigits = digits; minimumFractionDigits = 0 }.format(x)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(s: UiState, vm: MainViewModel, host: ComponentActivity) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) readPhoto(context, u) { vm.sawPhoto(it) } }
    var typing by remember { mutableStateOf(false) }; var choosing by remember { mutableStateOf(false) }; var history by remember { mutableStateOf(false) }; var network by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Ink)) {
        if (allowed) {
            Lens(s.codes, vm::sawText, vm::sawCode, Modifier.fillMaxSize())
            // The aiming box: only prices inside it are read.
            if (!s.codes) Box(Modifier.fillMaxSize().padding(start = 0.dp)) {
                Box(Modifier.align(Alignment.Center).fillMaxWidth(1 - 2 * BOX_LEFT).fillMaxHeight(1 - 2 * BOX_TOP).border(3.dp, Mint.copy(alpha = .85f), RoundedCornerShape(18.dp)))
                Text("Fit the price in the box", color = Paper, fontSize = 14.sp, modifier = Modifier.align(Alignment.Center).offset(y = (-150).dp).background(Ink.copy(alpha = .6f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp))
            }
        }
        else Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
            Text("Price Lens reads prices with your camera, on the phone itself. Nothing is uploaded.", color = Paper, fontSize = 18.sp)
            Spacer(Modifier.height(16.dp)); Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text("Allow the camera") }
            TextButton(onClick = { typing = true }) { Text("Or type a price", color = Mint) }
        }
        // Top: your money, your wallet.
        // The pills wrap onto a second row when they don't fit (a split, history and a long wallet name), never squeezing one.
        FlowRow(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(s.home.uppercase()) { choosing = true }
            // Which money payments use: devnet (play money, the default) or real SOL.
            if (s.mainnet) Pill("Real SOL", Real, Paper) { network = true } else Pill("Devnet") { network = true }
            s.split?.let { sp -> Pill("Split ${sp.paidCount}/${sp.shares.size}", if (sp.done) Up else Ink.copy(alpha = .75f)) { vm.openSplit(true) } }
            if (s.history.isNotEmpty()) Pill("Paid ${s.history.size}") { history = true }
            if (s.address == null) Pill("Connect wallet", Mint, Ink) { vm.connect(host) }
            else Pill((s.me?.name ?: "${s.address.take(4)}…${s.address.takeLast(4)}") + (s.me?.genesis?.let { " · Seeker #$it" } ?: "") + (s.solBalance?.let { " · ${coins(it / 1e9)} SOL" } ?: "")) { vm.disconnect() }
        }
        // Bottom: what the camera read.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Ink.copy(alpha = 0.82f)).navigationBarsPadding().padding(16.dp)) {
            if (s.codes) {
                Text("Point at a Solana Pay code", color = Paper, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { vm.scanCodes(false) }) { Text("Back to prices", color = Mint) }
            } else {
                Text(if (s.seen.isEmpty()) "Point at a price" else "Tap a price", color = Dim, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.seen.forEach { p -> Pill(money(p.amount, p.currency), Paper, Ink, big = true) { vm.pick(p) } }
                    Pill("Type") { typing = true }; Pill("Photo") { photo.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }; Pill("Pay a code") { vm.scanCodes(true) }
                }
                s.rates?.let { Text("Prices: Powered by Coingecko API · ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.at * 1000))}", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp)) }
            }
            s.message?.let { Text(it, color = Warn, modifier = Modifier.padding(top = 8.dp)) }
        }
    }
    if (s.splitOpen && s.split != null) ModalBottomSheet(onDismissRequest = { vm.openSplit(false) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Paper) { SplitSheet(s, vm) }
    if (s.picked != null && s.ask == null && !s.splitOpen) ModalBottomSheet(onDismissRequest = { vm.pick(null) }, containerColor = Paper) { Worth(s, vm, host) }
    // Opens fully, so the Pay button is never hidden below the screen
    if (s.ask != null) ModalBottomSheet(onDismissRequest = { vm.closeAsk() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Paper) { Confirm(s, vm, host) }
    if (typing) TypeIt(s.home, { typing = false }) { vm.typed(it); typing = false }
    if (choosing) ModalBottomSheet(onDismissRequest = { choosing = false }, containerColor = Paper) {
        LazyColumn(Modifier.heightIn(max = 520.dp)) { items(s.rates?.fiat ?: listOf("usd")) { c -> Text("${c.uppercase()}  ${runCatching { Currency.getInstance(c.uppercase()).displayName }.getOrDefault("")}", color = Ink, fontSize = 18.sp, modifier = Modifier.fillMaxWidth().clickable { vm.setHome(c); choosing = false }.padding(16.dp, 12.dp)) } }
    }
    if (history) ModalBottomSheet(onDismissRequest = { history = false }, containerColor = Paper) { History(s.history) }
    if (network) AlertDialog(onDismissRequest = { network = false },
        title = { Text(if (s.mainnet) "Back to play money?" else "Pay with real SOL?") },
        text = { Text(if (s.mainnet) "Payments go back to devnet, Solana's test network, where nothing real is spent."
            else "Payments will spend real SOL from your wallet, on Solana's main network (or real USDC, when a code asks for USDC).\n\nUp to US$${REAL_LIMIT_USD.toInt()} a payment. The price is held for one minute, then you see a new one. Your wallet shows each payment and asks you to approve it.\n\nYou connect your wallet for real SOL separately.") },
        confirmButton = { TextButton(onClick = { vm.setMainnet(!s.mainnet); network = false }) { Text(if (s.mainnet) "Use devnet" else "Use real SOL", color = if (s.mainnet) Mint else Real) } },
        dismissButton = { TextButton(onClick = { network = false }) { Text(if (s.mainnet) "Keep real SOL" else "Stay on devnet") } })
}

/** The price, in every coin. */
@Composable
fun Worth(s: UiState, vm: MainViewModel, host: ComponentActivity) {
    val p = s.picked ?: return; val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }; var fixing by remember { mutableStateOf(false) }; var naming by remember { mutableStateOf(false) }; var money by remember { mutableStateOf(false) }
    var splitting by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, 28.dp)) {
        // Confirm what was read: the amount and the money can both be changed before anything is converted or paid.
        if (p.text.isNotEmpty()) Text("The camera read \"${p.text}\"", color = Ink.copy(alpha = .6f), fontSize = 14.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(money(p.amount, p.currency), color = Ink, fontSize = 44.sp, fontWeight = FontWeight.Black, modifier = Modifier.clickable { fixing = true })
            Spacer(Modifier.width(10.dp)); Pill(p.currency.uppercase(), Ink, Paper) { money = true }
        }
        if (p.guessed) Text("No money was printed with this price, so we used ${p.currency.uppercase()}, from your phone's region. Tap ${p.currency.uppercase()} to change it.", color = Warn.copy(red = .75f), fontSize = 14.sp)
        else Text("Tap the amount or the money to correct them.", color = Ink.copy(alpha = .5f), fontSize = 13.sp)
        Spacer(Modifier.height(4.dp)); Text("is worth", color = Ink.copy(alpha = .6f))
        Spacer(Modifier.height(6.dp))
        // Spend or hold, over a month: what this price cost in SOL at the start of CoinGecko's 30-day chart against today (CoinGecko's daily SOL price).
        MonthLine(p.amount, p.currency, s.trend, vm.price("solana", p.currency))
        Spacer(Modifier.height(4.dp))
        val moves = s.trend?.takeIf { it.currency == p.currency }?.coins.orEmpty()
        val heldIds = s.held.map { it.id }.toSet()
        val list = s.rates?.coins.orEmpty().filter { it.price[p.currency] != null }.sortedWith(compareBy({ it.id !in heldIds && it.id != "solana" && it.id != "usd-coin" }, { it.id !in heldIds }))
        if (list.isEmpty()) Text("Waiting for prices…", color = Ink)
        list.forEach { c ->
            val each = c.price[p.currency]!!; val n = p.amount / each; val ch = c.change[p.currency]
            val steady = c.id == "usd-coin"; val moved = ch?.let { kotlin.math.abs(it) } ?: 0.0
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Ink), contentAlignment = Alignment.Center) { Text(c.symbol.take(3), color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${coins(n)} ${c.symbol}", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("${c.name}${if (c.id in heldIds) " · in your wallet" else ""}" + (ch?.let { " · ${if (it >= 0) "+" else ""}${"%.1f".format(it)}% today" } ?: ""), color = Ink.copy(alpha = .6f), fontSize = 13.sp)
                    // What paying in this coin means: a digital dollar holds its value; a coin that moved a lot today may be worth more or less tomorrow.
                    if (steady) Text("Holds its value: a digital dollar", color = Color(0xFF0F6B3F), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    else if (moved >= 8) Text("Moved ${"%.0f".format(moved)}% today: this amount may be worth more or less tomorrow", color = Color(0xFFB4441C), fontSize = 13.sp)
                    // A week and a month, from CoinGecko, in the money of the price.
                    val mv = moves[c.id]
                    val usdLine = p.currency.equals("usd", ignoreCase = true)
                    listOfNotNull(mv?.change7d?.let { "7 days ${Trends.pct(it)}" }, mv?.change30d?.let { "30 days ${Trends.pct(it)}" }).takeIf { it.isNotEmpty() }
                        ?.let { Text(it.joinToString(" · ") + if (usdLine || mv?.spark.isNullOrEmpty()) "" else " · line in US$", color = Ink.copy(alpha = .5f), fontSize = 12.sp) }
                    // A small coin the wallet holds: how much money its top pool holds, so selling a lot of it is not a surprise.
                    s.depth[c.id]?.line()?.let { Text(it, color = Ink.copy(alpha = .5f), fontSize = 12.sp) }
                }
                moves[c.id]?.let { mv -> Spacer(Modifier.width(8.dp)); Sparkline(mv.spark, if (!p.currency.equals("usd", ignoreCase = true)) Ink.copy(alpha = .45f) else if ((mv.spark.lastOrNull() ?: 0.0) >= (mv.spark.firstOrNull() ?: 0.0)) Up else Real) } // CoinGecko draws it in US dollars: coloured up or down only when the price is in US dollars too, grey otherwise
            }
        }
        TextButton(onClick = { adding = true }) { Text("Add a coin", color = Ink) }
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.scanCodes(true); vm.pick(null) }, colors = ButtonDefaults.buttonColors(containerColor = Ink)) { Text("Pay a code", color = Paper) }
            OutlinedButton(onClick = { naming = true }) { Text("Pay a .skr name", color = Ink) }
            OutlinedButton(onClick = { if (s.address == null) vm.connect(host) else vm.showMine(!s.showMine) }) { Text(if (s.showMine) "Hide my code" else "Ask to be paid", color = Ink) }
            OutlinedButton(onClick = { splitting = true }) { Text("Split the bill", color = Ink) }
        }
        s.message?.let { Text(it, color = Real, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp)) }
        if (s.showMine && s.address != null) vm.pickedSol()?.let { sol ->
            val link = Pay.link(s.address, sol, "Price Lens: ${money(p.amount, p.currency)}")
            Spacer(Modifier.height(14.dp))
            Image(qr(link).asImageBitmap(), "A code for ${coins(sol)} SOL", Modifier.size(220.dp).align(Alignment.CenterHorizontally))
            Text("Scan to pay ${coins(sol)} SOL (${money(p.amount, p.currency)})${if (s.mainnet) "" else " on devnet"}", color = Ink, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
        s.lastTx?.let { tx -> val net = s.history.firstOrNull { it.tx == tx }?.net ?: if (s.mainnet) "mainnet" else "devnet"
            TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(solscan(tx, net)))) }) { Text("See your last payment on Solana", color = Ink) } }
        Text("Prices: Powered by Coingecko API. Coin labels and amounts are worked out by Price Lens.", color = Ink.copy(alpha = .55f), fontSize = 12.sp, modifier = Modifier.clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.coingecko.com/en/api"))) })
    }
    if (adding) AddCoin({ adding = false }) { vm.addCoin(it); adding = false }
    if (naming) NameIt({ naming = false }) { vm.payName(it); naming = false }
    if (splitting) SplitSetup(s, vm, host) { splitting = false }
    if (fixing) TypeIt(p.currency, { fixing = false }) { vm.fixPicked(amount = it); fixing = false }
    if (money) AlertDialog(onDismissRequest = { money = false }, confirmButton = { TextButton(onClick = { money = false }) { Text("Close") } }, title = { Text("Which money is this price in?") },
        text = { LazyColumn(Modifier.heightIn(max = 420.dp)) { items(s.rates?.fiat ?: listOf("usd")) { c -> Text("${c.uppercase()}  ${runCatching { Currency.getInstance(c.uppercase()).displayName }.getOrDefault("")}", Modifier.fillMaxWidth().clickable { vm.fixPicked(currency = c); money = false }.padding(vertical = 10.dp)) } } })
}

/** Paying a code: how much, to whom, in your money. The price is held for a minute; paying sends exactly what is shown. */
@Composable
fun Confirm(s: UiState, vm: MainViewModel, host: ComponentActivity) {
    val a = s.ask ?: return; val q = s.quote
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(q) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    val left = q?.let { ((it.until - now) / 1000).coerceAtLeast(0) } ?: 0L
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, 28.dp)) {
        if (s.mainnet) Text("REAL MONEY · Solana main network", color = Paper, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 10.dp).clip(RoundedCornerShape(8.dp)).background(Real).padding(10.dp, 6.dp))
        Text(a.label ?: "Pay ${a.to.take(4)}…${a.to.takeLast(4)}", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Black)
        a.message?.let { Text(it, color = Ink.copy(alpha = .7f)) }
        Spacer(Modifier.height(12.dp))
        // A code that asks for a coin: what the coin check found, before any amount. The check is named: CoinGecko on the main
        // network, Price Lens's own list on devnet (CoinGecko has no devnet data).
        val coin = s.coin
        if (a.token != null) when {
            coin == null -> Text(if (s.mainnet) "This code asks for a coin (${Tokens.short(a.token)}). Checking it with CoinGecko…" else "This code asks for a coin (${Tokens.short(a.token)}). Checking it…", color = Ink)
            !coin.ok -> Text(coin.say, color = Real, fontWeight = FontWeight.Bold)
            else -> Text("✓ ${coin.say}", color = Color(0xFF0F6B3F), fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
        }
        if (q == null) { if (a.token == null || coin?.ok == true) Text(if (!a.hasAmount && s.picked == null) "This code has no amount. Close it, point the camera at the price, then pay." else "Getting CoinGecko's price…", color = Ink) }
        else {
            Text("${if (q.coin == "SOL") coins(q.amount) else q.exact} ${q.coin}", color = Ink, fontSize = 40.sp, fontWeight = FontWeight.Black)
            Text(if (q.fromCamera) "for the ${money(q.money, q.currency)} the camera read, at CoinGecko's ${if (q.coin == "SOL") "SOL" else "USD Coin"} price" else "about ${money(q.money, q.currency)} at CoinGecko's price", color = Ink.copy(alpha = .7f))
            Text("Network fee: 0.000005 SOL", color = Ink.copy(alpha = .55f), fontSize = 13.sp)
            Text(if (left > 0) "Price held for $left s" else "This price is over a minute old: get a new one before paying.", color = if (left > 0) Ink.copy(alpha = .55f) else Real, fontSize = 13.sp, fontWeight = if (left > 0) FontWeight.Normal else FontWeight.Bold)
        }
        Text("To ${a.to}", color = Ink.copy(alpha = .55f), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        if (a.reference.isNotEmpty()) Text("Carries the shop's reference, so the shop can find your payment.", color = Ink.copy(alpha = .55f), fontSize = 12.sp)
        a.memo?.let { Text("Note to the shop: $it", color = Ink.copy(alpha = .55f), fontSize = 12.sp) }
        // Who you're paying: a Seeker Genesis Token means a real Seeker phone stands behind the address.
        s.payee?.let { p -> val who = p.name ?: "This address"
            if (p.genesis != null) Text("✓ $who holds Seeker Genesis Token #${p.genesis}: a real Seeker owner.", color = Color(0xFF0F6B3F), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            else Text("$who holds no Seeker Genesis Token.", color = Ink.copy(alpha = .6f), fontSize = 14.sp) }
        Text(if (s.mainnet) "Real money, up to US$${REAL_LIMIT_USD.toInt()} a payment. Your wallet shows this payment and asks you to approve it." else "Devnet: play money, nothing real is spent.",
            color = if (s.mainnet) Real else Ink.copy(alpha = .55f), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(14.dp))
        if (s.address == null) Button(onClick = { vm.connect(host) }, colors = ButtonDefaults.buttonColors(containerColor = Ink)) { Text(if (s.mainnet) "Connect a wallet for real SOL" else "Connect a wallet", color = Paper) }
        else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (q != null && left == 0L && !s.busy) Button(onClick = { vm.newPrice() }, colors = ButtonDefaults.buttonColors(containerColor = Ink)) { Text("Get a new price", color = Paper) }
            else Button(onClick = { vm.pay(host) }, enabled = q != null && !s.busy, colors = ButtonDefaults.buttonColors(containerColor = if (s.mainnet) Real else Ink)) {
                Text(if (s.busy) "Waiting…" else if (q != null && (s.mainnet || q.coin != "SOL")) "Pay ${if (q.coin == "SOL") coins(q.amount) else q.exact} ${q.coin}" else "Pay with your wallet", color = Paper) }
            if (!s.mainnet && (s.solBalance ?: 0) < 10_000_000) OutlinedButton(onClick = { vm.airdrop() }, enabled = !s.busy) { Text("Get test SOL", color = Ink) }
        }
        s.message?.let { Text(it, color = Ink, modifier = Modifier.padding(top = 10.dp)) }
    }
}

@Composable
fun History(list: List<Paid>) {
    val context = LocalContext.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, 28.dp)) {
        Text("What you paid", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Text("In your money, at the price when you paid.", color = Ink.copy(alpha = .6f))
        list.take(30).forEach { p ->
            Row(Modifier.fillMaxWidth().clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(solscan(p.tx, p.net)))) }.padding(vertical = 9.dp)) {
                Column(Modifier.weight(1f)) {
                    Text((p.label ?: "${p.to.take(4)}…${p.to.takeLast(4)}") + if (p.net == "devnet") "  · devnet" else "  · real ${p.coin}", color = Ink, fontWeight = FontWeight.Bold)
                    Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(p.at * 1000)), color = Ink.copy(alpha = .6f), fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.End) { Text(money(p.money, p.currency), color = Ink, fontWeight = FontWeight.Bold); Text("${coins(p.amount)} ${p.coin}", color = Ink.copy(alpha = .6f), fontSize = 13.sp) }
            }
        }
        // Real money and play money are added up apart.
        for ((net, name) in listOf("mainnet" to "Real money", "devnet" to "Devnet (play money)")) list.filter { it.net == net }.takeIf { it.isNotEmpty() }?.let { l ->
            Text("$name: ${l.groupBy { it.currency }.entries.joinToString(", ") { (c, x) -> money(x.sumOf { it.money }, c) }}", color = Ink, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
fun NameIt(close: () -> Unit, done: (String) -> Unit) {
    var t by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = close, title = { Text("Pay a .skr name") },
        text = { OutlinedTextField(t, { t = it }, singleLine = true, placeholder = { Text("alice.skr") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { done(t) })) },
        confirmButton = { TextButton(onClick = { done(t) }) { Text("Find") } }, dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}

@Composable
fun TypeIt(home: String, close: () -> Unit, done: (Double) -> Unit) {
    var t by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = close, title = { Text("Type a price in ${home.uppercase()}") },
        text = { OutlinedTextField(t, { t = it }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { Prices.number(t)?.takeIf { it > 0 }?.let(done) })) },
        confirmButton = { TextButton(onClick = { Prices.number(t)?.takeIf { it > 0 }?.let(done) }) { Text("Show") } }, dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}

@Composable
fun AddCoin(close: () -> Unit, done: (String) -> Unit) {
    var t by remember { mutableStateOf("") }; var found by remember { mutableStateOf<List<Found>>(emptyList()) }
    LaunchedEffect(t) { if (t.length >= 2) { kotlinx.coroutines.delay(300); found = runCatching { Net.search(t) }.getOrDefault(emptyList()) } }
    AlertDialog(onDismissRequest = close, title = { Text("Add a coin") }, confirmButton = { TextButton(onClick = close) { Text("Close") } },
        text = { Column { OutlinedTextField(t, { t = it }, singleLine = true, placeholder = { Text("Name or symbol") }); found.forEach { f -> Text("${f.symbol.uppercase()}  ${f.name}", Modifier.fillMaxWidth().clickable { done(f.id) }.padding(vertical = 10.dp)) } } })
}

@Composable
// Non-breaking spaces: a row that wraps (FlowRow) measures a pill by its longest word, so "FfHN…rsHW · 0.5 SOL" would stay on a
// full row and be cut off; as one unbreakable piece it moves to the next row whole.
fun Pill(text: String, bg: Color = Ink.copy(alpha = .75f), fg: Color = Paper, big: Boolean = false, onClick: () -> Unit) =
    Text(text.replace(' ', '\u00A0'), color = fg, fontSize = if (big) 22.sp else 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick).padding(horizontal = if (big) 18.dp else 14.dp, vertical = if (big) 10.dp else 8.dp))

fun qr(text: String, size: Int = 600): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b -> for (x in 0 until size) for (y in 0 until size) b.setPixel(x, y, if (m[x, y]) 0xFF0E0F12.toInt() else 0xFFF6F1E7.toInt()) }
}
