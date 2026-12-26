package com.gitdailer.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.gitdailer.core.designsystem.theme.InterFamily

/**
 * Text style for a calling-card name. [font] is a PosterFont name (CLASSIC, HEAVY, SERIF, CONDENSED,
 * MONO, SCRIPT); unknown values fall back to CLASSIC.
 */
fun posterStyle(font: String, size: TextUnit, color: Color): TextStyle {
    val base = TextStyle(color = color, fontSize = size, lineHeight = size * 1.02f, textAlign = TextAlign.Center,
        shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 12f))
    return when (font) {
        "HEAVY" -> base.copy(fontFamily = InterFamily, fontWeight = FontWeight.Black, letterSpacing = (-0.04).em)
        "SERIF" -> base.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, letterSpacing = (-0.01).em)
        "CONDENSED" -> base.copy(fontFamily = FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)),
            letterSpacing = 0.01.em, fontSize = size * 1.08f)
        "MONO" -> base.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, letterSpacing = (-0.03).em, fontSize = size * 0.86f)
        "SCRIPT" -> base.copy(fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold, fontSize = size * 1.1f)
        else -> base.copy(fontFamily = InterFamily, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.03).em)
    }
}

/** The name as a calling card shows it: first name over last name, large, in the chosen style. */
@Composable
fun PosterName(name: String, font: String, color: Color, modifier: Modifier = Modifier, size: TextUnit = 52.sp) {
    val parts = name.trim().split(Regex("\\s+"), limit = 2)
    val style = posterStyle(font, if (name.length > 22) size * 0.8f else size, color)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        parts.forEach { Text(it, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) }
    }
}

/**
 * The colour recipe for a calling-card picture filter ([filter] is a PosterFilter name), as the 20 numbers of
 * a colour matrix; null for no filter. Used by the editor preview and the calling screen so both match.
 */
fun posterFilterMatrix(filter: String?): FloatArray? {
    fun sat(s: Float, r: Float = 1f, g: Float = 1f, b: Float = 1f, lift: Float = 0f, gain: Float = 1f): FloatArray {
        val lr = 0.213f * (1 - s); val lg = 0.715f * (1 - s); val lb = 0.072f * (1 - s)
        return floatArrayOf(
            (lr + s) * r * gain, lg * r * gain, lb * r * gain, 0f, lift,
            lr * g * gain, (lg + s) * g * gain, lb * g * gain, 0f, lift,
            lr * b * gain, lg * b * gain, (lb + s) * b * gain, 0f, lift,
            0f, 0f, 0f, 1f, 0f,
        )
    }
    return when (filter) {
        "MONO" -> sat(0f, gain = 1.08f, lift = -6f)
        "WARM" -> sat(0.9f, r = 1.1f, g = 1.0f, b = 0.82f, lift = 4f)
        "COOL" -> sat(0.9f, r = 0.86f, g = 0.98f, b = 1.12f)
        "VIVID" -> sat(1.45f, gain = 1.04f, lift = -6f)
        "FADE" -> sat(0.7f, gain = 0.82f, lift = 34f)
        else -> null
    }
}

/** [posterFilterMatrix] for Compose images. */
fun posterColorFilter(filter: String?): androidx.compose.ui.graphics.ColorFilter? =
    posterFilterMatrix(filter)?.let { androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(it)) }
