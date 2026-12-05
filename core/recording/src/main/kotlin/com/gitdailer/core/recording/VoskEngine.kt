package com.gitdailer.core.recording

import com.gitdailer.core.common.AppLog
import com.gitdailer.domain.memory.AsrText
import com.gitdailer.domain.memory.OfflineModelCatalog
import com.gitdailer.domain.memory.VoskJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.OutputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Git Dailer's bundled offline recogniser: Vosk (Kaldi) running in-process on a downloaded model. Works on
 * every Android version the app supports, with no Google services, and gives word timings and confidences.
 * The loaded model is kept between utterances of one conversation and released by [close].
 */
@Singleton
class VoskEngine @Inject constructor(private val models: OfflineModelManager) : TranscriptionEngine {
    override val name = "Git Dailer offline speech (Vosk)"
    private var loadedId: String? = null
    private var model: Model? = null

    override fun available(): Boolean = models.installed().isNotEmpty()

    /** The installed model for [languageTag], or null (the caller then reports the language as missing). */
    fun modelFor(languageTag: String?): String? =
        OfflineModelCatalog.forLanguage(languageTag, Locale.getDefault().toLanguageTag(), models.installed())?.id

    override suspend fun recognise(languageTag: String?, writeAudio: (OutputStream) -> Unit): UtteranceResult = withContext(Dispatchers.Default) {
        val id = modelFor(languageTag) ?: return@withContext UtteranceResult.LanguageUnavailable
        val m = try { load(id) } catch (e: Throwable) {
            // A corrupt model folder or missing native library: report it rather than crash the pipeline.
            AppLog.w("vosk model load failed", e); return@withContext UtteranceResult.Error(-2)
        }
        val parts = ArrayList<AsrText>()
        try {
            Recognizer(m, PcmDecoder.RATE.toFloat()).use { rec ->
                rec.setWords(true)
                val sink = object : OutputStream() {
                    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        val chunk = if (off == 0 && len == b.size) b else b.copyOfRange(off, off + len)
                        // True at a pause Vosk treats as an endpoint: collect that piece before continuing.
                        if (rec.acceptWaveForm(chunk, chunk.size)) VoskJson.parse(rec.result)?.let(parts::add)
                    }
                }
                writeAudio(sink)
                VoskJson.parse(rec.finalResult)?.let(parts::add)
            }
        } catch (e: Throwable) {
            AppLog.w("vosk recognition failed", e); return@withContext UtteranceResult.Error(-3)
        }
        val merged = VoskJson.merge(parts) ?: return@withContext UtteranceResult.NoSpeech
        UtteranceResult.Text(Recognised(merged.text, merged.confidence))
    }

    @Synchronized private fun load(id: String): Model {
        model?.takeIf { loadedId == id }?.let { return it }
        model?.close(); model = null; loadedId = null
        runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }
        return Model(models.dir(id).absolutePath).also { model = it; loadedId = id }
    }

    @Synchronized override fun close() {
        runCatching { model?.close() }
        model = null; loadedId = null
    }
}
