package com.gitdailer.core.designsystem.theme

import android.os.Build
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.haptics.Haptics
import com.gitdailer.core.designsystem.haptics.LocalHaptics
import com.gitdailer.core.designsystem.haptics.rememberHaptics
import com.gitdailer.core.model.AccentColor
import com.gitdailer.core.model.AppearanceSettings
import com.gitdailer.core.model.KeypadStyle
import com.gitdailer.core.model.ThemeMode

@Immutable
data class DialerDimens(
    val gutter: Dp = 16.dp,
    val rowHeight: Dp = 56.dp,
    val avatarRow: Dp = 40.dp,
    val keypadKey: Dp = 66.dp,
    val keypadSpacingH: Dp = 24.dp,
    val keypadSpacingV: Dp = 10.dp,
    val callButton: Dp = 62.dp,
    val minTouch: Dp = 48.dp,
)

@Immutable
data class DialerMotion(val reduced: Boolean) {
    fun <T> standard(): AnimationSpec<T> =
        if (reduced) tween(120) else spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
    fun <T> press(): AnimationSpec<T> =
        if (reduced) snap() else spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessHigh)
    fun <T> gentle(): AnimationSpec<T> =
        if (reduced) tween(150) else spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)
}

@Immutable
data class DialerLook(
    val keypadStyle: KeypadStyle,
    val glassEnabled: Boolean,
    val highContrast: Boolean,
    val seniorMode: Boolean,
    val oneHanded: com.gitdailer.core.model.OneHanded = com.gitdailer.core.model.OneHanded.OFF,
)

val LocalDialerColors = staticCompositionLocalOf { lightColors(AccentPalettes.getValue(AccentColor.SIGNAL_GREEN).light) }
val LocalDialerTypography = staticCompositionLocalOf { dialerTypography() }
val LocalDialerDimens = staticCompositionLocalOf { DialerDimens() }
val LocalDialerMotion = staticCompositionLocalOf { DialerMotion(false) }
val LocalDialerLook = staticCompositionLocalOf { DialerLook(KeypadStyle.CIRCLE, true, false, false) }

/** Entry point to the design system tokens: `DialerTheme.colors.accent` etc. */
object DialerTheme {
    val colors: DialerColors @Composable get() = LocalDialerColors.current
    val typography: DialerTypography @Composable get() = LocalDialerTypography.current
    val dimens: DialerDimens @Composable get() = LocalDialerDimens.current
    val motion: DialerMotion @Composable get() = LocalDialerMotion.current
    val look: DialerLook @Composable get() = LocalDialerLook.current
    val haptics: Haptics @Composable get() = LocalHaptics.current
}

@Composable
fun GitDailerTheme(
    settings: AppearanceSettings = AppearanceSettings(),
    systemReducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val dynamic = settings.accent == AccentColor.DYNAMIC && Build.VERSION.SDK_INT >= 31
    val dynamicScheme: ColorScheme? = if (dynamic) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null
    val accent = dynamicScheme?.primary
        ?: AccentPalettes[settings.accent]?.let { if (dark) it.dark else it.light }
        ?: AccentPalettes.getValue(AccentColor.SIGNAL_GREEN).let { if (dark) it.dark else it.light }
    val colors = if (dark) darkColors(accent, settings.highContrast) else lightColors(accent, settings.highContrast)
    val scale = if (settings.seniorMode) 1.2f else 1f
    val typography = remember(scale) { dialerTypography(scale) }
    // Keys shrink on short screens so the T9 results above the keypad keep room for several rows.
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val dimens = when {
        settings.seniorMode -> DialerDimens(keypadKey = 76.dp, keypadSpacingH = 20.dp, keypadSpacingV = 10.dp, rowHeight = 68.dp, avatarRow = 48.dp, callButton = 72.dp)
        screenHeight < 720 -> DialerDimens(keypadKey = 58.dp, keypadSpacingH = 22.dp, keypadSpacingV = 8.dp, callButton = 56.dp)
        else -> DialerDimens()
    }
    val motion = DialerMotion(settings.reducedMotion || systemReducedMotion)
    val look = DialerLook(
        keypadStyle = settings.keypadStyle,
        glassEnabled = settings.glassEffects && !settings.highContrast,
        highContrast = settings.highContrast,
        seniorMode = settings.seniorMode,
        oneHanded = settings.oneHanded,
    )
    val haptics = rememberHaptics(settings.haptics)
    val scheme = materialScheme(colors, dynamicScheme)

    CompositionLocalProvider(
        LocalDialerColors provides colors,
        LocalDialerTypography provides typography,
        LocalDialerDimens provides dimens,
        LocalDialerMotion provides motion,
        LocalDialerLook provides look,
        LocalHaptics provides haptics,
    ) {
        MaterialTheme(colorScheme = scheme, typography = materialTypography(typography), content = content)
    }
}

private fun materialScheme(c: DialerColors, dynamic: ColorScheme?): ColorScheme {
    val base = if (c.isDark) darkColorScheme() else lightColorScheme()
    return (dynamic ?: base).copy(
        primary = c.accent,
        onPrimary = c.onAccent,
        primaryContainer = c.accentSoft,
        onPrimaryContainer = c.textPrimary,
        secondary = c.accent,
        onSecondary = c.onAccent,
        background = c.background,
        onBackground = c.textPrimary,
        surface = c.surface,
        onSurface = c.textPrimary,
        surfaceVariant = c.surfacePressed,
        onSurfaceVariant = c.textSecondary,
        surfaceContainer = c.surfaceElevated,
        surfaceContainerHigh = c.surfaceElevated,
        surfaceContainerHighest = c.surfacePressed,
        surfaceContainerLow = c.surface,
        surfaceContainerLowest = c.background,
        outline = c.separator,
        outlineVariant = c.separator,
        error = c.danger,
        errorContainer = c.dangerSoft,
        scrim = c.scrim,
    )
}

private fun materialTypography(t: DialerTypography): Typography = Typography(
    displaySmall = t.display,
    headlineMedium = t.display,
    headlineSmall = t.title,
    titleLarge = t.title,
    titleMedium = t.headline,
    titleSmall = t.callout.copy(fontWeight = t.headline.fontWeight),
    bodyLarge = t.body,
    bodyMedium = t.callout,
    bodySmall = t.footnote,
    labelLarge = t.bodyStrong.copy(fontSize = t.callout.fontSize, lineHeight = t.callout.lineHeight),
    labelMedium = t.caption,
    labelSmall = t.caption,
)
