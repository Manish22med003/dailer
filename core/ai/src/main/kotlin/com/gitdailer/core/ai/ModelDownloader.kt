package com.gitdailer.core.ai

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.core.common.di.IoDispatcher
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** The one model Git Dailer downloads, pinned by size and SHA-256 so any mirror is safe to use. */
object ModelCatalog {
    const val FILE = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm"
    const val SIZE = 343_490_560L
    const val SHA256 = "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0"

    /** Tried in order; the next one is used automatically when a download fails or doesn't verify. */
    val SOURCES = listOf(
        // Hugging Face, pinned to a commit so the file can't change under us.
        "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/$FILE?download=true",
        // ModelScope mirror of the same repository (identical SHA-256).
        "https://modelscope.cn/models/litert-community/Qwen3-0.6B/resolve/master/$FILE",
    )
}

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    /** [total] is -1 until the server reports a size. */
    data class Downloading(val bytes: Long, val total: Long, val source: Int, val waitingForNetwork: Boolean = false) : ModelDownloadState
    data object Installing : ModelDownloadState
    data object Done : ModelDownloadState
    data object Failed : ModelDownloadState
}

/**
 * Downloads Git Dailer AI inside the app with Android's DownloadManager: it resumes after network
 * drops and reboots, shows the system progress notification, and keeps going when the app is closed.
 * When the file arrives it is checked (size + SHA-256), moved into private storage and AI is switched
 * on. Network access in Git Dailer exists for this download only.
 */
@Singleton
class ModelDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val ai: OnDeviceAi,
) {
    private val prefs = context.getSharedPreferences("model_download", Context.MODE_PRIVATE)
    private val dm: DownloadManager? get() = context.getSystemService(DownloadManager::class.java)
    private val _state = MutableStateFlow<ModelDownloadState>(ModelDownloadState.Idle)
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()
    private val lock = Mutex()
    private var poller: Job? = null

    private val downloadDir: File? get() = context.getExternalFilesDir("model_download")

    /** Picks up a download that was running when the app was last closed. Call from app start / screen open. */
    fun resume() {
        if (ai.localModelInstalled()) { clear(); _state.value = ModelDownloadState.Done.takeIf { _state.value == ModelDownloadState.Installing } ?: _state.value; return }
        if (prefs.getLong(KEY_ID, -1) >= 0) startPolling()
    }

    /** User said yes: download, verify, install, switch on. Safe to call twice. */
    fun start() {
        if (ai.localModelInstalled()) { _state.value = ModelDownloadState.Done; return }
        if (prefs.getLong(KEY_ID, -1) >= 0) { startPolling(); return }
        enqueue(0)
    }

    fun cancel() {
        prefs.getLong(KEY_ID, -1).takeIf { it >= 0 }?.let { runCatching { dm?.remove(it) } }
        clear()
        poller?.cancel()
        _state.value = ModelDownloadState.Idle
    }

    private fun enqueue(source: Int) {
        val url = ModelCatalog.SOURCES.getOrNull(source) ?: run { clear(); _state.value = ModelDownloadState.Failed; return }
        val manager = dm ?: run { _state.value = ModelDownloadState.Failed; return }
        downloadDir?.listFiles()?.forEach { it.delete() }
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(context.getString(R.string.ai_download_title))
            .setDescription(context.getString(R.string.ai_download_desc))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, "model_download", ModelCatalog.FILE)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
        val id = runCatching { manager.enqueue(request) }.onFailure { AppLog.w("model download enqueue", it) }.getOrNull()
            ?: run { _state.value = ModelDownloadState.Failed; return }
        prefs.edit().putLong(KEY_ID, id).putInt(KEY_SOURCE, source).apply()
        _state.value = ModelDownloadState.Downloading(0, ModelCatalog.SIZE, source)
        startPolling()
    }

    private fun startPolling() {
        if (poller?.isActive == true) return
        poller = scope.launch {
            while (isActive) {
                if (!check()) break
                delay(800)
            }
        }
    }

    /** Called by the poller and by DOWNLOAD_COMPLETE. Returns true while still downloading. */
    internal suspend fun check(): Boolean = lock.withLock {
        val id = prefs.getLong(KEY_ID, -1)
        if (id < 0) return@withLock false
        val source = prefs.getInt(KEY_SOURCE, 0)
        val row = withContext(io) {
            runCatching {
                dm?.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                    if (!c.moveToFirst()) null else Triple(
                        c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                        c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                        c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    ) to c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                }
            }.getOrNull()
        }
        if (row == null) { // removed from the system's list (user cancelled in the notification)
            clear(); _state.value = ModelDownloadState.Idle; return@withLock false
        }
        val (status, bytes, total) = row.first
        when (status) {
            DownloadManager.STATUS_SUCCESSFUL -> { install(id, source); false }
            DownloadManager.STATUS_FAILED -> {
                AppLog.w("model download failed from source $source, reason ${row.second}")
                runCatching { dm?.remove(id) }
                enqueue(source + 1)
                _state.value is ModelDownloadState.Downloading
            }
            else -> {
                val waiting = status == DownloadManager.STATUS_PAUSED
                _state.value = ModelDownloadState.Downloading(bytes.coerceAtLeast(0), if (total > 0) total else ModelCatalog.SIZE, source, waiting)
                true
            }
        }
    }

    private suspend fun install(id: Long, source: Int) {
        _state.value = ModelDownloadState.Installing
        val file = File(downloadDir, ModelCatalog.FILE)
        val ok = withContext(io) { file.length() == ModelCatalog.SIZE && sha256(file) == ModelCatalog.SHA256 }
        if (!ok) {
            AppLog.w("model from source $source didn't verify; trying next")
            runCatching { dm?.remove(id) }; file.delete()
            enqueue(source + 1)
            return
        }
        val installed = withContext(io) { ai.installVerifiedModel(file) }
        // DownloadManager keeps a record; removing it also deletes the (already moved) file.
        prefs.edit().remove(KEY_ID).remove(KEY_SOURCE).apply()
        runCatching { dm?.remove(id) }
        downloadDir?.listFiles()?.forEach { it.delete() }
        if (installed) {
            ai.setEnabled(true)
            _state.value = ModelDownloadState.Done
        } else _state.value = ModelDownloadState.Failed
    }

    private fun clear() { prefs.edit().remove(KEY_ID).remove(KEY_SOURCE).apply() }

    private companion object {
        const val KEY_ID = "id"
        const val KEY_SOURCE = "source"

        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered(1 shl 20).use { input ->
                val buf = ByteArray(1 shl 20)
                while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/** Finishes the install even when the app isn't open when the download completes. */
class ModelDownloadReceiver : BroadcastReceiver() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps { fun downloader(): ModelDownloader; @ApplicationScope fun scope(): CoroutineScope }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        val pending = goAsync()
        deps.scope().launch {
            try { deps.downloader().check() } finally { pending.finish() }
        }
    }
}
