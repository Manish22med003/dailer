package com.gitdailer.feature.incall

import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.widget.ImageView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.gitdailer.core.common.AppLog
import com.gitdailer.data.local.CallerMedia
import com.gitdailer.data.local.CallerMediaKind

/**
 * Full-bleed calling-screen media. Video loops muted (the ringtone or call audio is what you hear)
 * and is centre-cropped; GIF / animated WebP play through AnimatedImageDrawable. Errors fall back
 * silently to the normal background.
 */
@Composable
fun CallerMediaView(media: CallerMedia, modifier: Modifier = Modifier.fillMaxSize(), onError: () -> Unit = {}, filter: String? = null) {
    when (media.kind) {
        CallerMediaKind.VIDEO -> LoopingVideo(media, modifier, onError)
        CallerMediaKind.ANIMATED, CallerMediaKind.IMAGE -> MediaImage(media, modifier, onError, filter)
    }
}

@Composable
private fun MediaImage(media: CallerMedia, modifier: Modifier, onError: () -> Unit, filter: String? = null) {
    val context = LocalContext.current
    val drawable = remember(media.file.path) {
        runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(media.file)) }
            .onFailure { AppLog.w("caller media decode failed", it) }.getOrNull()
    }
    if (drawable == null) { onError(); return }
    DisposableEffect(drawable) {
        (drawable as? AnimatedImageDrawable)?.apply { repeatCount = AnimatedImageDrawable.REPEAT_INFINITE; start() }
        onDispose { (drawable as? AnimatedImageDrawable)?.stop() }
    }
    AndroidView(
        factory = { ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO } },
        update = {
            it.setImageDrawable(drawable)
            // The calling card's picture filter (black and white, warm…); videos play as they are.
            it.colorFilter = com.gitdailer.core.designsystem.component.posterFilterMatrix(filter)?.let { m -> android.graphics.ColorMatrixColorFilter(m) }
        },
        modifier = modifier,
    )
}

@Composable
private fun LoopingVideo(media: CallerMedia, modifier: Modifier, onError: () -> Unit) {
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(media.file.path) {
        onDispose { player?.runCatching { stop(); release() }; player = null }
    }
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                importantForAccessibility = TextureView.IMPORTANT_FOR_ACCESSIBILITY_NO
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        val mp = MediaPlayer()
                        try {
                            mp.setDataSource(media.file.path)
                            mp.setSurface(Surface(st))
                            mp.isLooping = true
                            mp.setVolume(0f, 0f)
                            mp.setOnVideoSizeChangedListener { _, vw, vh -> centerCrop(this@apply, vw, vh) }
                            mp.setOnErrorListener { _, what, extra -> AppLog.w("caller video error $what/$extra"); onError(); true }
                            mp.setOnPreparedListener { it.start() }
                            mp.prepareAsync()
                            player = mp
                        } catch (e: Exception) {
                            AppLog.w("caller video failed", e); mp.release(); onError()
                        }
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        player?.let { centerCrop(this@apply, it.videoWidth, it.videoHeight) }
                    }
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        player?.runCatching { stop(); release() }; player = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier,
    )
}

/** Scales the video so it covers the view (like CENTER_CROP) instead of stretching. */
private fun centerCrop(view: TextureView, videoW: Int, videoH: Int) {
    val vw = view.width.toFloat(); val vh = view.height.toFloat()
    if (videoW <= 0 || videoH <= 0 || vw <= 0f || vh <= 0f) return
    val scale = maxOf(vw / videoW, vh / videoH)
    val sx = videoW * scale / vw
    val sy = videoH * scale / vh
    view.setTransform(Matrix().apply { setScale(sx, sy, vw / 2f, vh / 2f) })
}
