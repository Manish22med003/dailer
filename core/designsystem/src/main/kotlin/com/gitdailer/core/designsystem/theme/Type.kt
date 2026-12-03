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
    inter(300), inter(400), inter(500), inter(600), inter(700),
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
    display = ts(34f, 41f, 700, (-0.02).em, scale),
    title = ts(22f, 28f, 650.coerceAtMost(700), (-0.01).em, scale),
    headline = ts(17f, 22f, 600, (-0.005).em, scale),
    body = ts(17f, 22f, 400, scale = scale),
    bodyStrong = ts(17f, 22f, 500, scale = scale),
    callout = ts(15f, 20f, 400, scale = scale),
    footnote = ts(13f, 18f, 400, scale = scale),
    caption = ts(12f, 16f, 500, 0.01.em, scale),
    keypadDigit = ts(34f, 38f, 300, scale = scale, features = TABULAR),
    keypadLetters = ts(10f, 12f, 600, 0.15.em, scale),
    dialedNumber = ts(36f, 44f, 400, (-0.01).em, scale, TABULAR),
    callTimer = ts(17f, 22f, 500, scale = scale, features = TABULAR),
    sectionLabel = ts(13f, 18f, 600, 0.04.em, scale),
)
