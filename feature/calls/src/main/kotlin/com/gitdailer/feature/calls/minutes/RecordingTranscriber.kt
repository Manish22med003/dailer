package com.gitdailer.feature.calls.minutes

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread

/**
 * Turns a call recording into text segments with Android's ON-DEVICE speech recogniser, reading the
 * decoded audio from a pipe (Android 13+). Each segment is speech between pauses. The audio never
 * leaves the phone: if no on-device recogniser exists, it reports [Result.Unsupported] instead of
 * falling back to a cloud service.
 */
class RecordingTranscriber(private val context: Context) {
    sealed interface Result {
        data class Done(val segments: List<String>, val durationMs: Long) : Result
        data object Unsupported : Result
        data object Unreadable : Result
        data object NoSpeech : Result
        data class Failed(val code: Int) : Result
    }

    fun isSupported(): Boolean =
        Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    suspend fun transcribe(uri: Uri, onSegment: (Int) -> Unit = {}): Result {
        if (android.os.Build.VERSION.SDK_INT < 33 || !isSupported()) return Result.Unsupported
        val pipe = ParcelFileDescriptor.createPipe()
        val read = pipe[0]
        val write = pipe[1]
        val duration = java.util.concurrent.atomic.AtomicLong(0)
        val unreadable = java.util.concurrent.atomic.AtomicBoolean(false)
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val writer = thread(name = "recording-decode", isDaemon = true) {
            ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                try { duration.set(RecordingAudio.decodeTo(context, uri, out) { stop.get() }) }
                catch (_: Exception) { unreadable.set(true) }
            }
        }
        val segments = mutableListOf<String>()
        val done = CompletableDeferred<Int?>()
        val recognizer = withContext(Dispatchers.Main) { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }
        try {
            withContext(Dispatchers.Main) {
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onSegmentResults(results: Bundle) {
                        results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                            ?.takeIf { it.isNotEmpty() }?.let { segments += it; onSegment(segments.size) }
                    }
                    override fun onEndOfSegmentedSession() { done.complete(null) }
                    override fun onResults(results: Bundle) {
                        results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                            ?.takeIf { it.isNotEmpty() && segments.isEmpty() }?.let { segments += it }
                        done.complete(null)
                    }
                    override fun onError(error: Int) { done.complete(error) }
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                recognizer.startListening(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, read)
                        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RecordingAudio.RATE),
                )
            }
            val error = done.await()
            return when {
                unreadable.get() && segments.isEmpty() -> Result.Unreadable
                segments.isNotEmpty() -> Result.Done(segments.toList(), duration.get())
                error == null || error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Result.NoSpeech
                error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> Result.Unsupported
                else -> Result.Failed(error)
            }
        } finally {
            stop.set(true)
            withContext(Dispatchers.Main) { runCatching { recognizer.cancel() }; runCatching { recognizer.destroy() } }
            runCatching { read.close() }
            writer.join(2_000)
        }
    }
}
