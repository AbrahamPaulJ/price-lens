package com.price_lens

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.price_lens.ui.theme.*
import java.text.DateFormat
import java.util.Date

/** One line of the list of what was checked before paying: a tick, a cross, or still looking. */
@Composable
private fun Check(state: Boolean?, title: String, sub: String?, first: Boolean = false, quiet: Boolean = false) =
    Row(Modifier.fillMaxWidth().drawBehind { if (!first) drawLine(Line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }.padding(vertical = 10.dp)) {
        Box(Modifier.padding(top = 1.dp).size(20.dp), contentAlignment = Alignment.Center) {
            // A tick means "checked and fine". A line that only tells you something gets a dot, not a tick.
            when { state == null -> CircularProgressIndicator(Modifier.size(15.dp), color = Dim, strokeWidth = 2.dp); state && quiet -> Box(Modifier.size(7.dp).clip(CircleShape).background(Dim)); state -> Ic(Icons.Ok, Up, 19.dp); else -> Ic(Icons.Close, Real, 19.dp) }
        }
        Spacer(Modifier.width(10.dp))
        Column { Bold(title, if (state == false) Real else Paper, maxLines = 3); if (sub != null) Small(sub) }
    }

/** How long ago, in plain words: "just now", "40 seconds ago", "3 minutes ago". */
fun age(seconds: Long): String = when { seconds < 10 -> "just now"; seconds < 90 -> "$seconds seconds ago"; else -> "${seconds / 60} minutes ago" }

/** What Solana takes for a plain payment, in lamports. */
const val FEE_LAMPORTS = 5_000L

/** Whether a wallet holding [have] lamports can pay [quote] and its fee. Null when that is not the phone's to say: the balance
 *  is not known yet, there is no price yet, or the payment is in a coin other than SOL (the wallet checks that one). */
fun covers(have: Long?, quote: Quote?): Boolean? = if (have == null || quote == null || quote.coin != "SOL") null else have >= quote.units + FEE_LAMPORTS

/** Paying a code: how much, to whom, in your money, and what was checked. The price is held for a minute; paying sends
 *  exactly what is shown. The Pay button is pinned at the bottom. */
@Composable
fun PayScreen(s: UiState, vm: MainViewModel, host: ComponentActivity) {
    val a = s.ask ?: return; val q = s.quote; val coin = s.coin
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(q) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    val left = q?.let { ((it.until - now) / 1000).coerceAtLeast(0) } ?: 0L
    BackHandler(enabled = !s.busy) { vm.closeAsk() }
    Column(Modifier.fillMaxSize()) {
        TopBar("Pay ${Scans.who(a)}", { if (!s.busy) vm.closeAsk() }, close = true) { NetBadge(s.mainnet) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (s.mainnet) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Real).padding(12.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Ic(Icons.Warning, Color.White, 18.dp); Spacer(Modifier.width(9.dp)); Text("REAL MONEY · Solana main network", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            PriceTag {
                Label("You pay", TagDim)
                if (q == null) {
                    Num(Scans.asks(a) ?: "…", 38.sp, OnTag, Modifier.padding(top = 4.dp))
                    Small(when {
                        a.token != null && coin == null -> if (s.mainnet) "Checking this coin with CoinGecko…" else "Checking this coin…"
                        a.token != null && coin?.ok == false -> "This coin did not pass its check, so there is no price to pay."
                        !a.hasAmount && s.picked == null -> "This code names no amount. Close it, pick a price, then tap Pay this."
                        else -> "Getting CoinGecko's price…"
                    }, TagDim, Modifier.padding(top = 4.dp))
                } else {
                    Num("${if (q.coin == "SOL") coins(q.amount) else q.exact} ${q.coin}", 38.sp, OnTag, Modifier.padding(top = 4.dp))
                    Small((if (q.fromCamera) "for the ${money(q.money, q.currency)} you picked, at CoinGecko's ${if (q.coin == "SOL") "SOL" else "USD Coin"} price" else "about ${money(q.money, q.currency)} at CoinGecko's price") + (a.message?.let { " · \"$it\"" } ?: ""), TagDim, Modifier.padding(top = 4.dp))
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Meter(left / (HOLD_MS / 1000f), Modifier.weight(1f), fill = if (left > 0) OnTag else TagDown, track = OnTag.copy(alpha = .1f)); Spacer(Modifier.width(10.dp))
                        Text(if (left > 0) "price held $left s" else "over a minute old", color = if (left > 0) OnTag else TagDown, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            // What was checked, before the wallet is asked. Each line names who did the checking.
            Panel(pad = 0.dp) { Column(Modifier.padding(horizontal = 14.dp)) {
                var first = true
                // A test payment says who is paid before anything else: the demo shop is the team's own wallet.
                if (s.trial) { Check(true, "Corner Cafe is Price Lens's own demo shop", "A devnet wallet the team holds. This is a test payment in play money: nothing real is spent.", first, quiet = true); first = false }
                // A code that asks for a coin: CoinGecko on the main network, Price Lens's own list on devnet (CoinGecko has no devnet data).
                if (a.token != null) { Check(coin?.ok, when { coin == null -> "Checking the coin (${Tokens.short(a.token)})"; coin.ok -> "The coin is the real one"; else -> "This coin is refused" }, coin?.say, first); first = false }
                s.payee.let { p -> val who = p?.name ?: short(a.to)
                    // Who you're paying: a Seeker Genesis Token means a real Seeker phone stands behind the address.
                    // Who you're paying. A Seeker Genesis Token is said only when the address holds one; its absence is not news.
                    if (p?.genesis != null) Check(true, "To $who, a Seeker phone owner", "Holds Seeker Genesis Token #${p.genesis}, which only a Seeker phone can\n${a.to}", first)
                    else Check(true, "To $who", a.to, first, quiet = true); first = false }
                if (a.reference.isNotEmpty() || a.memo != null) Check(true, "The shop can find your payment", listOfNotNull(if (a.reference.isNotEmpty()) "Carries the shop's reference" else null, a.memo?.let { "note \"$it\"" }).joinToString(" · "))
                // Whether the wallet can cover it. SOL only: the phone knows the wallet's SOL, and the wallet itself checks any other coin.
                if (q != null && s.address != null) covers(s.solBalance, q)?.let { ok -> val have = s.solBalance ?: 0L; val need = q.units + FEE_LAMPORTS
                    Check(if (ok) true else if (s.dripping) null else false, if (ok) "Your wallet covers it" else if (s.dripping) "Test SOL is on its way to your wallet" else "Not enough SOL in your wallet", "You have ${coins(have / 1e9)} ${if (s.mainnet) "SOL" else "test SOL"}" + (if (s.gifted && !s.mainnet) " (Price Lens sent you 0.05: play money)" else "") + "; " + if (ok) "${coins((have - need) / 1e9)} left after this payment and its fee" else "this payment and its fee need ${coins(need / 1e9)}") }
                // Where the price comes from, and how old it is.
                if (q != null) s.rates?.let { r -> val id = if (q.coin == "SOL") "solana" else Tokens.USDC_ID; val name = if (q.coin == "SOL") "SOL" else "USD Coin"
                    s.price(id, q.currency)?.let { each -> Check(true, "Priced by CoinGecko: 1 $name = ${rate(each, q.currency)}",
                        "Read ${age(now / 1000 - r.at)}, held for one minute. " + (if (q.fromCamera) "It turned ${money(q.money, q.currency)} into the ${q.coin} above." else "The code names the ${q.coin}; this is what it is in your money.")) } }
                Check(true, "Network fee: 0.000005 SOL", if (s.mainnet) "Your wallet may add a little for speed" else "Paid in devnet SOL: play money", quiet = true)
                // Spend now or wait: what this same payment would have cost in SOL a month ago, on CoinGecko's month of SOL.
                if (q != null && q.coin == "SOL") listOfNotNull(s.trend, s.homeTrend).firstOrNull { it.currency == q.currency }?.let { t -> Trends.month(q.money, t.solMonth, s.price("solana", q.currency)) }?.let { (at, then, today) ->
                    Trends.monthWords(then, today, day(at))?.let { w -> Check(true, w.replaceFirstChar { c -> c.uppercase() }, "${coins(then)} SOL then, ${coins(today)} SOL today, for the same ${money(q.money, q.currency)}. CoinGecko's daily SOL price.", quiet = true) } }
            } }
            s.message?.let { Notice(it, color = if (s.busy || s.dripping) Mint else Real) }
        }
        Column(Modifier.fillMaxWidth().background(Ink).navigationBarsPadding().padding(16.dp, 10.dp, 16.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Small(if (s.mainnet) "Real money, up to US$${REAL_LIMIT_USD.toInt()} a payment. Your wallet shows this payment and asks you to approve it." else "Devnet: play money, nothing real is spent. Your wallet asks you to approve.",
                if (s.mainnet) Real else Dim, Modifier.fillMaxWidth(), align = TextAlign.Center)
            // A wallet that cannot cover it is told so on the button, not after the wallet has refused.
            val short = s.address != null && covers(s.solBalance, q) == false
            when {
                s.address == null -> MainButton(if (s.mainnet) "Connect a wallet for real money" else "Connect a wallet", icon = Icons.Wallet) { vm.connect(host) }
                s.busy -> MainButton("Approve it in your wallet…", enabled = false) {}
                s.dripping -> MainButton("Sending you test SOL…", enabled = false) {}
                q != null && left == 0L -> MainButton("Get a new price") { vm.newPrice() }
                short -> MainButton("Not enough SOL to pay this", enabled = false) {}
                else -> MainButton(if (q != null) "Pay ${if (q.coin == "SOL") coins(q.amount) else q.exact} ${q.coin}" else "Pay", enabled = q != null, bg = if (s.mainnet) Real else Mint, fg = if (s.mainnet) Color.White else Ink) { vm.pay(host) }
            }
            if (!s.mainnet && s.address != null && !s.dripping && (short || (s.solBalance ?: 0) < 10_000_000)) GhostButton("Get test SOL (free, play money)", Modifier.fillMaxWidth(), enabled = !s.busy && !s.dripping) { vm.airdrop() }
            else if (short) Small("Add SOL to this wallet, then come back: Price Lens reads the balance again when you return.", Dim, Modifier.fillMaxWidth(), align = TextAlign.Center)
        }
    }
}

/** A payment that went out: a receipt, with the transaction to check on Solscan. */
@Composable
fun PaidScreen(d: Done, s: UiState, close: () -> Unit) {
    val context = LocalContext.current; val p = d.paid
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 14.dp)) { Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 28.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val ok = d.secs != null || d.chain == "finalized" || d.chain == "confirmed"; val asking = d.old && d.chain == null
        Box(Modifier.size(84.dp).clip(CircleShape).background(if (ok) Mint else if (asking) Raised else Warn), contentAlignment = Alignment.Center) {
            if (asking) CircularProgressIndicator(Modifier.size(34.dp), color = Dim, strokeWidth = 3.dp) else Ic(if (ok) Icons.Ok else Icons.Warning, Ink, 44.dp)
        }
        Spacer(Modifier.height(14.dp))
        Num(if (ok) "Paid" else if (d.old) "Payment" else "Sent", 28.sp)
        Small(when {
            d.secs != null -> "Solana confirmed it in ${d.secs} s"
            !d.old -> "Solana hasn't confirmed it yet. Check it on Solscan before you leave."
            d.chain == null -> "Asking Solana about this payment…"
            d.chain == "finalized" -> "Solana has it as final: it cannot be reversed. Checked just now${if (p.net == "mainnet") "" else ", on devnet"}."
            d.chain == "confirmed" -> "Solana has confirmed it. Checked just now${if (p.net == "mainnet") "" else ", on devnet"}."
            d.chain == "failed" -> "Solana says this payment failed."
            d.chain == "not found" -> if (p.net == "devnet") "Solana's devnet no longer has this payment (devnet is wiped from time to time)." else "Solana did not find this payment just now."
            else -> "Solana could not be reached just now. This is what the phone kept."
        }, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp), align = TextAlign.Center)
        PriceTag(hole = false) {
            Row { Label(p.label ?: short(p.to), TagDim, Modifier.weight(1f)); Label(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(p.at * 1000)), TagDim) }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) { Num(money(p.money, p.currency), 38.sp, OnTag, Modifier.weight(1f)); Num("${d.exact} ${p.coin}", 17.sp, OnTag, Modifier.padding(bottom = 6.dp)) }
            Small("at CoinGecko's price${if (d.old) " then" else ""} · ${if (p.net == "devnet") "devnet, play money" else "real money"}", TagDim)
            Box(Modifier.padding(vertical = 12.dp).fillMaxWidth().height(2.dp).drawBehind { drawLine(OnTag.copy(alpha = .2f), Offset(0f, 0f), Offset(size.width, 0f), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))) })
            for ((k, v) in listOf("To" to short(p.to), "Network fee" to d.fee, "Transaction" to "${p.tx.take(8)}…${p.tx.takeLast(4)}"))
                Row(Modifier.padding(vertical = 2.dp)) { Small(k, TagDim, Modifier.weight(1f)); Text(v, color = OnTag, fontSize = 12.5.sp, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("See it on Solscan", Modifier.weight(1f), Icons.Open) { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(solscan(p.tx, p.net)))) }
            GhostButton("Share receipt", Modifier.weight(1f)) {
                val text = "Paid ${money(p.money, p.currency)} (${d.exact} ${p.coin}${if (p.net == "devnet") ", devnet play money" else ""}) to ${p.label ?: short(p.to)} on ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(p.at * 1000))}. On Solana: ${solscan(p.tx, p.net)}"
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share receipt"))
            }
        }
        // Since you paid: the coin's price then (what you paid, divided by the coins it took) against CoinGecko's price now.
        val then = if (p.amount > 0) p.money / p.amount else null; val now = s.price(if (p.coin == "SOL") "solana" else Tokens.USDC_ID, p.currency)
        if (d.old && then != null && then > 0 && now != null) { Spacer(Modifier.height(12.dp)); Panel {
            Row(verticalAlignment = Alignment.CenterVertically) { Label("Since you paid", modifier = Modifier.weight(1f)); if (p.coin == "SOL") Change((now / then - 1) * 100) }
            Bold("${p.coin} was ${rate(then, p.currency)} then and is ${rate(now, p.currency)} now", modifier = Modifier.padding(top = 6.dp), maxLines = 3)
            Small(if (p.coin != "SOL") "USDC is a digital dollar: it holds its value, so this payment costs the same today."
                else "The same ${money(p.money, p.currency)} would take ${coins(p.money / now)} SOL today." + (if (p.net == "mainnet") " The ${coins(p.amount)} SOL you paid is worth ${money(p.amount * now, p.currency)} now." else "") + " CoinGecko's price.", modifier = Modifier.padding(top = 2.dp))
        } }
        if (p.coin == "SOL") { Spacer(Modifier.height(12.dp)); SolMonth(s, p.currency, listOf(p.at), "this payment") }
    }
        MainButton("Done", onClick = close)
    }
}
