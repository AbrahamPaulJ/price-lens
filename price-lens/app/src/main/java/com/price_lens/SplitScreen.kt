package com.price_lens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.price_lens.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal

@Composable
private fun Step(text: String, enabled: Boolean, label: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).border(1.dp, Line, CircleShape).alpha(if (enabled) 1f else .35f).clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) { Text(text, color = Paper, fontSize = 22.sp) }

/** Choosing how to split the price on screen: how many people, whether the user is one of them, and SOL or USDC. */
@Composable
fun SplitSetup(s: UiState, vm: MainViewModel, host: ComponentActivity, close: () -> Unit) {
    val p = s.picked ?: return close()
    var people by remember { mutableIntStateOf(2) }; var me by remember { mutableStateOf(true) }; var usdc by remember { mutableStateOf(false) }
    val decimals = if (usdc) 6 else 9; val symbol = if (usdc) "USDC" else "SOL"
    val total = Tokens.unitsFor(p.amount, vm.price(if (usdc) Tokens.USDC_ID else "solana", p.currency), decimals)
    val each = total?.let { Splits.cut(it, people) }?.first()
    val codes = if (me) people - 1 else people
    Sheet(close) {
        Row(verticalAlignment = Alignment.CenterVertically) { Num("Split ${money(p.amount, p.currency)}", 22.sp, modifier = Modifier.weight(1f)); NetBadge(s.mainnet) }
        if (s.address == null) {
            Small("Connect a wallet first: each friend pays their share to it, with their own code.", modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
            MainButton("Connect a wallet", icon = Icons.Wallet) { vm.connect(host) }
        } else {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Bold("People", modifier = Modifier.weight(1f), size = 16.sp)
                Step("−", people > Splits.PEOPLE_MIN, "One person fewer") { people-- }
                Num("$people", 24.sp, modifier = Modifier.padding(horizontal = 18.dp))
                Step("+", people < Splits.PEOPLE_MAX, "One person more") { people++ }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { me = !me }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(me, { me = it }, Modifier.offset(x = (-12).dp)); Text("I'm one of them (my own share isn't asked for)", Modifier.offset(x = (-12).dp), color = Paper, fontSize = 14.sp)
            }
            Segments(listOf("In SOL", "In USDC"), if (usdc) 1 else 0, Modifier.padding(top = 4.dp)) { usdc = it == 1 }
            Spacer(Modifier.height(12.dp))
            if (each == null) Small(if (total == null) "Getting CoinGecko's price…" else "That amount is too small to split between $people people.")
            else PriceTag(hole = false) {
                Label("Each pays about", TagDim)
                Num("${coins(BigDecimal.valueOf(each, decimals).toDouble())} $symbol", 30.sp, OnTag)
                Small("${money(p.amount / people, p.currency)} each, at CoinGecko's price now · ${if (codes == 1) "1 code to scan; it pays your wallet" else "$codes codes to scan, each paying your wallet"}", TagDim)
            }
            Small(if (s.mainnet) "Real money: your friends pay real $symbol." else "Devnet: play money, nothing real is paid.", if (s.mainnet) Real else Dim, Modifier.padding(top = 8.dp))
            s.split?.takeIf { !it.done }?.let { Small("This replaces your open split (${it.paidCount} of ${it.shares.size} paid).", Real, Modifier.padding(top = 4.dp)) }
            Spacer(Modifier.height(14.dp))
            MainButton("Make the codes", icon = Icons.Code, enabled = each != null && !s.busy) { vm.makeSplit(people, me, usdc); close() }
        }
    }
}

/** The split: one Solana Pay code per friend, swiped or tapped through. While this screen is open Price Lens looks on Solana
 *  every 4.5 seconds and ticks a share off once a confirmed payment pays it in full. */
