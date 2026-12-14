package com.price_lens

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.price_lens.ui.theme.*
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import java.util.Currency

class MainActivity : ComponentActivity() {
    private var vm: MainViewModel? = null
    /** What brought the app up: a solana: payment link, a shared photo, or a tap on a watched-price alert. */
    private fun link(intent: Intent?) {
        intent?.data?.toString()?.takeIf { it.startsWith("solana:", true) }?.let { vm?.sawCode(it) }
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            @Suppress("DEPRECATION") (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { u -> readPhoto(this, u) { text, codes -> vm?.sawPhoto(text, codes) } }
        }
        if (BuildConfig.DEBUG) intent?.getStringExtra("seed-wallet")?.let { vm?.seedWallet(it); intent.removeExtra("seed-wallet") }
        if (BuildConfig.DEBUG) intent?.getStringExtra("seed-tx")?.let { vm?.seedPaid(it, intent.getStringExtra("seed-net") == "mainnet", intent.getStringExtra("seed-label")?.replace('_', ' '), intent.getFloatExtra("seed-money", 0f).toDouble(), intent.getStringExtra("seed-currency") ?: "usd"); intent.removeExtra("seed-tx") }
        intent?.getStringExtra(Alerts.CURRENCY)?.let { c -> intent.getDoubleExtra(Alerts.AMOUNT, 0.0).takeIf { it > 0 }?.let { vm?.open(it, c) }; intent.removeExtra(Alerts.CURRENCY) }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); link(intent) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            PriceLensTheme {
                val vm: MainViewModel = viewModel()
                LaunchedEffect(vm) { this@MainActivity.vm = vm; link(intent) }
                val s by vm.ui.collectAsStateWithLifecycle()
                LifecycleResumeEffect(vm) { vm.resumed(); onPauseOrDispose { } }
                Surface(Modifier.fillMaxSize(), color = Ink) { App(s, vm, this) }
                SeekerConnectDialogs(vm.dialogs)
            }
        }
    }
}

enum class Tab { Home, Activity }
/** What a typed amount is for. */
enum class TypeFor { Price, Split, GetPaid }

/** One coin's price in one money, from the rates on screen. */
fun UiState.price(id: String, currency: String): Double? = rates?.coins?.firstOrNull { it.id == id }?.price?.get(currency)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(s: UiState, vm: MainViewModel, host: ComponentActivity) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var typing by remember { mutableStateOf<TypeFor?>(null) }
    var splitting by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) readPhoto(context, u) { text, codes -> vm.sawPhoto(text, codes) } }
    val pickPhoto = { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val closeScan = { scanning = false; vm.clearScan() }
    // "Try a sample menu": the bundled picture of our test card goes through the same reader as a picked photo. Its pay code is a
    // devnet one, so it is left out when real money is on.
    val sample = { val real = s.mainnet; sampleMenu(context)?.let { u -> readPhoto(context, u) { text, codes -> vm.sawPhoto(text, if (real) emptyList() else codes, sample = true) } }; Unit }

    when {
        !s.welcomed -> Welcome(s, { choosing = true }) { vm.welcomed() }
        s.done != null -> PaidScreen(s.done, s) { if (!s.done.old) { closeScan(); tab = Tab.Home }; vm.closeDone() }
        s.ask != null -> PayScreen(s, vm, host)
        s.splitOpen && s.split != null -> SplitScreen(s, vm)
        s.picked != null && s.showMine -> GetPaidScreen(s, vm)
        s.picked != null && !s.seeking -> PriceScreen(s, vm, host, onSplit = { splitting = true })
        scanning || s.seeking -> ScanScreen(s, vm, onClose = { if (s.seeking) vm.seekCode(false) else closeScan() }, onType = { typing = TypeFor.Price }, onPhoto = pickPhoto, onMoney = { choosing = true })
        settings -> SettingsScreen(s, vm, host, onMoney = { choosing = true }, onSample = sample) { settings = false }
        else -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                if (tab == Tab.Home) Home(s, vm, host, onScan = { scanning = true }, onType = { typing = it }, onPhoto = pickPhoto, onSample = sample, onSettings = { settings = true }, onAll = { tab = Tab.Activity })
                else ActivityScreen(s, vm)
                // The list fades out above the bar, so no line of it is cut in half beside the scan button.
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(40.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Ink))))
            }
            BottomBar(tab, { tab = it }) { scanning = true }
            BackHandler(tab != Tab.Home) { tab = Tab.Home }
        }
    }

    // Sheets that can open over any screen.
    typing?.let { what -> TypeSheet(s.home, what, { typing = null }) { amount ->
        typing = null; vm.typed(amount)
        when (what) { TypeFor.Split -> splitting = true; TypeFor.GetPaid -> if (s.address == null) vm.connect(host) else vm.showMine(true); else -> {} }
    } }
    if (splitting) SplitSetup(s, vm, host) { splitting = false }
    s.photo?.let { PhotoSheet(s, it, vm) }
    if (choosing) MoneySheet(s, "Your currency", { choosing = false }) { vm.setHome(it); choosing = false }
}

