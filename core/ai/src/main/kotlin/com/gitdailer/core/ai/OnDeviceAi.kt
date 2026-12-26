package com.gitdailer.core.ai

import android.content.Context
import android.net.Uri
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class AiEngineKind { GEMINI_NANO, LOCAL_MODEL }

/** What the phone can do right now. */
data class AiStatus(
    val enabled: Boolean = false,
    val nano: NanoState = NanoState.UNKNOWN,
    val localModelName: String? = null,
    val localModelBytes: Long = 0,
    val active: AiEngineKind? = null,
)

enum class NanoState { UNKNOWN, UNAVAILABLE, DOWNLOADABLE, DOWNLOADING, READY }

/**
 * Single entry point for generative features. Every feature has a rule-based path that works without
 * a model; [complete] returns null when AI is off, no engine is ready, or generation is too slow, so
 * callers simply keep their non-AI result. All inference runs on the phone.
 */
@Singleton
class OnDeviceAi @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val prefs = context.getSharedPreferences("on_device_ai", Context.MODE_PRIVATE)
    private val nano = GeminiNanoEngine()
    private val local = LocalModelEngine(context)
    private val lock = Mutex()
    private val background = CoroutineScope(SupervisorJob() + io)

    private val _status = MutableStateFlow(AiStatus(enabled = prefs.getBoolean(KEY_ENABLED, false)))
    val status: StateFlow<AiStatus> = _status.asStateFlow()

    val modelDir: File get() = File(context.filesDir, "models").apply { mkdirs() }

    suspend fun refresh(): AiStatus = withContext(io) {
        val nanoState = nano.state()
        val model = local.modelFile()
        val active = when {
            !prefs.getBoolean(KEY_ENABLED, false) -> null
            nanoState == NanoState.READY -> AiEngineKind.GEMINI_NANO
            model != null -> AiEngineKind.LOCAL_MODEL
            else -> null
        }
        AiStatus(prefs.getBoolean(KEY_ENABLED, false), nanoState, model?.name, model?.length() ?: 0, active).also {
            _status.value = it
            if (active == AiEngineKind.LOCAL_MODEL) background.launch { local.warmUp() }
        }
    }

    /** What the user chose with the AI switch; null while they have never touched it. */
    fun userChoice(): Boolean? = if (prefs.contains(KEY_ENABLED)) prefs.getBoolean(KEY_ENABLED, false) else null

    suspend fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        if (!on) local.release()
        refresh()
    }

    /** Asks AICore to fetch Gemini Nano (the OS downloads it; this app never touches the network). */
    suspend fun downloadNano() { nano.download { refresh() }; refresh() }

    /** Copies a user-picked .litertlm / .task model file into private storage. */
    suspend fun importModel(uri: Uri): Boolean = withContext(io) {
        val ok = local.import(uri)
        refresh()
        ok
    }

    fun localModelInstalled(): Boolean = local.modelFile() != null

    /** Moves an already verified model file into private storage (used by [ModelDownloader]). */
    suspend fun installVerifiedModel(file: File): Boolean = withContext(io) {
        val ok = local.installFile(file)
        refresh()
        ok
    }

    suspend fun removeModel() = withContext(io) { local.delete(); refresh() }

    /**
     * Runs [prompt] on the best ready engine. Returns null instead of throwing, and gives up after
     * [timeoutMs] so a slow phone never blocks the UI path that called it.
     */
    suspend fun complete(prompt: String, timeoutMs: Long = 8_000): String? = try {
        val s = if (_status.value.nano == NanoState.UNKNOWN) refresh() else _status.value
        when (s.active) {
            null -> null
            // The local engine guards itself: one request at a time, never cancelled mid-generation.
            AiEngineKind.LOCAL_MODEL -> local.generate(prompt, timeoutMs.coerceAtMost(MAX_WAIT_MS))
            AiEngineKind.GEMINI_NANO -> withContext(io) {
                // Busy with another request: answer null now (the caller keeps its plain result) instead of queueing.
                if (!lock.tryLock()) return@withContext null
                try { withTimeoutOrNull(timeoutMs) { runCatching { nano.generate(prompt) }.onFailure { AppLog.w("nano generation failed", it) }.getOrNull() } }
                finally { lock.unlock() }
            }
        }?.trim()?.takeIf { it.isNotEmpty() }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (t: Throwable) {
        // An AI failure never takes the app down: the caller shows its plain-code result.
        AppLog.w("on-device AI failed", t); null
    }

    private companion object {
        const val KEY_ENABLED = "enabled"
        /** The longest any screen waits for the model. */
        const val MAX_WAIT_MS = 20_000L
    }
}
