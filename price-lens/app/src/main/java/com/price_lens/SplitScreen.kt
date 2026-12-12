package com.price_lens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val Up = Color(0xFF0F6B3F)

/** A small line of prices, oldest on the left. Nothing is drawn for fewer than two points. */
@Composable
fun Sparkline(points: List<Double>, color: Color, width: Dp = 64.dp, height: Dp = 22.dp) {
    if (points.size < 2) return
    Canvas(Modifier.size(width, height)) {
        val lo = points.min(); val hi = points.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val path = Path()
        points.forEachIndexed { i, p ->
            val o = Offset(size.width * i / (points.size - 1), (size.height * (1 - (p - lo) / span)).toFloat())
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        drawPath(path, color, style = Stroke(width = 1.5.dp.toPx()))
    }
}

/** "On 13 Nov this cost 0.0542 SOL; today 0.0737 SOL", with the month as a tiny chart of the cost in SOL. The date is named,
 *  not "30 days ago": CoinGecko's 30-day daily chart starts at 00:00 UTC about 29 days back (31 points: 30 days, then now). */
@Composable
fun MonthLine(amount: Double, currency: String, trend: Trend?, solNow: Double?) {
    val t = trend?.takeIf { it.currency == currency } ?: return
    val (at, then, now) = Trends.month(amount, t.solMonth, solNow) ?: return
    val day = SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "dMMM"), Locale.getDefault()).format(Date(at * 1000))
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("On $day this cost ${coins(then)} SOL; today ${coins(now)} SOL", color = Ink.copy(alpha = .6f), fontSize = 13.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Sparkline(t.solMonth.map { amount / it.second }, Ink.copy(alpha = .55f))
    }
}

