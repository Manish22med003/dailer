package com.gitdailer.core.recording

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.OutputStream
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlin.concurrent.thread
import kotlin.coroutines.resume

/** One recognised utterance. */
data class Recognised(val text: String, val confidence: Float?)

sealed interface UtteranceResult {
    data class Text(val r: Recognised) : UtteranceResult
    data object NoSpeech : UtteranceResult
    data object LanguageUnavailable : UtteranceResult
    data class Error(val code: Int) : UtteranceResult
}

/** Which languages the on-device recogniser has, as far as Android reports it. */
data class LanguageSupport(val installed: List<String>, val downloadable: List<String>, val pending: List<String>)

/**
 * Speech-to-text engines sit behind this interface so a bundled model (Vosk, whisper.cpp, sherpa-onnx)
 * can be added later without touching the pipeline.
 */
interface TranscriptionEngine {
    val name: String
    fun available(): Boolean
    /** Starts a recognition session for one utterance; [writeAudio] writes 16 kHz mono PCM and returns. */
    suspend fun recognise(languageTag: String?, writeAudio: (OutputStream) -> Unit): UtteranceResult
    fun close() {}
}

/**
 * Android's on-device recogniser (Android 13+), fed decoded audio through a pipe one utterance at a time
 * so every line gets real start and end times. It never falls back to a cloud recogniser: where no
 * on-device recogniser exists, [available] is false and the app says transcription isn't possible on
 * this phone instead of uploading audio.
 */
class OnDeviceSpeechEngine @Inject constructor(private val context: android.app.Application) : TranscriptionEngine {
    override val name = "Android on-device speech recognition"
    private var recognizer: SpeechRecognizer? = null

    override fun available(): Boolean = Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    @RequiresApi(33)
    suspend fun languageSupport(tag: String?): LanguageSupport? = withContext(Dispatchers.Main) {
        if (!available()) return@withContext null
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        try {
            withTimeoutOrNull(5_000) {
                suspendCancellableCoroutine { cont ->
                    r.checkRecognitionSupport(intent(tag), Executors.newSingleThreadExecutor(), object : RecognitionSupportCallback {
                        override fun onSupportResult(s: RecognitionSupport) {
                            if (cont.isActive) cont.resume(LanguageSupport(s.installedOnDeviceLanguages, s.supportedOnDeviceLanguages, s.pendingOnDeviceLanguages))
                        }
                        override fun onError(error: Int) { if (cont.isActive) cont.resume(null) }
                    })
                }
            }
        } finally { r.destroy() }
    }

    /** Asks Android to download the on-device model for [tag] (shown by the system, over Wi-Fi where set). */
    @RequiresApi(33)
    suspend fun downloadLanguage(tag: String) = withContext(Dispatchers.Main) {
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        runCatching { r.triggerModelDownload(intent(tag)) }
        r.destroy()
    }

    private fun intent(tag: String?) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .apply { if (tag != null) putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag) }

    override suspend fun recognise(languageTag: String?, writeAudio: (OutputStream) -> Unit): UtteranceResult {
        if (Build.VERSION.SDK_INT < 33 || !available()) return UtteranceResult.LanguageUnavailable
        val pipe = ParcelFileDescriptor.createPipe()
        val read = pipe[0]; val write = pipe[1]
        val writer = thread(name = "memory-asr-feed", isDaemon = true) {
            runCatching { ParcelFileDescriptor.AutoCloseOutputStream(write).use(writeAudio) }
        }
        val done = CompletableDeferred<UtteranceResult>()
        try {
            withContext(Dispatchers.Main) {
                val r = recognizer ?: SpeechRecognizer.createOnDeviceSpeechRecognizer(context).also { recognizer = it }
                r.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(results: Bundle) {
                        val texts = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val conf = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()?.takeIf { it >= 0f }
                        val t = texts?.firstOrNull()?.trim()
                        done.complete(if (t.isNullOrEmpty()) UtteranceResult.NoSpeech else UtteranceResult.Text(Recognised(t, conf)))
                    }
                    override fun onError(error: Int) {
                        done.complete(when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> UtteranceResult.NoSpeech
                            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> UtteranceResult.LanguageUnavailable
                            else -> UtteranceResult.Error(error)
                        })
                    }
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                r.startListening(intent(languageTag)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, read)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, PcmDecoder.RATE)
                    // An utterance ends when its audio ends; don't wait for extra silence.
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L))
            }
            return withTimeoutOrNull(90_000) { done.await() } ?: UtteranceResult.Error(-1).also {
                withContext(Dispatchers.Main) { runCatching { recognizer?.cancel() } }
            }
        } finally {
            runCatching { read.close() }
            writer.join(2_000)
        }
    }

    override fun close() {
        val r = recognizer ?: return
        recognizer = null
        android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { r.destroy() } }
    }
}
