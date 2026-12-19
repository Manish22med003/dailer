package com.gitdailer.core.ai.heads

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.nio.LongBuffer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Git Dailer's own small model for call-history questions (ONNX, ~19 MB), run on the phone with ONNX Runtime.
 * It only labels the question; [HeadsGuardrails] reads every number and has the last word. The answer is used only when
 * it is above the calibrated threshold (calibration.json); callers keep their rules result otherwise.
 *
 * Installed versions live in files/heads/<version>/; the active one is switched only after a new one loads and answers.
 */
@Singleton
class HeadsModel @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val prefs = context.getSharedPreferences("heads_model", Context.MODE_PRIVATE)
    val root: File get() = File(context.filesDir, "heads").apply { mkdirs() }
    private val lock = Mutex()
    @Volatile private var loaded: Loaded? = null
    private val _installedBytes = MutableStateFlow(activeDir()?.let(::dirBytes) ?: 0L)
    /** Size of the active model on disk; 0 when none is installed. */
    val installedBytes: StateFlow<Long> = _installedBytes.asStateFlow()

    fun activeVersion(): String? = prefs.getString(KEY_ACTIVE, null)?.takeIf { File(root, it).isDirectory }
    private fun activeDir(): File? = activeVersion()?.let { File(root, it) }
    fun installed(): Boolean = activeVersion() != null

    /** A call-history answer, or null when no model is installed or it fails (the caller keeps its rules result). */
    suspend fun ask(text: String, names: List<String>): HeadsAnswer? = withContext(io) {
        runCatching {
            lock.withLock {
                val dir = activeDir() ?: return@withLock null
                val m = loaded?.takeIf { it.dir == dir } ?: Loaded.open(dir).also { loaded?.close(); loaded = it }
                m.answer(text, names)
            }
        }.onFailure { AppLog.w("heads model failed", it) }.getOrNull()
    }

    /** Loads [dir] and answers one question; throws when the files are not a model this app can use. */
    internal fun probe(dir: File) { Loaded.open(dir).use { it.answer("how many calls today", emptyList()) } }

    /** Makes [version] active (already probed) and removes every other version. */
    internal suspend fun activate(version: String) = lock.withLock {
        prefs.edit().putString(KEY_ACTIVE, version).commit()
        loaded?.close(); loaded = null
        root.listFiles()?.filter { it.name != version }?.forEach { it.deleteRecursively() }
        _installedBytes.value = activeDir()?.let(::dirBytes) ?: 0L
    }

    suspend fun remove() = lock.withLock {
        prefs.edit().remove(KEY_ACTIVE).commit()
        loaded?.close(); loaded = null
        root.deleteRecursively()
        _installedBytes.value = 0L
    }

    private fun dirBytes(dir: File) = dir.listFiles()?.sumOf { it.length() } ?: 0L

    private class Loaded(
        val dir: File,
        private val env: OrtEnvironment,
        private val session: OrtSession,
        private val tokenizer: HeadsTokenizer,
        private val temperature: Double,
        private val threshold: Double,
        private val maxTokens: Int,
    ) : AutoCloseable {
        fun answer(text: String, names: List<String>): HeadsAnswer {
            val tokens = tokenizer.encode(text, maxTokens)
            val shape = longArrayOf(1, tokens.size.toLong())
            val ids = OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(tokens.size) { tokens[it].id.toLong() }), shape)
            val mask = OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(tokens.size) { 1L }), shape)
            try {
                session.run(mapOf("input_ids" to ids, "attention_mask" to mask), OUTPUTS).use { r ->
                    fun vec(name: String) = (r.get(name).get().value as Array<*>)[0] as FloatArray
                    @Suppress("UNCHECKED_CAST")
                    val tags = ((r.get("tags").get().value as Array<*>)[0] as Array<FloatArray>).map { row -> DoubleArray(row.size) { row[it].toDouble() } }
                    fun FloatArray.d() = DoubleArray(size) { this[it].toDouble() }
                    val out = HeadsGuardrails.Outputs(vec("intent").d(), vec("period").d(), vec("type").d(), tags)
                    val res = HeadsGuardrails.historyResult(text, out, tokens, names, temperature)
                    return HeadsAnswer(res, res.query != null && res.confidence >= threshold)
                }
            } finally { ids.close(); mask.close() }
        }

        override fun close() = session.close()

        companion object {
            fun open(dir: File): Loaded {
                val run = JSONObject(File(dir, RUN).readText())
                val labels = run.getJSONObject("labels")
                fun list(k: String) = labels.getJSONArray(k).let { a -> (0 until a.length()).map { a.getString(it) } }
                // The decoding maps these labels onto the app's query; a model with other labels is not for this app version.
                check(list("intent") == HeadsGuardrails.INTENTS && list("period") == HeadsGuardrails.PERIODS &&
                    list("type") == HeadsGuardrails.TYPES && list("tags") == HeadsGuardrails.TAGS) { "labels differ" }
                val maxTokens = run.optJSONObject("max_tokens")?.optInt("history_query", 64)?.takeIf { it in 8..512 } ?: 64
                val history = JSONObject(File(dir, CALIBRATION).readText()).getJSONObject("history")
                val temperature = history.getDouble("temperature").also { check(it > 0) }
                val threshold = history.getDouble("threshold").also { check(it in 0.0..1.0) }
                val tokenizer = HeadsTokenizer.fromJson(File(dir, TOKENIZER).readText())
                val env = OrtEnvironment.getEnvironment()
                val session = OrtSession.SessionOptions().use { opts ->
                    opts.setIntraOpNumThreads(2)
                    env.createSession(File(dir, MODEL).absolutePath, opts)
                }
                if (!session.outputNames.containsAll(OUTPUTS) || !session.inputNames.containsAll(setOf("input_ids", "attention_mask"))) {
                    session.close(); error("inputs or outputs differ")
                }
                return Loaded(dir, env, session, tokenizer, temperature, threshold, maxTokens)
            }
        }
    }

    companion object {
        const val MODEL = "model_int8.onnx"
        const val TOKENIZER = "tokenizer.json"
        const val RUN = "run.json"
        const val CALIBRATION = "calibration.json"
        private val OUTPUTS = setOf("intent", "period", "type", "tags")
        private const val KEY_ACTIVE = "active"
    }
}

/** The model's reading of a question; [confident] when it may replace "not understood". */
data class HeadsAnswer(val result: HeadsGuardrails.Result, val confident: Boolean)