@Composable
fun SplitScreen(s: UiState, vm: MainViewModel) {
    val sp = s.split ?: return; val context = LocalContext.current
    val pager = rememberPagerState(pageCount = { sp.shares.size }); val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    LaunchedEffect(sp.at) { while (vm.checkSplit()) delay(4_500) }
    BackHandler { vm.openSplit(false) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Split ${money(sp.money, sp.currency)}", { vm.openSplit(false) }) { Badge(if (sp.done) "Everyone has paid" else "${sp.paidCount} of ${sp.shares.size} paid", if (sp.done) Up else Mint) }
        Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (sp.real) Text("REAL MONEY · Solana main network", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Real).padding(12.dp, 8.dp))
            Small("${sp.people} people${if (sp.includesMe) ", you included" else ""} · ${coins(BigDecimal.valueOf(sp.total, sp.decimals).toDouble())} ${sp.coin} in all, at CoinGecko's price at ${clock(sp.at)}" + (if (sp.includesMe) " · your own share is not asked for" else ""))
            // Tap a share to jump to its code; a tick once it is paid.
            if (sp.shares.size > 1) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Raised).padding(3.dp)) {
                sp.shares.forEachIndexed { i, x ->
                    Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).then(if (pager.currentPage == i) Modifier.background(CardBg).border(1.dp, Line, RoundedCornerShape(10.dp)) else Modifier)
                        .clickable(role = Role.Tab, onClickLabel = "Share ${x.n}") { scope.launch { pager.animateScrollToPage(i) } }, contentAlignment = Alignment.Center) {
                        Text((if (x.paid) "✓ " else "") + (if (sp.shares.size <= 4) "Share ${x.n}" else "${x.n}"), color = if (x.paid) Up else if (pager.currentPage == i) Paper else Dim, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
            HorizontalPager(pager, pageSpacing = 12.dp) { i -> SharePage(sp, sp.shares[i], context) }
            Small("Paid to your wallet ${short(sp.to)}${if (sp.real) "" else " on devnet"}. Price Lens checks Solana every few seconds while this screen is open, and marks a share paid only when a confirmed payment pays it in full.")
            GhostButton("End this split", Modifier.fillMaxWidth(), fg = Real) { ending = true }
        }
    }
    if (ending) AlertDialog(onDismissRequest = { ending = false }, title = { Text("End this split?") },
        text = { Text(if (sp.done) "Everyone has paid. The split is cleared from Price Lens; the payments stay in your wallet." else "Price Lens stops watching for the ${sp.shares.size - sp.paidCount} unpaid ${if (sp.shares.size - sp.paidCount == 1) "share" else "shares"}. A friend who pays later still pays your wallet, but it won't be ticked off here.") },
        confirmButton = { TextButton(onClick = { vm.endSplit(); ending = false }) { Text("End it") } }, dismissButton = { TextButton(onClick = { ending = false }) { Text("Keep it", color = Dim) } })
}

@Composable
private fun SharePage(sp: Split, x: Share, context: Context) {
    val link = remember(x.reference, x.units) { sp.link(x) }
    val code = rememberQr(link)
    Column {
        PriceTag(hole = false) {
            Label("Share ${x.n} of ${sp.people}" + if (x.paid) "" else " · scan to pay", TagDim, Modifier.align(Alignment.CenterHorizontally))
            Box(Modifier.padding(vertical = 10.dp).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
                if (code != null) Image(code, "A Solana Pay code for ${sp.exact(x.units)} ${sp.coin}", Modifier.size(220.dp).alpha(if (x.paid) .12f else 1f)) else Spacer(Modifier.size(220.dp))
                if (x.paid) Row(Modifier.clip(RoundedCornerShape(14.dp)).background(TagUp).padding(18.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Ok, Tag, 24.dp); Spacer(Modifier.width(8.dp)); Num("Paid", 26.sp, Tag) }
            }
            Num("${money(sp.moneyOf(x.units), sp.currency)} · ${coins(BigDecimal.valueOf(x.units, sp.decimals).toDouble())} ${sp.coin}", 26.sp, OnTag, Modifier.align(Alignment.CenterHorizontally))
            Small(if (x.paid) "Paid by ${x.payer?.let { short(it) } ?: "a wallet"}" else "Waiting for this share…", if (x.paid) TagUp else TagDim, Modifier.align(Alignment.CenterHorizontally))
            Small("The code asks for exactly ${sp.exact(x.units)} ${sp.coin}", TagDim, Modifier.align(Alignment.CenterHorizontally), align = androidx.compose.ui.text.style.TextAlign.Center)
            x.note?.let { Small(it, TagDown, Modifier.padding(top = 4.dp)) }
        }
        Spacer(Modifier.height(10.dp))
        if (x.paid) GhostButton("See it on Solscan", Modifier.fillMaxWidth(), Icons.Open) { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(solscan(x.tx!!, sp.net)))) }
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("Share link", Modifier.weight(1f)) { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), "Share ${x.n} of ${sp.people}")) }
            GhostButton("Copy link", Modifier.weight(1f)) { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Solana Pay link", link)) }
        }
    }
}
