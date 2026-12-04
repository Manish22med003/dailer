package com.gitdailer.feature.calls.note

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.gitdailer.core.common.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class DictationState(
    val listening: Boolean = false,
    /** Text recognised in the current utterance so far (not yet committed). */
    val partial: String = "",
    /** 0..1 microphone level for the listening animation. */
    val level: Float = 0f,
    val error: DictationError? = null,
)

enum class DictationError { NO_MATCH, NO_PERMISSION, BUSY, UNAVAILABLE, OTHER }

/**
 * Thin wrapper over Android's SpeechRecognizer. Prefers the on-device recogniser (Android 12+)
 * so speech never leaves the phone; otherwise asks the system recogniser to work offline.
 * Must be used from the main thread.
 */
class VoiceDictation(private val context: Context, private val onFinal: (String) -> Unit) {
    private var recognizer: SpeechRecognizer? = null
    private val _state = MutableStateFlow(DictationState())
    val state: StateFlow<DictationState> = _state.asStateFlow()

    val onDevice: Boolean get() = Build.VERSION.SDK_INT >= 31 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
    val available: Boolean get() = onDevice || runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    fun start() {
        if (_state.value.listening) return
        val r = recognizer ?: create()?.also { recognizer = it } ?: run { _state.update { it.copy(error = DictationError.UNAVAILABLE) }; return }
        r.setRecognitionListener(listener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_500L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2_000L)
        _state.value = DictationState(listening = true)
        runCatching { r.startListening(intent) }.onFailure {
            AppLog.w("dictation start", it)
            _state.value = DictationState(error = DictationError.OTHER)
        }
    }

    fun stop() { runCatching { recognizer?.stopListening() } }

    fun release() {
        runCatching { recognizer?.destroy() }
        recognizer = null
        _state.value = DictationState()
    }

    private fun create(): SpeechRecognizer? = runCatching {
        when {
            onDevice && Build.VERSION.SDK_INT >= 31 -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
            else -> null
        }
    }.onFailure { AppLog.w("dictation create", it) }.getOrNull()

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) { _state.update { it.copy(level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) } }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() { _state.update { it.copy(level = 0f) } }
        override fun onError(error: Int) {
            val e = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> DictationError.NO_MATCH
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> DictationError.NO_PERMISSION
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> DictationError.BUSY
                else -> DictationError.OTHER
            }
            val pending = _state.value.partial
            if (pending.isNotBlank()) onFinal(pending)
            _state.value = DictationState(error = e)
        }
        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) onFinal(text)
            _state.value = DictationState()
        }
        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            _state.update { it.copy(partial = text) }
        }
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
