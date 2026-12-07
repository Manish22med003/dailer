package com.gitdailer.core.designsystem.component

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.theme.DialerTheme

/**
 * A glass card that leans a few degrees with the phone and catches the light as it moves, like a
 * real card in your hand. Uses the gravity sensor only while on screen; still when motion is reduced.
 */
@Composable
fun TiltGlass(
    modifier: Modifier = Modifier,
    maxDegrees: Float = 14f,
    shape: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.CircleShape,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduced = DialerTheme.motion.reduced
    val context = LocalContext.current
    val rawX = remember { mutableFloatStateOf(0f) }
    val rawY = remember { mutableFloatStateOf(0f) }
    val x = remember { Animatable(0f) }
    val y = remember { Animatable(0f) }
    if (!reduced) {
        DisposableEffect(Unit) {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            // Resting angle: whatever the phone first reads, so holding it at any angle looks level.
            var base: Pair<Float, Float>? = null
            val listener = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    val gx = e.values[0] / SensorManager.GRAVITY_EARTH
                    val gy = e.values[1] / SensorManager.GRAVITY_EARTH
                    val b = base ?: (gx to gy).also { base = it }
                    // Everyday tilts move gravity by only 0.1–0.3 g, so amplify them to make the lean clearly visible.
                    rawX.floatValue = ((gx - b.first) * GAIN).coerceIn(-1f, 1f)
                    rawY.floatValue = ((gy - b.second) * GAIN).coerceIn(-1f, 1f)
                }
                override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
            }
            if (sensor != null) sm?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            onDispose { sm?.unregisterListener(listener) }
        }
        LaunchedEffect(Unit) { snapshotFlow { rawX.floatValue }.collectLatest { x.animateTo(it, spring(dampingRatio = 0.8f, stiffness = 120f)) } }
        LaunchedEffect(Unit) { snapshotFlow { rawY.floatValue }.collectLatest { y.animateTo(it, spring(dampingRatio = 0.8f, stiffness = 120f)) } }
    }
    Box(
        modifier
            .graphicsLayer {
                rotationY = x.value * maxDegrees
                rotationX = -y.value * maxDegrees
                // Parallax: the card drifts a few dp against the tilt.
                translationX = -x.value * 6.dp.toPx()
                translationY = y.value * 6.dp.toPx()
                cameraDistance = 12f * density
                this.shape = shape
                clip = true
            }
            .drawWithContent {
                drawContent()
                if (!reduced) {
                    // Sheen: a bright highlight that slides across the glass with the tilt, plus a faint rim.
                    val cx = size.width * (0.5f - x.value * 0.8f)
                    val cy = size.height * (0.5f + y.value * 0.8f)
                    drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.08f), Color.Transparent),
                        Offset(cx, cy), size.maxDimension * 0.55f))
                    drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent, Color.White.copy(alpha = 0.10f)),
                        Offset(cx - size.width, cy - size.height), Offset(cx + size.width, cy + size.height)))
                }
            },
        content = content,
    )
}

private const val GAIN = 3f
