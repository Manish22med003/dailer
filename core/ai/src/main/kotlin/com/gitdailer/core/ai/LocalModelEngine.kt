package com.gitdailer.core.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.gitdailer.core.common.AppLog
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * A small open model (Git Dailer AI = Qwen3 0.6B, 343 MB) downloaded in the app or imported by the
 * user, run with LiteRT-LM on the CPU.
 *
 * Crash-proof by design (1.2.0 crashed in `liblitertlm_jni.so` on the async callback thread):
 *  - Only the synchronous `sendMessage` API is used, so no native callback thread exists to race or to
 *    call into renamed (R8) Java methods.
 *  - Every engine operation (load, generate, close) runs on ONE worker thread, so the engine is never
 *    closed while it is generating, and only one request runs at a time.
 *  - A request that arrives while another is running gets null at once (the caller shows its plain result).
 *  - The caller waits up to its timeout; the generation itself is never cancelled mid-way.
 *  - The engine is closed after 60 s idle, on the same worker thread.
 */
internal class LocalModelEngine(private val context: Context) {
    private val prefs = context.getSharedPreferences("on_device_ai", Context.MODE_PRIVATE)
    private val dir: File get() = File(context.filesDir, "models").apply { mkdirs() }
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "ai-engine").apply { isDaemon = true } }
    private val dispatcher = worker.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val busy = java.util.concurrent.atomic.AtomicBoolean(false)
    // Touched only on the worker thread.
    private var engine: Engine? = null
    private var idleClose: Job? = null

    fun modelFile(): File? = dir.listFiles()?.firstOrNull { it.isFile && it.extension in EXTENSIONS }

    fun import(uri: Uri): Boolean {
        val resolver = context.contentResolver
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: "model.litertlm"
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in EXTENSIONS) return false
        release()
        val tmp = File(dir, "import.part")
        return try {
            resolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it, 256 * 1024) } } ?: return false
            dir.listFiles()?.filter { it != tmp }?.forEach { it.delete() }
            tmp.renameTo(File(dir, name.replace(Regex("[^A-Za-z0-9._-]"), "_")))
        } catch (e: Exception) {
            AppLog.w("model import failed", e); tmp.delete(); false
        }
    }

    /** Copies [src] into the model folder atomically (temp file + rename), replacing any old model. */
    fun installFile(src: File): Boolean {
        release()
        val tmp = File(dir, "import.part")
        return try {
            if (!src.renameTo(tmp)) src.inputStream().use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 20) } }
            dir.listFiles()?.filter { it != tmp }?.forEach { it.delete() }
            tmp.renameTo(File(dir, src.name))
        } catch (e: Exception) {
            AppLog.w("model install failed", e); tmp.delete(); false
        }
    }

    fun delete() { release(); dir.listFiles()?.forEach { it.delete() } }

    /** Closes the engine (waits for a running generation to finish first). Never call from the worker thread. */
    fun release() {
        runCatching { worker.submit { closeNow() }.get() }.onFailure { AppLog.w("model release", it) }
    }

    /** Loads the model now so the first real request doesn't pay the multi-second load. */
    fun warmUp() {
        scope.launch { runCatching { load() }.onFailure { AppLog.w("model warm-up failed", it) }; scheduleIdleClose() }
    }

    private fun closeNow() {
        idleClose?.cancel(); idleClose = null
        runCatching { engine?.close() }.onFailure { AppLog.w("model close", it) }
        engine = null
    }

    private fun scheduleIdleClose() {
        idleClose?.cancel()
        idleClose = scope.launch { delay(IDLE_CLOSE_MS); closeNow() }
    }

    private fun load(): Engine? {
        engine?.let { return it }
        val file = modelFile() ?: return null
        // CPU only: the GPU delegate is the least stable part on mid-range phones.
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        return Engine(EngineConfig(file.path, Backend.CPU(threadCount = threads), maxNumTokens = MAX_TOKENS, cacheDir = context.cacheDir.path))
            .also { it.initialize(); engine = it }
    }

    /**
     * Answers [prompt], or null when the model is missing, busy with another request, fails, or takes
     * longer than [timeoutMs] (the generation then finishes in the background and is thrown away).
     */
    suspend fun generate(prompt: String, timeoutMs: Long, maxChars: Int = 1_500): String? {
        if (modelFile() == null) return null
        if (!busy.compareAndSet(false, true)) return null
        val job = scope.async {
            try {
                idleClose?.cancel()
                val e = load() ?: return@async null
                // A fresh conversation per request, closed only after sendMessage has returned.
                // "/no_think" turns off Qwen3's reasoning mode (ignored by other models).
                val reply = e.createConversation(ConversationConfig(samplerConfig = SamplerConfig(1, 1.0, 0.0, 0))).use { conv ->
                    conv.sendMessage("$prompt /no_think").contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                }
                stripReasoning(reply).take(maxChars)
            } catch (t: Throwable) {
                AppLog.w("local generation failed", t); null
            } finally {
                busy.set(false)
                scheduleIdleClose()
            }
        }
        // Waiting is cancellable; the job is not cancelled with it (it runs in this engine's own scope).
        return withTimeoutOrNull(timeoutMs) { job.await() }
    }

    companion object {
        private const val IDLE_CLOSE_MS = 60_000L
        /** Prompt + answer budget; our prompts are short, and a smaller cache loads and runs faster. */
        private const val MAX_TOKENS = 1_280
        private val EXTENSIONS = setOf("litertlm", "task")
        private val THINK = Regex("(?s)<think>.*?(</think>|$)")
        fun stripReasoning(text: String): String = text.replace(THINK, "").trim()
    }
}
