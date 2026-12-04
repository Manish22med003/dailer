package com.gitdailer.core.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.gitdailer.core.common.AppLog
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File

/**
 * A small open model (Git Dailer AI = Qwen3 0.6B, 343 MB) downloaded in the app or imported by the
 * user, run with LiteRT-LM on the CPU. Loaded lazily and released when AI is turned off.
 */
internal class LocalModelEngine(private val context: Context) {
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

    @Synchronized
    fun generate(prompt: String): String? {
        val file = modelFile() ?: return null
        val e = engine ?: Engine(EngineConfig(file.path, Backend.CPU(), cacheDir = context.cacheDir.path)).also { it.initialize(); engine = it }
        return e.createConversation().use { conv ->
            // "/no_think" turns off Qwen3's reasoning mode (ignored by other models); any stray reasoning is stripped.
            val out = conv.sendMessage("$prompt /no_think").contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
            stripReasoning(out)
        }
    }

    companion object {
        private val EXTENSIONS = setOf("litertlm", "task")
        private val THINK = Regex("(?s)<think>.*?(</think>|$)")
        fun stripReasoning(text: String): String = text.replace(THINK, "").trim()
    }
}
