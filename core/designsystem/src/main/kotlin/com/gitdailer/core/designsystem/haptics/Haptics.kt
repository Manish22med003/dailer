package com.gitdailer.core.designsystem.haptics

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import com.gitdailer.core.model.HapticsLevel

/** Semantic haptic events mapped to platform constants. Honours the user's level setting. */
@Stable
class Haptics internal constructor(private val view: View?, private val level: HapticsLevel) {

    fun keyPress() = perform(
        subtle = HapticFeedbackConstants.KEYBOARD_TAP,
        crisp = HapticFeedbackConstants.KEYBOARD_PRESS,
    )

    fun tick() = perform(
        subtle = HapticFeedbackConstants.TEXT_HANDLE_MOVE,
        crisp = HapticFeedbackConstants.CLOCK_TICK,
    )

    fun longPress() = perform(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.LONG_PRESS)

    fun confirm() = perform(
        subtle = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
        crisp = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
    )

    fun reject() = perform(
        subtle = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS,
        crisp = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS,
    )

    fun thresholdCrossed() = perform(
        subtle = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.CONTEXT_CLICK,
        crisp = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.LONG_PRESS,
    )

    private fun perform(subtle: Int, crisp: Int) {
        val v = view ?: return
        when (level) {
            HapticsLevel.OFF -> Unit
            HapticsLevel.SUBTLE -> v.performHapticFeedback(subtle)
            HapticsLevel.CRISP -> v.performHapticFeedback(crisp, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        }
    }

}

/** Default when no theme is installed: does nothing. Created per lookup so no View is ever held statically. */
val LocalHaptics = staticCompositionLocalOf { Haptics(null, HapticsLevel.OFF) }

@Composable
fun rememberHaptics(level: HapticsLevel): Haptics {
    val view = LocalView.current
    return remember(view, level) { Haptics(view, level) }
}
