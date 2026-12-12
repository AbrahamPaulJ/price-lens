package com.price_lens.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.price_lens.R

// The app's own colours ("Night tag"): an ink ground, cream price tags, mint for "act here" and "found", red only for real money.
val Ink = Color(0xFF0C0D10); val CardBg = Color(0xFF15171C); val Raised = Color(0xFF1C1F26); val Line = Color(0xFF272B33)
val Paper = Color(0xFFF3EEE3); val Dim = Color(0xFF9BA1AA); val Mint = Color(0xFF7CF5C4)
val Tag = Color(0xFFF6F1E7); val OnTag = Color(0xFF0E0F12); val TagDim = Color(0xFF5E5A52)
val Up = Color(0xFF58D69B); val Down = Color(0xFFFF8A65); val Real = Color(0xFFE0603A); val Warn = Color(0xFFF4C16C)
val TagUp = Color(0xFF0F6B3F); val TagDown = Color(0xFFB4441C)

private fun inter(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
private fun grotesk(w: Int) = Font(R.font.space_grotesk, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
/** Body text. */
val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))
/** Numbers and headlines. */
val Grotesk = FontFamily(grotesk(500), grotesk(700))

private val scheme = darkColorScheme(
    primary = Mint, onPrimary = Ink, primaryContainer = Raised, onPrimaryContainer = Paper,
    secondary = Mint, onSecondary = Ink, secondaryContainer = Raised, onSecondaryContainer = Paper,
    tertiary = Mint, onTertiary = Ink, background = Ink, onBackground = Paper,
    surface = CardBg, onSurface = Paper, surfaceVariant = Raised, onSurfaceVariant = Dim,
    surfaceContainer = CardBg, surfaceContainerHigh = CardBg, surfaceContainerHighest = Raised, surfaceContainerLow = CardBg, surfaceContainerLowest = Ink,
    outline = Line, outlineVariant = Line, error = Real, onError = Paper, scrim = Color.Black,
)

private val base = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp)
private val type = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.copy(fontFamily = Grotesk), displayMedium = t.displayMedium.copy(fontFamily = Grotesk), displaySmall = t.displaySmall.copy(fontFamily = Grotesk),
        headlineLarge = t.headlineLarge.copy(fontFamily = Grotesk), headlineMedium = t.headlineMedium.copy(fontFamily = Grotesk), headlineSmall = t.headlineSmall.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold), titleMedium = t.titleMedium.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold), titleSmall = t.titleSmall.copy(fontFamily = Inter),
        bodyLarge = base.copy(fontSize = 16.sp, lineHeight = 23.sp), bodyMedium = base, bodySmall = base.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
        labelLarge = base.copy(fontWeight = FontWeight.SemiBold), labelMedium = base.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold), labelSmall = base.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
    )
}

/** One look on every phone: no wallpaper colours (Material You), no light mode. */
@Composable
fun PriceLensTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, typography = type, content = content)
