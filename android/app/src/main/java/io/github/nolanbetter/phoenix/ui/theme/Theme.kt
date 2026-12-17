package io.github.nolanbetter.phoenix.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.nolanbetter.phoenix.R

/**
 * Phoenix's colors, the same as the Windows app: warm near-black reds with
 * an ember accent. [ember] is for icons, links and small accents; [flame]
 * fills buttons (white text on it passes contrast).
 */
@Immutable
data class PhoenixColors(
    val bg: Color,
    val panel: Color,
    val raise: Color,
    val raise2: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val ember: Color,
    val flame: Color,
    val onFlame: Color,
    val orange: Color,
    val gold: Color,
    val danger: Color,
    val glow: Color,
    val dark: Boolean,
)

val DarkPhoenix = PhoenixColors(
    bg = Color(0xFF1D1012),
    panel = Color(0xFF26141A),
    raise = Color(0xFF321A21),
    raise2 = Color(0xFF3E2129),
    line = Color(0xFF4B2A32),
    text = Color(0xFFF7E9E6),
    muted = Color(0xFFC0A2A0),
    faint = Color(0xFF9A7A7C),
    ember = Color(0xFFFF6A4D),
    flame = Color(0xFFD6372A),
    onFlame = Color.White,
    orange = Color(0xFFF27A26),
    gold = Color(0xFFF5A524),
    danger = Color(0xFFFF5C7A),
    glow = Color(0x3DFF5234),
    dark = true,
)

val LightPhoenix = PhoenixColors(
    bg = Color(0xFFFCF5F4),
    panel = Color(0xFFF7E9E8),
    raise = Color(0xFFFFFFFF),
    raise2 = Color(0xFFF5E1DF),
    line = Color(0xFFECD2D0),
    text = Color(0xFF2C1417),
    muted = Color(0xFF74545A),
    faint = Color(0xFF886569),
    ember = Color(0xFFC62F20),
    flame = Color(0xFFC62F20),
    onFlame = Color.White,
    orange = Color(0xFFE0691A),
    gold = Color(0xFFD98E0B),
    danger = Color(0xFFB3204A),
    glow = Color(0x24DC3C24),
    dark = false,
)

val LocalPhoenix = staticCompositionLocalOf { DarkPhoenix }

/** Shorthand: `Phoenix.colors.ember`. */
object Phoenix {
    val colors: PhoenixColors
        @Composable get() = LocalPhoenix.current
}

private fun scheme(c: PhoenixColors): ColorScheme {
    val base = if (c.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c.flame,
        onPrimary = c.onFlame,
        primaryContainer = c.raise2,
        onPrimaryContainer = c.text,
        secondary = c.orange,
        onSecondary = Color.White,
        tertiary = c.gold,
        background = c.bg,
        onBackground = c.text,
        surface = c.bg,
        onSurface = c.text,
        surfaceVariant = c.raise,
        onSurfaceVariant = c.muted,
        surfaceContainerLowest = c.bg,
        surfaceContainerLow = c.panel,
        surfaceContainer = c.panel,
        surfaceContainerHigh = c.raise,
        surfaceContainerHighest = c.raise2,
        surfaceBright = c.raise2,
        surfaceDim = c.bg,
        inverseSurface = c.text,
        inverseOnSurface = c.bg,
        outline = c.line,
        outlineVariant = c.line,
        error = c.danger,
        onError = Color.White,
        scrim = Color.Black,
    )
}

// Bricolage Grotesque, the display face of the Windows app. It's a variable
// font; headings use a slightly narrow width and the matching optical size.
@OptIn(ExperimentalTextApi::class)
private fun bricolage(weight: Int, opsz: Float, width: Float = 92f) = Font(
    R.font.bricolage,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.width(width),
        FontVariation.Setting("opsz", opsz),
    ),
)

val Display = FontFamily(bricolage(700, 72f, 88f))
val Headline = FontFamily(bricolage(650, 36f))
val Title = FontFamily(bricolage(600, 20f, 96f))

private val PhoenixType = Typography().let { t ->
    t.copy(
        displayLarge = TextStyle(fontFamily = Display, fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-0.02).em),
        displayMedium = TextStyle(fontFamily = Display, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.02).em),
        headlineLarge = TextStyle(fontFamily = Headline, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.01).em),
        headlineMedium = TextStyle(fontFamily = Headline, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.01).em),
        headlineSmall = TextStyle(fontFamily = Headline, fontSize = 22.sp, lineHeight = 28.sp),
        titleLarge = TextStyle(fontFamily = Title, fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = TextStyle(fontFamily = Title, fontSize = 17.sp, lineHeight = 22.sp),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    )
}

/** theme: "dark", "light" or "system". */
@Composable
fun PhoenixTheme(theme: String = "dark", content: @Composable () -> Unit) {
    val dark = when (theme) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    val colors = if (dark) DarkPhoenix else LightPhoenix
    CompositionLocalProvider(LocalPhoenix provides colors) {
        MaterialTheme(colorScheme = scheme(colors), typography = PhoenixType, content = content)
    }
}
