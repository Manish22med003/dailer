package com.gitdailer.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.KeypadStyle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class KeypadKey(val symbol: Char, val letters: String, val longPressLabel: String? = null)

val StandardKeypad: List<List<KeypadKey>> = listOf(
    listOf(KeypadKey('1', "", "Voicemail"), KeypadKey('2', "ABC"), KeypadKey('3', "DEF")),
    listOf(KeypadKey('4', "GHI"), KeypadKey('5', "JKL"), KeypadKey('6', "MNO")),
    listOf(KeypadKey('7', "PQRS"), KeypadKey('8', "TUV"), KeypadKey('9', "WXYZ")),
    listOf(KeypadKey('*', ""), KeypadKey('0', "+", "Plus"), KeypadKey('#', "")),
)

@Composable
fun keypadShape(): Shape = when (DialerTheme.look.keypadStyle) {
    KeypadStyle.CIRCLE -> CircleShape
    KeypadStyle.SQUIRCLE -> RoundedCornerShape(28)
}

/**
 * One dial key. Input fires on touch-down (not release) for instant response; release and
 * cancel are reported so DTMF tones stop exactly with the finger. Long-press fires after the
 * platform timeout. TalkBack users get click and a custom long-press action.
 */
@Composable
fun DialKey(
    key: KeypadKey,
    onPress: (Char) -> Unit,
    onRelease: (Char) -> Unit,
    onLongPress: ((Char) -> Unit)?,
    modifier: Modifier = Modifier,
    size: Dp = DialerTheme.dimens.keypadKey,
) {
    val colors = DialerTheme.colors
    val typography = DialerTheme.typography
    val haptics = DialerTheme.haptics
    val longPressTimeout = LocalViewConfiguration.current.longPressTimeoutMillis
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, DialerTheme.motion.press(), label = "key")
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val currentOnLong by rememberUpdatedState(onLongPress)
    val shape = keypadShape()
    val description = buildString {
        append(
            when (key.symbol) {
                '*' -> "Star"
                '#' -> "Pound"
                else -> key.symbol.toString()
            }
        )
        if (key.letters.isNotEmpty() && key.letters != "+") append(", ").append(key.letters.toCharArray().joinToString(" "))
    }

    Box(
        modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(if (pressed) colors.keypadKeyPressed else colors.keypadKey)
            .pointerInput(key) {
                coroutineScope {
                    val scope = this
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        pressed = true
                        haptics.keyPress()
                        currentOnPress(key.symbol)
                        val job = scope.launch {
                            delay(longPressTimeout)
                            val l = currentOnLong
                            if (l != null) {
                                haptics.longPress()
                                l(key.symbol)
                            }
                        }
                        waitForUpOrCancellation()
                        job.cancel()
                        pressed = false
                        currentOnRelease(key.symbol)
                    }
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
                onClick { currentOnPress(key.symbol); currentOnRelease(key.symbol); true }
                val l = currentOnLong
                if (l != null && key.longPressLabel != null) {
                    customActions = listOf(CustomAccessibilityAction(key.longPressLabel) {
                        // Same order as touch: the key is pressed first, then held, then released.
                        currentOnPress(key.symbol); l(key.symbol); currentOnRelease(key.symbol); true
                    })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(key.symbol.toString(), style = typography.keypadDigit, color = colors.textPrimary)
            when {
                key.symbol == '1' -> Icon(DialerIcons.Voicemail, null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                key.letters.isNotEmpty() -> Text(key.letters, style = typography.keypadLetters, color = colors.textSecondary)
                else -> Box(Modifier.size(14.dp))
            }
        }
    }
}

@Composable
fun Keypad(
    onPress: (Char) -> Unit,
    onRelease: (Char) -> Unit,
    onLongPress: (Char) -> Unit,
    modifier: Modifier = Modifier,
    longPressKeys: Set<Char> = setOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9'),
) {
    val d = DialerTheme.dimens
    Column(modifier, verticalArrangement = Arrangement.spacedBy(d.keypadSpacingV), horizontalAlignment = Alignment.CenterHorizontally) {
        StandardKeypad.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(d.keypadSpacingH)) {
                row.forEach { k ->
                    DialKey(
                        key = k,
                        onPress = onPress,
                        onRelease = onRelease,
                        onLongPress = if (k.symbol in longPressKeys) onLongPress else null,
                    )
                }
            }
        }
    }
}
