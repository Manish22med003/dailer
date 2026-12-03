package com.gitdailer.core.designsystem.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.theme.DialerTheme
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Glass is a material used only where content scrolls beneath a surface (top bars, the
 * navigation pill, sheets, the in-call tray). One [HazeState] per screen captures the content;
 * surfaces sample it. On API < 31 Haze draws a translucent scrim instead of a real blur, which
 * is the intended graceful fallback (no fake blur).
 */
val LocalGlassState = staticCompositionLocalOf<HazeState?> { null }

/** Wrap a screen: content inside [background] is captured for glass surfaces drawn in [foreground]. */
@Composable
fun GlassScaffold(
    modifier: Modifier = Modifier,
    background: @Composable () -> Unit,
    foreground: @Composable () -> Unit,
) {
    val state = rememberHazeState()
    CompositionLocalProvider(LocalGlassState provides state) {
        Box(modifier) {
            Box(Modifier.hazeSource(state)) { background() }
            foreground()
        }
    }
}

/**
 * Applies the glass material to a surface: backdrop blur + tint + a hairline highlight stroke.
 * Falls back to an opaque elevated surface when glass is disabled (high contrast / user choice).
 */
@Composable
fun Modifier.glass(
    shape: Shape,
    blurRadius: Dp = 28.dp,
    tint: Color = DialerTheme.colors.glassTint,
    stroke: Boolean = true,
): Modifier {
    val colors = DialerTheme.colors
    val look = DialerTheme.look
    val state = LocalGlassState.current
    val strokeBrush = remember(colors) {
        Brush.verticalGradient(listOf(colors.glassHighlight, colors.glassStroke))
    }
    var m = this.clip(shape)
    m = if (look.glassEnabled && state != null) {
        val style = remember(tint, blurRadius) {
            HazeBlurStyle {
                blurRadius(blurRadius)
                backgroundColor(tint.copy(alpha = 1f))
                colorEffects(listOf(HazeColorEffect.tint(tint)))
                noiseFactor(0.04f)
            }
        }
        m.hazeBlur(input = HazeInput.Sources(state), style = style)
    } else {
        m.background(if (look.highContrast) colors.surfaceElevated else tint.copy(alpha = 0.94f))
    }
    if (stroke) m = m.border(0.75.dp, strokeBrush, shape)
    return m
}
