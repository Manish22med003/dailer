package com.gitdailer.feature.incall

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.gitdailer.core.common.AppLog

enum class VoiceCommand { ANSWER, DECLINE }

object VoiceCommands {
    private val answer = setOf("answer", "accept", "pick up", "pickup", "receive", "take it", "uthao", "utha lo")
    private val decline = setOf("decline", "reject", "busy", "cut", "not now", "ignore", "kaato", "kaat do")

    /** Reads a heard phrase; null unless it clearly says one thing. Pure, so it is unit-testable. */
    fun parse(heard: String): VoiceCommand? {
        val t = " " + heard.lowercase().replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim() + " "
        val a = answer.any { t.contains(" $it ") }
        val d = decline.any { t.contains(" $it ") }
        return when {
            a && !d -> VoiceCommand.ANSWER
            d && !a -> VoiceCommand.DECLINE
            else -> null
        }
    }
}

/**
 * Listens while [active] (a call is ringing and the user turned "Answer by voice" on) and calls
 * [onCommand] once for "answer" or "decline". Uses the phone's speech recogniser, on-device where
 * offered; keeps listening until a command is heard or the call stops ringing.
 */
@Composable
fun VoiceAnswerEffect(active: Boolean, onCommand: (VoiceCommand) -> Unit) {
    val context = LocalContext.current
    val latest = rememberUpdatedState(onCommand)
    DisposableEffect(active) {
        val listener = if (active && canListen(context)) VoiceListener(context) { latest.value(it) }.also { it.start() } else null
        onDispose { listener?.release() }
    }
}

private fun canListen(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
        SpeechRecognizer.isRecognitionAvailable(context)

private class VoiceListener(private val context: Context, private val onCommand: (VoiceCommand) -> Unit) {
    private var recognizer: SpeechRecognizer? = null
    private var done = false

    fun start() {
        recognizer = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else SpeechRecognizer.createSpeechRecognizer(context)
        }.onFailure { AppLog.w("voice answer unavailable", it) }.getOrNull()
        recognizer?.setRecognitionListener(listener)
        listen()
    }

    private var errors = 0

    private fun listen() {
        if (done) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        runCatching { recognizer?.startListening(intent) }.onFailure { AppLog.w("voice answer listen failed", it) }
    }

    private fun heard(candidates: List<String>?): Boolean {
        val cmd = candidates.orEmpty().firstNotNullOfOrNull { VoiceCommands.parse(it) } ?: return false
        done = true
        runCatching { recognizer?.cancel() }
        onCommand(cmd)
        return true
    }

    fun release() {
        done = true
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private companion object {
        // SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED / ERROR_LANGUAGE_UNAVAILABLE (API 31+), by value.
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13
        /** Silence and no-match errors are normal while it rings (one every few seconds); far more than that is a loop. */
        const val MAX_ERRORS = 30
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
        override fun onPartialResults(partialResults: Bundle?) { heard(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)) }
        override fun onResults(results: Bundle?) { if (!heard(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))) listen() }
        override fun onError(error: Int) {
            // Silence or noise: listen again. Permission or missing service: stop.
            // Errors that come back at once every time (busy recogniser, no language pack): stop, or the ring would spin on them.
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || error == SpeechRecognizer.ERROR_CLIENT ||
                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == ERROR_LANGUAGE_NOT_SUPPORTED || error == ERROR_LANGUAGE_UNAVAILABLE ||
                ++errors > MAX_ERRORS
            ) done = true
            listen()
        }
    }
}
