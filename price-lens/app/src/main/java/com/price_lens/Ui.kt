package com.price_lens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.price_lens.ui.theme.*
import java.text.NumberFormat
import java.util.Currency
import kotlin.math.abs
import kotlin.math.log10

// ---------- words and numbers ----------

/** A payment on Solscan, on the network it was made on. */
fun solscan(tx: String, net: String) = "https://solscan.io/tx/$tx" + if (net == "devnet") "?cluster=devnet" else ""

/** Money as people write it in that country: "A$6.50", "€12,90", "¥1,200". */
fun money(amount: Double, currency: String): String = runCatching {
    // Each money's own decimals (yen has none), whatever the phone's region.
    val c = Currency.getInstance(currency.uppercase()); val d = c.defaultFractionDigits.coerceAtLeast(0)
    NumberFormat.getCurrencyInstance().apply { this.currency = c; minimumFractionDigits = d; maximumFractionDigits = d }.format(amount)
}.getOrDefault("%.2f %s".format(amount, currency.uppercase()))

/** A coin's price: like [money], but a price under a tenth keeps three digits that mean something ($0.00859, not $0.01). */
fun rate(price: Double, currency: String): String = if (price <= 0 || price >= 0.1) money(price, currency) else runCatching {
    val digits = (2 - kotlin.math.floor(log10(price)).toInt()).coerceIn(2, 10)
    NumberFormat.getCurrencyInstance().apply { this.currency = Currency.getInstance(currency.uppercase()); minimumFractionDigits = 2; maximumFractionDigits = digits }.format(price)
}.getOrDefault(money(price, currency))

/** Enough digits to be useful: 0.0741 SOL, 4.28 USDC, 554 SKR, 3,690,000 BONK. */
fun coins(x: Double): String {
    if (x == 0.0) return "0"
    // One rule on every screen, so two amounts side by side can be compared: 100 and over, whole numbers; 1 to 100, two decimals
    // (24.90 USDC); under 1, three digits that mean something, never fewer than three decimals (0.430 beside 0.429).
    val a = abs(x)
    val (min, max) = when { a >= 100 -> 0 to 0; a >= 1 -> 2 to 2; else -> 3 to (2 - kotlin.math.floor(log10(a)).toInt()).coerceIn(3, 9) }
    return NumberFormat.getNumberInstance().apply { maximumFractionDigits = max; minimumFractionDigits = min }.format(x)
}

fun short(address: String) = "${address.take(4)}…${address.takeLast(4)}"

fun qr(text: String, size: Int = 600): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val px = IntArray(size * size) { i -> if (m[i % size, i / size]) 0xFF0E0F12.toInt() else 0xFFF6F1E7.toInt() }
    return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
}

/** A QR code's picture, made off the main thread; null for the moment it takes. */
@Composable
fun rememberQr(text: String): androidx.compose.ui.graphics.ImageBitmap? =
    androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, text) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { qr(text).asImageBitmap() } }.value

// ---------- icons: drawn here, so the app carries no icon library ----------

