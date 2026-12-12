package com.price_lens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.price_lens.ui.theme.*

private val Glass = Color(0xD90C0D10); private val GlassLine = Color(0x24FFFFFF)

@Composable
private fun RoundGlass(icon: ImageVector, label: String, on: Boolean = false, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).background(if (on) Mint else Glass).border(1.dp, GlassLine, CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) { Ic(icon, if (on) Ink else Paper) }

/** The camera, one screen of the app. It looks for prices and Solana Pay codes at the same time: each price it reads is
 *  outlined where it is and listed below; a code gets its own outline and a card. Nothing opens until the user taps. */
@Composable
fun ScanScreen(s: UiState, vm: MainViewModel, onClose: () -> Unit, onType: () -> Unit, onPhoto: () -> Unit, onMoney: () -> Unit) {
    val context = LocalContext.current; val haptic = LocalHapticFeedback.current
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; asked = true }
    var torch by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    // A short buzz when the camera first finds something.
    val something = s.spots.isNotEmpty() || s.found != null
    LaunchedEffect(something) { if (something) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    val paying = s.picked?.takeIf { s.seeking }

    Box(Modifier.fillMaxSize().background(Ink)) {
        if (allowed) {
            Lens(torch, vm::sawFrame, Modifier.fillMaxSize())
            // Shade top and bottom so the controls read on any picture; the corner marks of the aiming area; the outlines.
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.verticalGradient(0f to Color(0xAA000000), .18f to Color.Transparent, .62f to Color.Transparent, 1f to Color(0xDD000000)))
                val l = size.width * Scans.LEFT; val t = size.height * Scans.TOP; val r = size.width - l; val b = size.height - t; val arm = 26.dp.toPx(); val rad = 14.dp.toPx()
                val corner = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                for ((x, y, sx, sy) in listOf(listOf(l, t, 1f, 1f), listOf(r, t, -1f, 1f), listOf(l, b, 1f, -1f), listOf(r, b, -1f, -1f)))
                    drawPath(Path().apply { moveTo(x, y + sy * arm); lineTo(x, y + sy * rad); quadraticTo(x, y, x + sx * rad, y); lineTo(x + sx * arm, y) }, if (something) Mint else Paper.copy(alpha = .8f), style = corner)
                fun outline(box: Box, pad: Float, width: Float) {
                    val p = Scans.place(box, s.aspect, size.width, size.height)
                    drawRoundRect(Mint.copy(alpha = .16f), Offset(p[0] - pad, p[1] - pad), Size(p[2] - p[0] + 2 * pad, p[3] - p[1] + 2 * pad), CornerRadius(8.dp.toPx()))
                    drawRoundRect(Mint, Offset(p[0] - pad, p[1] - pad), Size(p[2] - p[0] + 2 * pad, p[3] - p[1] + 2 * pad), CornerRadius(8.dp.toPx()), style = Stroke(width))
                }
                s.spots.forEach { sp -> sp.box?.let { outline(it, 4.dp.toPx(), 2.dp.toPx()) } }
                s.found?.takeIf { it.ask != null }?.box?.let { outline(it, 8.dp.toPx(), 3.dp.toPx()) }
            }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp, 8.dp, 16.dp, 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundGlass(Icons.Close, if (paying != null) "Back to the price" else "Close the camera", onClick = onClose)
                Spacer(Modifier.weight(1f))
                Chip("${s.home.uppercase()} ▾", Modifier.height(48.dp), bg = Glass, line = GlassLine, onClick = onMoney)
                if (allowed) RoundGlass(Icons.Torch, if (torch) "Turn the light off" else "Turn the light on", torch) { torch = !torch }
            }
            Spacer(Modifier.weight(1f))
            if (!allowed) Column(Modifier.fillMaxWidth().padding(bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) { Ic(Icons.Scan, Mint, 32.dp) }
                Spacer(Modifier.height(16.dp)); Num("Let Price Lens use the camera", 20.sp, maxLines = 2)
                Small("It reads prices and payment codes on the phone itself. No picture is saved or uploaded.", modifier = Modifier.padding(top = 6.dp, bottom = 16.dp), align = TextAlign.Center)
                MainButton(if (asked) "Allow the camera in Android's settings" else "Allow the camera") {
                    if (asked) context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))) else ask.launch(Manifest.permission.CAMERA)
                }
            }
            s.message?.let { Notice(it, Modifier.padding(bottom = 10.dp)) { vm.clearMessage() } }
            // What the camera found: the code's card, then the prices.
            s.found?.let { c -> if (c.ask != null || !s.seeking || true) { Box(Modifier.clip(RoundedCornerShape(20.dp)).border(1.dp, if (c.ask != null) Mint else GlassLine, RoundedCornerShape(20.dp))) { CodeCard(c, s, glass = true) { vm.review(it) } }; Spacer(Modifier.height(10.dp)) } }
            if (s.spots.isNotEmpty() && paying == null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Glass).border(1.dp, GlassLine, RoundedCornerShape(20.dp)).padding(14.dp, 12.dp)) {
                Label("${s.spots.size} ${if (s.spots.size == 1) "price" else "prices"} found · tap one", Color(0xFFBBBBBB)); Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { s.spots.forEach { sp -> PriceChip(sp.seen, s) { vm.pick(sp.seen) } } }
            }
            if (allowed && s.found == null && (s.spots.isEmpty() || paying != null)) Row(Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(50)).background(Glass).border(1.dp, GlassLine, RoundedCornerShape(50)).padding(14.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Mint)); Spacer(Modifier.width(9.dp))
                Text(if (paying != null) "Now point at the shop's code, to pay ${money(paying.amount, paying.currency)}" else "Looking for a price or a Solana Pay code", color = Paper, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
            if (paying == null) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                Chip("Type a price", Modifier.height(48.dp), bg = Glass, line = GlassLine, icon = Icons.Keys, onClick = onType)
                Chip("From a photo", Modifier.height(48.dp), bg = Glass, line = GlassLine, icon = Icons.Photo, onClick = onPhoto)
            }
        }
    }
    // The camera is asked for here, where it is needed, not when the app starts.
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
}
