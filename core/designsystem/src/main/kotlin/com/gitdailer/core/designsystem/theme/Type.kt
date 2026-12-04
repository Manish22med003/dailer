package com.gitdailer.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.gitdailer.core.designsystem.R

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun inter(weight: Int) = Font(
    R.font.inter_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Inter (SIL OFL 1.1), bundled as a single variable font. */
val InterFamily: FontFamily = FontFamily(
    inter(300), inter(400), inter(500), inter(600), inter(700), inter(800), inter(900),
)

private const val TABULAR = "tnum"

@Immutable
data class DialerTypography(
    val display: TextStyle,
    val title: TextStyle,
    val headline: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val callout: TextStyle,
    val footnote: TextStyle,
    val caption: TextStyle,
    val keypadDigit: TextStyle,
    val keypadLetters: TextStyle,
    val dialedNumber: TextStyle,
    val callTimer: TextStyle,
    val sectionLabel: TextStyle,
)

private fun ts(size: Float, line: Float, weight: Int, tracking: TextUnit = 0.sp, scale: Float, features: String? = null) =
    TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight(weight),
        fontSize = (size * scale).sp,
        lineHeight = (line * scale).sp,
        letterSpacing = tracking,
        fontFeatureSettings = features,
    )

fun dialerTypography(scale: Float = 1f): DialerTypography = DialerTypography(
    display = ts(28f, 34f, 700, (-0.02).em, scale),
    title = ts(20f, 26f, 650.coerceAtMost(700), (-0.01).em, scale),
    headline = ts(16f, 21f, 600, (-0.005).em, scale),
    body = ts(15f, 20f, 400, scale = scale),
    bodyStrong = ts(15f, 20f, 500, scale = scale),
    callout = ts(14f, 19f, 400, scale = scale),
    footnote = ts(12f, 16f, 400, scale = scale),
    caption = ts(11f, 14f, 500, 0.01.em, scale),
    keypadDigit = ts(28f, 32f, 300, scale = scale, features = TABULAR),
    keypadLetters = ts(9f, 11f, 600, 0.15.em, scale),
    dialedNumber = ts(30f, 36f, 400, (-0.01).em, scale, TABULAR),
    callTimer = ts(16f, 21f, 500, scale = scale, features = TABULAR),
    sectionLabel = ts(12f, 16f, 600, 0.04.em, scale),
)