private fun icon(d: String): ImageVector = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .addPath(PathParser().parsePathString(d).toNodes(), stroke = SolidColor(Color.White), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()

object Icons {
    val Scan by lazy { icon("M4 8V6a2 2 0 0 1 2-2h2M16 4h2a2 2 0 0 1 2 2v2M20 16v2a2 2 0 0 1-2 2h-2M8 20H6a2 2 0 0 1-2-2v-2M8 12h8") }
    val Home by lazy { icon("M4 11l8-7 8 7v8a1 1 0 0 1-1 1h-4v-6h-6v6H5a1 1 0 0 1-1-1z") }
    val List by lazy { icon("M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01") }
    val Keys by lazy { icon("M5 6h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM7 10h.01M11 10h.01M15 10h.01M8 14h8") }
    val Photo by lazy { icon("M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM3 16l5-5 4 4 3-3 6 6M9 9h.01") }
    val Code by lazy { icon("M5 4h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM15 4h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM5 14h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1zM14 14h2v2M20 14v6h-4M14 20h.01") }
    val People by lazy { icon("M11 8a3 3 0 1 1-6 0a3 3 0 0 1 6 0zM19.5 9a2.5 2.5 0 1 1-5 0a2.5 2.5 0 0 1 5 0zM2.5 19c.6-3 2.8-5 5.5-5s4.9 2 5.5 5M14.5 14.3c.8-.4 1.6-.6 2.5-.6 2.3 0 4 1.600 4.500 4.300") }
    val Gear by lazy { icon("M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0a2 2 0 0 0-4 0zM7 17a2 2 0 1 0 4 0a2 2 0 0 0-4 0z") }
    val Close by lazy { icon("M6 6l12 12M18 6L6 18") }
    val Back by lazy { icon("M15 5l-7 7 7 7") }
    val Ok by lazy { icon("M5 12.5l4.5 4.5L19 7.5") }
    val Torch by lazy { icon("M13 3L5 14h6l-1 7 8-11h-6z") }
    val Wallet by lazy { icon("M4 7h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V7zM4 7V6a2 2 0 0 1 2-2h10M16 13h.01") }
    val Bell by lazy { icon("M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15zM10 20a2 2 0 0 0 4 0") }
    val Chevron by lazy { icon("M9 5l7 7-7 7") }
    val Open by lazy { icon("M14 5h5v5M19 5l-8 8M11 7H6a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h10a1 1 0 0 0 1-1v-5") }
    val Warning by lazy { icon("M12 4l9 16H3zM12 10v4M12 17h.01") }
}

@Composable
fun Ic(i: ImageVector, tint: Color = Paper, size: Dp = 22.dp, modifier: Modifier = Modifier) = Icon(i, null, modifier.size(size), tint = tint)

// ---------- text ----------

/** A number or a headline, in the display font. */
@Composable
fun Num(text: String, size: TextUnit = 18.sp, color: Color = Paper, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Bold, maxLines: Int = 1) =
    Text(text, modifier, color = color, fontSize = size, fontFamily = Grotesk, fontWeight = weight, letterSpacing = (-0.3).sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis, lineHeight = size * 1.1f)

/** A small upper-case section label. */
@Composable
fun Label(text: String, color: Color = Dim, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
fun Small(text: String, color: Color = Dim, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    Text(text, modifier, color = color, fontSize = 12.5.sp, lineHeight = 17.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = align)

@Composable
fun Bold(text: String, color: Color = Paper, modifier: Modifier = Modifier, size: TextUnit = 14.sp, maxLines: Int = 2) =
    Text(text, modifier, color = color, fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

// ---------- surfaces ----------

/** A flat bordered card. */
@Composable
fun Panel(modifier: Modifier = Modifier, pad: Dp = 14.dp, onClick: (() -> Unit)? = null, border: Color = Line, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CardBg).border(1.dp, border, RoundedCornerShape(18.dp))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(pad), content = content)

/** The price tag: a cream card with a punched hole. Every amount of money in the app sits on one. */
@Composable
fun PriceTag(modifier: Modifier = Modifier, hole: Boolean = true, content: @Composable ColumnScope.() -> Unit) =
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Tag)) {
        Column(Modifier.fillMaxWidth().padding(18.dp, 16.dp), content = content)
        if (hole) Box(Modifier.align(Alignment.TopEnd).padding(16.dp).size(14.dp).clip(CircleShape).background(Ink))
    }

/** A tinted status badge. */
@Composable
fun Badge(text: String, color: Color = Dim, dot: Boolean = false, modifier: Modifier = Modifier) =
    Row(modifier.clip(RoundedCornerShape(9.dp)).background(color.copy(alpha = .14f)).border(1.dp, color.copy(alpha = .5f), RoundedCornerShape(9.dp)).padding(9.dp, 5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (dot) { Box(Modifier.size(7.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = color, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }

/** A pill: small, tappable. */
@Composable
fun Chip(text: String, modifier: Modifier = Modifier, bg: Color = CardBg, fg: Color = Paper, line: Color? = Line, icon: ImageVector? = null, onClick: () -> Unit) =
    Row(modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(bg).then(if (line != null) Modifier.border(1.dp, line, RoundedCornerShape(50)) else Modifier)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Ic(icon, fg, 17.dp); Spacer(Modifier.width(7.dp)) }
        Text(text.replace(' ', ' '), color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }

/** The main button: full width, mint (red for real money). */
@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, bg: Color = Mint, fg: Color = Ink, onClick: () -> Unit) =
    Row(modifier.fillMaxWidth().height(54.dp).alpha(if (enabled) 1f else .35f).clip(RoundedCornerShape(16.dp)).background(bg)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Ic(icon, fg, 21.dp); Spacer(Modifier.width(10.dp)) }
        Text(text, color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

/** A second-rank button: outlined. */
@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, fg: Color = Paper, onClick: () -> Unit) =
    Row(modifier.height(46.dp).clip(RoundedCornerShape(13.dp)).border(1.dp, Line, RoundedCornerShape(13.dp)).alpha(if (enabled) 1f else .45f)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Ic(icon, fg, 17.dp); Spacer(Modifier.width(7.dp)) }
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

/** The square holder of a row's icon or coin letters. */
@Composable
fun Mark(text: String? = null, icon: ImageVector? = null, color: Color = Mint, bg: Color = Raised, size: Dp = 38.dp) =
    Box(Modifier.size(size).clip(RoundedCornerShape(11.dp)).background(bg), contentAlignment = Alignment.Center) {
        if (icon != null) Ic(icon, color, 18.dp) else Text((text ?: "").take(4), color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }

/** A coin's logo from CoinGecko, once the phone has it; null until then, and for a coin that has none. */
@Composable
fun rememberLogo(id: String): androidx.compose.ui.graphics.ImageBitmap? {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    return androidx.compose.runtime.produceState(Logos.cached(id), id) { if (value == null) value = Logos.load(context, id) }.value
}

/** A coin's mark: its CoinGecko logo, or its letters while there is none. */
@Composable
fun CoinMark(id: String, symbol: String, size: Dp = 38.dp) {
    val logo = rememberLogo(id)
    if (logo != null) androidx.compose.foundation.Image(logo, symbol, Modifier.size(size).clip(CircleShape).background(Raised)) else Mark(symbol.uppercase().take(4), size = size)
}

/** One row of a list inside a [Panel]: mark, two lines, something on the right. */
@Composable
fun ListRow(title: String, sub: String? = null, mark: @Composable (() -> Unit)? = null, first: Boolean = false, onClick: (() -> Unit)? = null, right: @Composable (RowScope.() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().drawBehind { if (!first) drawLine(Line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        if (mark != null) { mark(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) { Bold(title); if (sub != null) Small(sub) }
        if (right != null) { Spacer(Modifier.width(8.dp)); right() }
    }

/** The bar on top of a screen that was opened from another: back or close, a title, something on the right. */
@Composable
fun TopBar(title: String, back: () -> Unit, close: Boolean = false, right: @Composable (RowScope.() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = if (close) "Close" else "Back", onClick = back), contentAlignment = Alignment.Center) { Ic(if (close) Icons.Close else Icons.Back) }
        Num(title, 18.sp, modifier = Modifier.weight(1f))
        if (right != null) { right(); Spacer(Modifier.width(10.dp)) }
    }

/** Two or three choices side by side, one picked. */
@Composable
fun Segments(options: List<String>, picked: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) =
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Raised).padding(3.dp)) {
        options.forEachIndexed { i, o ->
            Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).then(if (i == picked) Modifier.background(CardBg).border(1.dp, Line, RoundedCornerShape(10.dp)) else Modifier)
                .clickable(role = Role.Tab) { onPick(i) }, contentAlignment = Alignment.Center) {
                Text(o, color = if (i == picked) Paper else Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

/** A thin bar filled to [part] (0 to 1). */
@Composable
fun Meter(part: Float, modifier: Modifier = Modifier, fill: Color = Mint, track: Color = Raised) =
    Box(modifier.height(6.dp).clip(RoundedCornerShape(9.dp)).background(track)) { Box(Modifier.fillMaxHeight().fillMaxWidth(part.coerceIn(0f, 1f)).clip(RoundedCornerShape(9.dp)).background(fill)) }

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
        drawPath(path, color, style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** SOL's price over a month, oldest on the left, with a ringed dot on each moment in [dots] (unix seconds) that falls inside it
 *  and a plain dot on the last price. Nothing is drawn for fewer than two points. */
@Composable
fun MonthChart(month: List<Pair<Long, Double>>, dots: List<Long> = emptyList(), line: Color = Mint, height: Dp = 76.dp) {
    if (month.size < 2) return
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val lo = month.minOf { it.second }; val hi = month.maxOf { it.second }; val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val t0 = month.first().first; val t1 = month.last().first; val pad = 7.dp.toPx()
        fun x(t: Long) = pad + (size.width - 2 * pad) * ((t - t0).toFloat() / (t1 - t0).coerceAtLeast(1))
        fun y(v: Double) = pad + ((size.height - 2 * pad) * (1 - (v - lo) / span)).toFloat()
        val path = Path(); val under = Path()
        month.forEachIndexed { i, p -> val o = Offset(x(p.first), y(p.second)); if (i == 0) { path.moveTo(o.x, o.y); under.moveTo(o.x, size.height); under.lineTo(o.x, o.y) } else { path.lineTo(o.x, o.y); under.lineTo(o.x, o.y) } }
        under.lineTo(x(t1), size.height); under.close()
        drawPath(under, line.copy(alpha = .08f))
        drawPath(path, line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(line, 3.5.dp.toPx(), Offset(x(t1), y(month.last().second)))
        for (d in dots) Trends.at(month, d)?.let { v -> val o = Offset(x(d), y(v)); drawCircle(Ink, 6.5.dp.toPx(), o); drawCircle(Paper, 4.5.dp.toPx(), o); drawCircle(Ink, 2.dp.toPx(), o) }
    }
}

/** "+3.6%" in green, "−2.1%" in orange. */
@Composable
fun Change(pct: Double, suffix: String = "", onTag: Boolean = false, size: TextUnit = 12.5.sp) =
    Text((if (pct >= 0) "+" else "−") + "%.1f".format(abs(pct)) + "%" + suffix, color = if (pct >= 0) (if (onTag) TagUp else Up) else (if (onTag) TagDown else Down), fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 1)

val TagText = TextStyle(color = OnTag)