@Composable
fun BottomBar(tab: Tab, onTab: (Tab) -> Unit, onScan: () -> Unit) =
    Box(Modifier.fillMaxWidth().background(Ink).drawBehind { drawLine(Line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }.navigationBarsPadding().height(68.dp)) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            for ((t, icon) in listOf(Tab.Home to Icons.Home, Tab.Activity to Icons.List)) {
                if (t == Tab.Activity) Spacer(Modifier.width(84.dp))
                Column(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Tab) { onTab(t) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Ic(icon, if (tab == t) Paper else Dim); Spacer(Modifier.height(3.dp))
                    Text(t.name, color = if (tab == t) Paper else Dim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Box(Modifier.align(Alignment.TopCenter).offset(y = (-22).dp).size(72.dp).clip(CircleShape).background(Ink).padding(6.dp).clip(CircleShape).background(Mint)
            .clickable(role = Role.Button, onClickLabel = "Scan a price or a pay code", onClick = onScan), contentAlignment = Alignment.Center) { Ic(Icons.Scan, Ink, 28.dp) }
    }

/** Typing an amount: a label that says what to type, an example, and one-tap examples. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypeSheet(currency: String, what: TypeFor, close: () -> Unit, done: (Double) -> Unit) {
    var t by remember { mutableStateOf("") }
    val go = { Prices.number(t)?.takeIf { it > 0 }?.let(done); Unit }
    Sheet(close) {
        Num(when (what) { TypeFor.Split -> "Split a bill"; TypeFor.GetPaid -> "Get paid"; else -> "Type a price" }, 22.sp)
        Small(when (what) { TypeFor.Split -> "The bill's total, as printed on it."; TypeFor.GetPaid -> "How much you are owed. Price Lens makes a code your friend can scan."; else -> "Any price you see: a tag, a menu, a website." })
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Amount in ${currency.uppercase()}") }, placeholder = { Text("6.50") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { go() }))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (x in if (what == TypeFor.Split) listOf("45", "120", "86.40") else listOf("6.50", "24.90", "399")) Chip(money(x.toDouble(), currency)) { done(x.toDouble()) } }
        Spacer(Modifier.height(14.dp))
        MainButton(if (what == TypeFor.Price) "Show it in crypto" else "Next", enabled = (Prices.number(t) ?: 0.0) > 0, onClick = go)
    }
}

/** The app's bottom sheet: ink card, padded, above the navigation bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = CardBg, contentColor = Paper) {
        Column(Modifier.fillMaxWidth().padding(20.dp, 0.dp, 20.dp, 24.dp), content = content)
    }

/** Choosing a money (44 of them, from CoinGecko's list). */
@Composable
fun MoneySheet(s: UiState, title: String, close: () -> Unit, pick: (String) -> Unit) = Sheet(close) {
    Num(title, 22.sp); Spacer(Modifier.height(6.dp))
    LazyColumn(Modifier.heightIn(max = 460.dp)) {
        items(s.rates?.fiat ?: listOf("usd")) { c ->
            Row(Modifier.fillMaxWidth().clickable { pick(c) }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Bold(c.uppercase(), modifier = Modifier.width(56.dp)); Text(runCatching { Currency.getInstance(c.uppercase()).displayName }.getOrDefault(""), color = Dim, fontSize = 14.sp)
            }
        }
    }
}

/** What a picked or shared photo held: its prices, and its QR code if it has one. */
@Composable
fun PhotoSheet(s: UiState, p: PhotoFound, vm: MainViewModel) = Sheet({ vm.closePhoto() }) {
    Num(if (p.sample) "In the sample menu" else "In this photo", 22.sp); Spacer(Modifier.height(if (p.sample) 4.dp else 10.dp))
    if (p.sample) { Small("Our own test card, not a real cafe. It was read on this phone just now, the way Photo reads your own pictures."); Spacer(Modifier.height(10.dp)) }
    p.code?.let { CodeCard(it, s) { a -> vm.review(a) }; Spacer(Modifier.height(10.dp)) }
    if (p.prices.isNotEmpty()) {
        Label("${p.prices.size} ${if (p.prices.size == 1) "price" else "prices"} found · tap one"); Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { p.prices.forEach { x -> PriceChip(x, s) { vm.pick(x) } } }
    }
}

/** The bundled sample menu (a picture of our test card) as a file the photo reader can open; copied out of the app once. */
fun sampleMenu(context: android.content.Context): Uri? = runCatching {
    val f = java.io.File(context.cacheDir, "sample-menu.png")
    if (!f.exists() || f.length() == 0L) context.resources.openRawResource(R.raw.sample_menu).use { i -> f.outputStream().use { o -> i.copyTo(o) } }
    Uri.fromFile(f)
}.getOrNull()

/** A price found by the camera or in a photo: the price, and what it is in SOL. */
@Composable
fun PriceChip(x: Seen, s: UiState, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Column(modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(Tag).clickable(role = Role.Button, onClick = onClick).padding(13.dp, 8.dp)) {
        Num(money(x.amount, x.currency), 17.sp, OnTag)
        Text(s.price("solana", x.currency)?.let { "${coins(x.amount / it)} SOL" } ?: "tap to see", color = TagDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }

/** A QR code that was read: a payment request with a Review button, or a plain sentence saying what it is instead. */
@Composable
fun CodeCard(c: CodeSeen, s: UiState, glass: Boolean = false, review: (Ask) -> Unit) {
    val a = c.ask
    Row(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).background(if (glass) Color(0xD90C0D10) else Raised)
        .then(Modifier.drawBehind { }).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Mark(icon = Icons.Code, color = if (a != null) Ink else Dim, bg = if (a != null) Mint else Raised); Spacer(Modifier.width(12.dp))
        if (a == null) Column(Modifier.weight(1f)) { Label("Not a payment code"); Small(c.say, Paper) }
        else {
            Column(Modifier.weight(1f)) {
                Label("Pay code found", Mint)
                Bold(Scans.who(a) + (Scans.asks(a)?.let { " · $it" } ?: ""), size = 15.sp)
                val about = a.sol?.let { sol -> s.price("solana", s.home)?.let { "about ${money(sol * it, s.home)}" } }
                Small(listOfNotNull(about ?: if (!a.hasAmount) "no amount: you choose the price" else null, if (s.mainnet) "real money" else "devnet").joinToString(" · "))
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.height(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(13.dp)).background(Mint).clickable(role = Role.Button) { review(a) }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text("Review", color = Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

/** A line of the app's own that says what went wrong or what happened, with a way to put it away. */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier, color: Color = Warn, close: (() -> Unit)? = null) =
    Row(modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(color.copy(alpha = .12f)).padding(12.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Ic(Icons.Warning, color, 18.dp); Spacer(Modifier.width(10.dp)); Text(text, Modifier.weight(1f), color = Paper, fontSize = 13.sp, lineHeight = 18.sp)
        if (close != null) Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Dismiss", onClick = close), contentAlignment = Alignment.Center) { Ic(Icons.Close, Dim, 16.dp) }
    }
