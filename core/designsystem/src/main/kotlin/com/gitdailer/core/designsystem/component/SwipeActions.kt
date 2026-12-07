package com.gitdailer.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.theme.DialerTheme
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Gesture dialling: swipe a row right to run [onRight] (call) or left to run [onLeft] (message). The
 * coloured action shows underneath as you drag; one haptic tick at the point where letting go acts.
 * A null action disables that direction.
 */
@Composable
fun SwipeActions(
    rightIcon: ImageVector, rightLabel: String, onRight: (() -> Unit)?,
    leftIcon: ImageVector, leftLabel: String, onLeft: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = DialerTheme.colors
    val haptics = DialerTheme.haptics
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    var armed by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        val x = offset.value
        if (x != 0f) {
            val right = x > 0
            Box(
                Modifier.matchParentSize().background((if (right) colors.call else colors.accent).copy(alpha = if (abs(x) >= threshold) 1f else 0.55f)),
                contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Icon(if (right) rightIcon else leftIcon, if (right) rightLabel else leftLabel, tint = Color.White,
                    modifier = Modifier.padding(horizontal = 24.dp).size(26.dp).graphicsLayer {
                        val s = (abs(x) / threshold).coerceIn(0.6f, 1.15f); scaleX = s; scaleY = s
                    })
            }
        }
        Box(
            Modifier.graphicsLayer { translationX = offset.value }.background(colors.background)
                .pointerInput(onRight != null, onLeft != null) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val v = offset.value
                            if (v >= threshold) onRight?.invoke() else if (v <= -threshold) onLeft?.invoke()
                            armed = false
                            scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 500f)) }
                        },
                        onDragCancel = { armed = false; scope.launch { offset.animateTo(0f) } },
                    ) { change, drag ->
                        val next = (offset.value + drag).let {
                            when {
                                it > 0 && onRight == null -> 0f
                                it < 0 && onLeft == null -> 0f
                                else -> it.coerceIn(-threshold * 1.6f, threshold * 1.6f)
                            }
                        }
                        if (next != offset.value) change.consume()
                        val nowArmed = abs(next) >= threshold
                        if (nowArmed && !armed) haptics.tick()
                        armed = nowArmed
                        scope.launch { offset.snapTo(next) }
                    }
                },
        ) { content() }
    }
}
