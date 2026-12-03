package com.gitdailer.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.gitdailer.core.model.AccentColor

/** Semantic colour tokens. Dark is tuned separately rather than inverted (OLED black base). */
@Immutable
data class DialerColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfacePressed: Color,
    val glassTint: Color,
    val glassHighlight: Color,
    val glassStroke: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val separator: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val call: Color,
    val onCall: Color,
    val endCall: Color,
    val missed: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val verified: Color,
    val keypadKey: Color,
    val keypadKeyPressed: Color,
    val scrim: Color,
)

data class AccentPalette(val light: Color, val dark: Color)

val AccentPalettes: Map<AccentColor, AccentPalette> = mapOf(
    // Tuned so text-on-accent and accent-on-surface pass WCAG AA in both themes.
    AccentColor.SIGNAL_GREEN to AccentPalette(Color(0xFF16A34A), Color(0xFF34D399)),
    AccentColor.AZURE to AccentPalette(Color(0xFF0A6CFF), Color(0xFF4C9BFF)),
    AccentColor.INDIGO to AccentPalette(Color(0xFF4F46E5), Color(0xFF8B87FF)),
    AccentColor.CORAL to AccentPalette(Color(0xFFE5484D), Color(0xFFFF7A6E)),
    AccentColor.AMBER to AccentPalette(Color(0xFFB45309), Color(0xFFFBBF24)),
    AccentColor.GRAPHITE to AccentPalette(Color(0xFF3F3F46), Color(0xFFD4D4D8)),
    AccentColor.ROSE to AccentPalette(Color(0xFFDB2777), Color(0xFFF472B6)),
    AccentColor.TEAL to AccentPalette(Color(0xFF0F766E), Color(0xFF2DD4BF)),
)

private fun onColorFor(c: Color): Color {
    val l = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
    return if (l > 0.45f) Color(0xFF0B0B0F) else Color.White
}

fun lightColors(accent: Color, highContrast: Boolean = false): DialerColors = DialerColors(
    isDark = false,
    background = Color(0xFFF6F6F8),
    surface = Color.White,
    surfaceElevated = Color.White,
    surfacePressed = Color(0xFFECECF0),
    glassTint = if (highContrast) Color.White else Color.White.copy(alpha = 0.66f),
    glassHighlight = Color.White.copy(alpha = 0.55f),
    glassStroke = Color(0xFF0B0B0F).copy(alpha = 0.06f),
    textPrimary = Color(0xFF0B0B0F),
    textSecondary = if (highContrast) Color(0xFF2A2A30) else Color(0xFF6B6B76),
    textTertiary = if (highContrast) Color(0xFF3A3A42) else Color(0xFF9C9CA6),
    separator = Color(0xFF0B0B0F).copy(alpha = if (highContrast) 0.25f else 0.08f),
    accent = accent,
    onAccent = onColorFor(accent),
    accentSoft = accent.copy(alpha = 0.12f),
    call = Color(0xFF16A34A),
    onCall = Color.White,
    endCall = Color(0xFFE5342B),
    missed = Color(0xFFD92D20),
    warning = Color(0xFFB45309),
    warningSoft = Color(0xFFFEF3C7),
    danger = Color(0xFFD92D20),
    dangerSoft = Color(0xFFFEE4E2),
    verified = Color(0xFF0A6CFF),
    keypadKey = if (highContrast) Color(0xFFE4E4EA) else Color(0xFF0B0B0F).copy(alpha = 0.055f),
    keypadKeyPressed = Color(0xFF0B0B0F).copy(alpha = 0.14f),
    scrim = Color.Black.copy(alpha = 0.32f),
)

fun darkColors(accent: Color, highContrast: Boolean = false): DialerColors = DialerColors(
    isDark = true,
    background = Color.Black,
    surface = Color(0xFF111114),
    surfaceElevated = Color(0xFF1A1A1F),
    surfacePressed = Color(0xFF26262D),
    glassTint = if (highContrast) Color(0xFF1A1A1F) else Color(0xFF1C1C22).copy(alpha = 0.60f),
    glassHighlight = Color.White.copy(alpha = 0.08f),
    glassStroke = Color.White.copy(alpha = 0.08f),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = if (highContrast) Color(0xFFD4D4DC) else Color(0xFF9A9AA6),
    textTertiary = if (highContrast) Color(0xFFB8B8C2) else Color(0xFF6E6E7A),
    separator = Color.White.copy(alpha = if (highContrast) 0.3f else 0.09f),
    accent = accent,
    onAccent = onColorFor(accent),
    accentSoft = accent.copy(alpha = 0.18f),
    call = Color(0xFF22C55E),
    onCall = Color.White,
    endCall = Color(0xFFFF453A),
    missed = Color(0xFFFF6B5E),
    warning = Color(0xFFFBBF24),
    warningSoft = Color(0xFF3A2A06),
    danger = Color(0xFFFF6B5E),
    dangerSoft = Color(0xFF3A1210),
    verified = Color(0xFF4C9BFF),
    keypadKey = if (highContrast) Color(0xFF2A2A31) else Color.White.copy(alpha = 0.09f),
    keypadKeyPressed = Color.White.copy(alpha = 0.22f),
    scrim = Color.Black.copy(alpha = 0.55f),
)

/** Deterministic avatar gradients (12 curated pairs) keyed by a stable contact key. */
object AvatarPalette {
    private val pairs = listOf(
        Color(0xFF8EC5FC) to Color(0xFF6A8DFF),
        Color(0xFFFFB199) to Color(0xFFFF6F91),
        Color(0xFFA1F0C9) to Color(0xFF3CC6A0),
        Color(0xFFFFD580) to Color(0xFFF59E42),
        Color(0xFFD5B4FF) to Color(0xFF9B6BFF),
        Color(0xFF9EE7F6) to Color(0xFF3AA6D9),
        Color(0xFFFFC2D4) to Color(0xFFE76F9A),
        Color(0xFFC9E68A) to Color(0xFF7FB341),
        Color(0xFFFFB8A8) to Color(0xFFE5674F),
        Color(0xFFB6C3FF) to Color(0xFF5B6CF0),
        Color(0xFFBFE9DD) to Color(0xFF4BA88E),
        Color(0xFFE2C9A6) to Color(0xFFB48450),
    )

    fun forKey(key: String): Pair<Color, Color> {
        var h = 0
        for (c in key) h = 31 * h + c.code
        return pairs[Math.floorMod(h, pairs.size)]
    }
}
