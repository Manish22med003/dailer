package com.gitdailer.core.recording

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import com.gitdailer.data.memory.AudioStorageManager
import com.gitdailer.data.memory.EncryptedMediaDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaybackState(
    val loaded: Boolean = false,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    /** Stop automatically here (used when playing one transcript line). */
    val stopAtMs: Long? = null,
    val error: Boolean = false,
)

/**
 * Plays encrypted conversation audio: MediaPlayer reads through [EncryptedMediaDataSource], so the
 * decrypted audio only ever exists in memory. One instance per screen; call [release] when done.
 */
class AudioPlaybackManager @Inject constructor(private val storage: AudioStorageManager) {
    private var player: MediaPlayer? = null
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()
    private var ticker: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main)

    fun load(relPath: String, wrappedKey: String) {
        release()
        runCatching {
            val reader = storage.openReader(relPath, wrappedKey)
            val p = MediaPlayer()
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            p.setDataSource(EncryptedMediaDataSource(reader))
            p.setOnCompletionListener { _state.value = _state.value.copy(playing = false, positionMs = _state.value.durationMs, stopAtMs = null); ticker?.cancel() }
            p.prepare()
            player = p
            _state.value = PlaybackState(loaded = true, durationMs = p.duration.toLong().coerceAtLeast(0))
        }.onFailure { _state.value = PlaybackState(error = true) }
    }

    fun toggle() { if (_state.value.playing) pause() else play() }

    fun play(stopAtMs: Long? = null) {
        val p = player ?: return
        runCatching {
            p.playbackParams = PlaybackParams().setSpeed(_state.value.speed)
            p.start()
            _state.value = _state.value.copy(playing = true, stopAtMs = stopAtMs)
            tick()
        }
    }

    fun pause() {
        runCatching { player?.pause() }
        _state.value = _state.value.copy(playing = false, stopAtMs = null)
        ticker?.cancel()
    }

    fun seekTo(ms: Long) {
        val p = player ?: return
        val t = ms.coerceIn(0, _state.value.durationMs)
        runCatching { p.seekTo(t, MediaPlayer.SEEK_CLOSEST) }
        _state.value = _state.value.copy(positionMs = t)
    }

    fun skip(deltaMs: Long) = seekTo(_state.value.positionMs + deltaMs)

    /** Plays one transcript line: from its start to its end. */
    fun playRange(startMs: Long, endMs: Long) { seekTo(startMs); play(stopAtMs = endMs) }

    fun setSpeed(speed: Float) {
        _state.value = _state.value.copy(speed = speed)
        val p = player ?: return
        if (_state.value.playing) runCatching { p.playbackParams = PlaybackParams().setSpeed(speed) }
    }

    private fun tick() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val p = player ?: break
                val pos = runCatching { p.currentPosition.toLong() }.getOrDefault(0)
                _state.value = _state.value.copy(positionMs = pos)
                val stop = _state.value.stopAtMs
                if (stop != null && pos >= stop) { pause(); break }
                delay(100)
            }
        }
    }

    fun release() {
        ticker?.cancel()
        runCatching { player?.release() }
        player = null
        _state.value = PlaybackState()
    }
}
