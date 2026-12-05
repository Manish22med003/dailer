package com.gitdailer.core.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.gitdailer.core.common.AppLog
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.flow.takeWhile
import java.io.File

/**
 * A small open model (Git Dailer AI = Qwen3 0.6B, 343 MB) downloaded in the app or imported by the
 * user, run with LiteRT-LM on the GPU when possible, else the CPU. Warmed up ahead of use and released when AI is turned off.
 */
internal class LocalModelEngine(private val context: Context) {
    private val prefs = context.getSharedPreferences("on_device_ai", Context.MODE_PRIVATE)
    private val dir: File get() = File(context.filesDir, "models").apply { mkdirs() }
    private var engine: Engine? = null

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

    @Synchronized
    fun release() { runCatching { engine?.close() }; engine = null }

    /** Loads the model now so the first real request doesn't pay the multi-second load. */
    @Synchronized
    fun warmUp() { runCatching { load() }.onFailure { AppLog.w("model warm-up failed", it) } }

    @Synchronized
    private fun load(): Engine? {
        engine?.let { return it }
        val file = modelFile() ?: return null
        // The GPU is several times faster where it works; fall back to the CPU on phones where it doesn't.
        // The flag is cleared before trying and set again only on success, so a native crash in a GPU
        // driver costs one attempt, never a crash loop.
        if (prefs.getBoolean(KEY_GPU_OK, true)) {
            prefs.edit().putBoolean(KEY_GPU_OK, false).commit()
            runCatching { Engine(config(file, Backend.GPU())).also { it.initialize() } }
                .onSuccess { prefs.edit().putBoolean(KEY_GPU_OK, true).apply(); engine = it; return it }
                .onFailure { AppLog.w("gpu backend unavailable, using cpu", it) }
        }
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        return Engine(config(file, Backend.CPU(threadCount = threads))).also { it.initialize(); engine = it }
    }

    private fun config(file: File, backend: Backend) =
        EngineConfig(file.path, backend, maxNumTokens = MAX_TOKENS, cacheDir = context.cacheDir.path)

    /** Streams the answer and stops after [maxChars], so a rambling model can't hold the user up. */
    suspend fun generate(prompt: String, maxChars: Int = 1_500): String? {
        val e = load() ?: return null
        val out = StringBuilder()
        e.createConversation().use { conv ->
            // "/no_think" turns off Qwen3's reasoning mode (ignored by other models); any stray reasoning is stripped.
            conv.sendMessageAsync(Contents.of(Content.Text("$prompt /no_think")))
                .takeWhile { out.length < maxChars }
                .collect { m -> m.contents.contents.filterIsInstance<Content.Text>().forEach { out.append(it.text) } }
        }
        return stripReasoning(out.toString())
    }

    companion object {
        private const val KEY_GPU_OK = "gpu_ok"
        /** Prompt + answer budget; our prompts are short, and a smaller cache loads and runs faster. */
        private const val MAX_TOKENS = 1_280
        private val EXTENSIONS = setOf("litertlm", "task")
        private val THINK = Regex("(?s)<think>.*?(</think>|$)")
        fun stripReasoning(text: String): String = text.replace(THINK, "").trim()
    }
}