/** Choosing how to split the price on screen: how many people, whether the user is one of them, and SOL or USDC. */
@Composable
fun SplitSetup(s: UiState, vm: MainViewModel, host: ComponentActivity, close: () -> Unit) {
    val p = s.picked ?: return close()
    var people by remember { mutableIntStateOf(2) }; var me by remember { mutableStateOf(true) }; var usdc by remember { mutableStateOf(false) }
    val decimals = if (usdc) 6 else 9; val symbol = if (usdc) "USDC" else "SOL"
    val total = Tokens.unitsFor(p.amount, vm.price(if (usdc) Tokens.USDC_ID else "solana", p.currency), decimals)
    val each = total?.let { Splits.cut(it, people) }?.first()
    val codes = if (me) people - 1 else people
    AlertDialog(onDismissRequest = close, title = { Text("Split ${money(p.amount, p.currency)}") },
        text = { Column {
            if (s.address == null) Text("Connect a wallet first: each friend pays their share to it, with their own code.")
            else { Row(verticalAlignment = Alignment.CenterVertically) {
                Text("People", Modifier.weight(1f), fontSize = 16.sp)
                OutlinedButton(onClick = { people-- }, enabled = people > Splits.PEOPLE_MIN, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(44.dp)) { Text("-", fontSize = 20.sp) }
                Text("$people", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp))
                OutlinedButton(onClick = { people++ }, enabled = people < Splits.PEOPLE_MAX, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(44.dp)) { Text("+", fontSize = 20.sp) }
            }
            Row(Modifier.clickable { me = !me }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(me, { me = it }); Text("I'm one of them (my own share isn't asked for)")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!usdc, { usdc = false }, { Text("SOL") }); FilterChip(usdc, { usdc = true }, { Text("USDC") })
            }
            Spacer(Modifier.height(8.dp))
            if (each == null) Text(if (total == null) "Waiting for CoinGecko's price…" else "That amount is too small to split between $people people.")
            else Text("Each pays about ${coins(java.math.BigDecimal.valueOf(each, decimals).toDouble())} $symbol (${money(p.amount / people, p.currency)}), at CoinGecko's price now. " +
                "$codes ${if (codes == 1) "code" else "codes"} to scan, each paying your wallet.", fontSize = 14.sp)
            Text(if (s.mainnet) "Real money: your friends pay real $symbol." else "Devnet: play money, nothing real is paid.", color = if (s.mainnet) Real else Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            s.split?.takeIf { !it.done }?.let { Text("This replaces your open split (${it.paidCount} of ${it.shares.size} paid).", color = Real, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
            }
        } },
        confirmButton = {
            if (s.address == null) TextButton(onClick = { vm.connect(host) }) { Text("Connect wallet") }
            else TextButton(onClick = { vm.makeSplit(people, me, usdc); close() }, enabled = each != null && !s.busy) { Text("Make the codes") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}

/** The split: one Solana Pay code per friend, swiped or tapped through. While this screen is open Price Lens looks on Solana
 *  every 4.5 seconds and ticks a share off once a confirmed payment pays it in full. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitSheet(s: UiState, vm: MainViewModel) {
    val sp = s.split ?: return; val context = LocalContext.current
    val pager = rememberPagerState(pageCount = { sp.shares.size }); val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    LaunchedEffect(sp.at) { while (vm.checkSplit()) delay(4_500) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, 28.dp)) {
        if (sp.real) Text("REAL MONEY · Solana main network", color = Paper, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 10.dp).clip(RoundedCornerShape(8.dp)).background(Real).padding(10.dp, 6.dp))
        Text("Split ${money(sp.money, sp.currency)}", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Text("${sp.people} people${if (sp.includesMe) ", you included" else ""} · ${sp.exact(sp.total)} ${sp.coin} at CoinGecko's price at ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(sp.at * 1000))}" +
            (sp.mine?.let { " · your own share: ${sp.exact(it)} ${sp.coin}" } ?: ""), color = Ink.copy(alpha = .6f), fontSize = 13.sp)
        Text(if (sp.done) "Everyone has paid." else "${sp.paidCount} of ${sp.shares.size} paid", color = if (sp.done) Up else Ink, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        // Tap a share to jump to its code; a tick once it is paid.
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            sp.shares.forEachIndexed { i, x ->
                Text((if (x.paid) "✓ " else "") + x.n, color = if (pager.currentPage == i) Paper else Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (pager.currentPage == i) Ink else if (x.paid) Up.copy(alpha = .18f) else Ink.copy(alpha = .08f))
                        .clickable { scope.launch { pager.animateScrollToPage(i) } }.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
        HorizontalPager(pager) { i -> SharePage(sp, sp.shares[i], context) }
        Text("Paid to your wallet ${sp.to.take(4)}…${sp.to.takeLast(4)}${if (sp.real) "" else " on devnet"}. Price Lens checks Solana every few seconds while this screen is open, " +
            "and ticks a share off only when a confirmed payment pays it in full.", color = Ink.copy(alpha = .55f), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        TextButton(onClick = { ending = true }) { Text("End this split", color = Ink) }
    }
    if (ending) AlertDialog(onDismissRequest = { ending = false }, title = { Text("End this split?") },
        text = { Text(if (sp.done) "Everyone has paid. The split is cleared from Price Lens; the payments stay in your wallet." else "Price Lens stops watching for the ${sp.shares.size - sp.paidCount} unpaid ${if (sp.shares.size - sp.paidCount == 1) "share" else "shares"}. A friend who pays later still pays your wallet, but it won't be ticked off here.") },
        confirmButton = { TextButton(onClick = { vm.endSplit(); ending = false }) { Text("End it") } }, dismissButton = { TextButton(onClick = { ending = false }) { Text("Keep it") } })
}

@Composable
private fun SharePage(sp: Split, x: Share, context: Context) {
    val link = remember(x.reference, x.units) { sp.link(x) }
    val code = remember(link) { qr(link).asImageBitmap() }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Share ${x.n} of ${sp.people}", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Box(contentAlignment = Alignment.Center) {
            Image(code, "A Solana Pay code for ${sp.exact(x.units)} ${sp.coin}", Modifier.size(230.dp).alpha(if (x.paid) .15f else 1f))
            if (x.paid) Text("✓ Paid", color = Paper, fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Up).padding(16.dp, 8.dp))
        }
        Text("${sp.exact(x.units)} ${sp.coin}", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Text(money(sp.moneyOf(x.units), sp.currency), color = Ink.copy(alpha = .6f))
        if (x.paid) {
            Text("Paid by ${x.payer?.let { "${it.take(4)}…${it.takeLast(4)}" } ?: "a wallet"}", color = Up, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(solscan(x.tx!!, sp.net)))) }) { Text("See it on Solscan", color = Ink) }
        } else {
            Text("Waiting for this share…", color = Ink.copy(alpha = .55f), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            x.note?.let { Text(it, color = Real, fontSize = 13.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), "Share ${x.n} of ${sp.people}")) }) { Text("Share link", color = Ink) }
                OutlinedButton(onClick = { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Solana Pay link", link)) }) { Text("Copy", color = Ink) }
            }
        }
    }
}
