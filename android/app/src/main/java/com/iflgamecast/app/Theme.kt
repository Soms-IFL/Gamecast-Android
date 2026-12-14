package com.iflgamecast.app

import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils

/*
 * Look and feel ("Gamecast 5"): the broadcast look of the Season 5 site. Deep navy pages and panels (a cool light grey in light mode),
 * one blue accent, red for live, gold for champions, bold italic condensed headings, rounded panels and pill controls.
 * "My team" swaps the blue accent for the team's colour.
 */

/** The default accent: Gamecast blue. */
const val DEFAULT_SEED = 0xFF3D7BFF.toInt()

/** Header and hero navy: the same in light and dark mode. */
val TopBarColor = Color(0xFF071022)
val HeroNavy = Color(0xFF0C1A36)

/** "LIVE" is always red, whatever the accent. */
val LiveRed = Color(0xFFFF3347)

/** Champions and trophies. */
val Gold = Color(0xFFF5C451)

/** Corner radius shared by panels. */
val CardShape = RoundedCornerShape(14.dp)
val PillShape = RoundedCornerShape(50)

private fun mix(a: Color, b: Color, t: Float) = Color(ColorUtils.blendARGB(a.toArgb(), b.toArgb(), t))

/** Nudges [c] toward white (dark page) or black (light page) until it reads clearly against [bg]. */
private fun accentOn(c: Color, bg: Color, dark: Boolean): Color {
    var x = c
    val target = if (dark) Color.White else Color.Black
    var i = 0
    while (ColorUtils.calculateContrast(x.toArgb(), bg.toArgb()) < 4.0 && i < 14) { x = mix(x, target, 0.1f); i++ }
    return x
}

/** Builds the colour scheme: fixed navy / slate neutrals plus one accent. */
fun schemeFromSeed(seed: Int, dark: Boolean): ColorScheme {
    val base = Color(seed)
    return if (!dark) {
        val accent = accentOn(base, Color.White, false)
        lightColorScheme(
            primary = accent, onPrimary = readableOn(accent),
            primaryContainer = mix(accent, Color.White, 0.86f), onPrimaryContainer = mix(accent, Color.Black, 0.55f),
            inversePrimary = mix(base, Color.White, 0.4f),
            secondary = Color(0xFF3C4A66), onSecondary = Color.White,
            secondaryContainer = Color(0xFFE3E9F4), onSecondaryContainer = Color(0xFF0B1426),
            tertiary = Color(0xFF8A5A00), onTertiary = Color.White,
            tertiaryContainer = Color(0xFFFFEBB3), onTertiaryContainer = Color(0xFF3B2A00),
            background = Color(0xFFEDF1F7), onBackground = Color(0xFF0B1426),
            surface = Color(0xFFEDF1F7), onSurface = Color(0xFF0B1426),
            surfaceVariant = Color(0xFFE3E8F1), onSurfaceVariant = Color(0xFF56627A), surfaceTint = accent,
            inverseSurface = Color(0xFF101A30), inverseOnSurface = Color(0xFFEAF0FB),
            error = Color(0xFFC62828), onError = Color.White, errorContainer = Color(0xFFFDE2E2), onErrorContainer = Color(0xFF5A0000),
            outline = Color(0xFF8E9AB3), outlineVariant = Color(0xFFD9E0EB), scrim = Color.Black,
            surfaceBright = Color.White, surfaceDim = Color(0xFFDCE3EE),
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFF6F8FC),
            surfaceContainerHigh = Color(0xFFEEF2F8), surfaceContainerHighest = Color(0xFFE2E8F2),
        )
    } else {
        val card = Color(0xFF0F1930)
        val accent = accentOn(base, card, true)
        darkColorScheme(
            primary = accent, onPrimary = readableOn(accent),
            primaryContainer = mix(base, Color(0xFF0A1226), 0.7f), onPrimaryContainer = mix(accent, Color.White, 0.78f),
            inversePrimary = mix(base, Color.Black, 0.2f),
            secondary = Color(0xFFC3CEE4), onSecondary = Color(0xFF0B1426),
            secondaryContainer = Color(0xFF1C2944), onSecondaryContainer = Color(0xFFE6ECF8),
            tertiary = Gold, onTertiary = Color(0xFF3B2A00),
            tertiaryContainer = Color(0xFF3D3214), onTertiaryContainer = Color(0xFFFFE7A3),
            background = Color(0xFF060C19), onBackground = Color(0xFFEAF0FB),
            surface = Color(0xFF060C19), onSurface = Color(0xFFEAF0FB),
            surfaceVariant = Color(0xFF1A2640), onSurfaceVariant = Color(0xFF93A1BD), surfaceTint = accent,
            inverseSurface = Color(0xFFEAF0FB), inverseOnSurface = Color(0xFF101A30),
            error = Color(0xFFFF6B6B), onError = Color(0xFF3B0000), errorContainer = Color(0xFF4A1820), onErrorContainer = Color(0xFFFFD9D9),
            outline = Color(0xFF41506F), outlineVariant = Color(0xFF1E2A45), scrim = Color.Black,
            surfaceBright = Color(0xFF22304F), surfaceDim = Color(0xFF060C19),
            surfaceContainerLowest = Color(0xFF040915), surfaceContainerLow = card, surfaceContainer = Color(0xFF131F38),
            surfaceContainerHigh = Color(0xFF182542), surfaceContainerHighest = Color(0xFF1F2D4D),
        )
    }
}

/* ---------------------------------------------------------------- type and shape */

/** Bold condensed face for scores, headings and labels (built into Android, no font files to ship). */
private val Condensed = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))
private val CondensedItalic = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC))

private fun TextStyle.cond(spacing: Float = 0f) = copy(fontFamily = Condensed, fontWeight = FontWeight.Bold, letterSpacing = spacing.sp)
private fun TextStyle.italic(spacing: Float = 0f) = copy(fontFamily = CondensedItalic, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, letterSpacing = spacing.sp)

/** The broadcast heading face (bold italic condensed), for places that set a style by hand. */
val HeadingFamily: FontFamily get() = CondensedItalic
val CondensedFamily: FontFamily get() = Condensed

private fun appTypography(): Typography {
    val d = Typography()
    return d.copy(
        displayLarge = d.displayLarge.italic(), displayMedium = d.displayMedium.italic(), displaySmall = d.displaySmall.italic(),
        headlineLarge = d.headlineLarge.italic(), headlineMedium = d.headlineMedium.italic(), headlineSmall = d.headlineSmall.italic(),
        titleLarge = d.titleLarge.italic(0.2f), titleMedium = d.titleMedium.cond(0.2f), titleSmall = d.titleSmall.cond(0.2f),
        labelLarge = d.labelLarge.cond(0.6f), labelMedium = d.labelMedium.cond(0.6f), labelSmall = d.labelSmall.cond(0.6f),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(14.dp), extraLarge = RoundedCornerShape(22.dp),
)

@Composable
fun isDark(mode: String): Boolean = when (mode) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }

@Composable
fun IflTheme(seed: Int, mode: String, content: @Composable () -> Unit) {
    val dark = isDark(mode)
    val scheme = remember(seed, dark) { schemeFromSeed(seed, dark) }
    val type = remember { appTypography() }
    MaterialTheme(colorScheme = scheme, typography = type, shapes = AppShapes, content = content)
}

// Semantic colours that don't exist in the M3 scheme
@Composable fun successColor(): Color = if (isDark(LocalSettings.current.theme)) Color(0xFF5BE38C) else Color(0xFF13843E)
