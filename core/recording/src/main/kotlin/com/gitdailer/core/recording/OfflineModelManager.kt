package com.gitdailer.core.recording

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.gitdailer.core.common.AppLog
import com.gitdailer.domain.memory.OfflineModel
import com.gitdailer.domain.memory.OfflineModelCatalog
import com.gitdailer.domain.memory.SafeUnzip
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ModelState {
    data object NotInstalled : ModelState
    data class Downloading(val bytes: Long, val total: Long, val waitingForNetwork: Boolean) : ModelState
    data object Installing : ModelState
    data object Installed : ModelState
    /** Download failed or the file didn't match its pinned size and SHA-256. */
    data object Failed : ModelState
}

/**
 * Offline speech models: downloaded only when the user asks, through Android's DownloadManager (resumes
 * after network drops and reboots, shows the system notification), then checked against the pinned size
 * and SHA-256, unpacked with path checks into private no-backup storage, and the zip deleted. Only model
 * files are downloaded; audio never leaves the phone.
 */
@Singleton
class OfflineModelManager @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs = context.getSharedPreferences("asr_models", Context.MODE_PRIVATE)
    private val dm: DownloadManager? get() = context.getSystemService(DownloadManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var poller: Job? = null

    private val root: File get() = File(context.noBackupFilesDir, "asr").apply { mkdirs() }
    private val downloadDir: File? get() = context.getExternalFilesDir("asr_download")

    private val _states = MutableStateFlow(OfflineModelCatalog.MODELS.associate { it.id to initial(it) })
    val states: StateFlow<Map<String, ModelState>> = _states.asStateFlow()

    init { if (OfflineModelCatalog.MODELS.any { downloadId(it.id) >= 0 }) startPolling() }

    private fun initial(m: OfflineModel): ModelState = when {
        isInstalled(m.id) -> ModelState.Installed
        downloadId(m.id) >= 0 -> ModelState.Downloading(0, m.zipBytes, false)
        else -> ModelState.NotInstalled
    }

    fun dir(id: String) = File(root, id)
    fun isInstalled(id: String): Boolean = File(dir(id), MARKER).isFile
    fun installed(): Set<String> = OfflineModelCatalog.MODELS.map { it.id }.filter(::isInstalled).toSet()
    fun usageBytes(): Long = root.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun download(id: String) {
        val m = OfflineModelCatalog.byId(id) ?: return
        if (isInstalled(id) || downloadId(id) >= 0) return
        val manager = dm ?: return set(id, ModelState.Failed)
        File(downloadDir, "$id.zip").delete()
        val req = DownloadManager.Request(Uri.parse(m.url))
            .setTitle(context.getString(R.string.rec_model_download_title))
            .setDescription(m.label)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, "asr_download", "$id.zip")
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
        val dlId = runCatching { manager.enqueue(req) }.onFailure { AppLog.w("asr model enqueue", it) }.getOrNull() ?: return set(id, ModelState.Failed)
        prefs.edit().putLong(key(id), dlId).apply()
        set(id, ModelState.Downloading(0, m.zipBytes, false))
        startPolling()
    }

    fun cancel(id: String) {
        downloadId(id).takeIf { it >= 0 }?.let { runCatching { dm?.remove(it) } }
        prefs.edit().remove(key(id)).apply()
        File(downloadDir, "$id.zip").delete()
        set(id, if (isInstalled(id)) ModelState.Installed else ModelState.NotInstalled)
    }

    fun delete(id: String) {
        cancel(id)
        dir(id).deleteRecursively()
        set(id, ModelState.NotInstalled)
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

    /** Returns true while any model is still downloading. */
    private suspend fun check(): Boolean = lock.withLock {
        var active = false
        for (m in OfflineModelCatalog.MODELS) {
            val id = downloadId(m.id).takeIf { it >= 0 } ?: continue
            val row = runCatching {
                dm?.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                    if (!c.moveToFirst()) null else listOf(
                        c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                        c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                        c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    )
                }
            }.getOrNull()
            if (row == null) { prefs.edit().remove(key(m.id)).apply(); set(m.id, ModelState.Failed); continue }
            when (row[0].toInt()) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    prefs.edit().remove(key(m.id)).apply()
                    set(m.id, ModelState.Installing)
                    val ok = runCatching { install(m, File(downloadDir, "${m.id}.zip")) }.onFailure { AppLog.w("asr model install", it) }.getOrDefault(false)
                    runCatching { dm?.remove(id) }
                    File(downloadDir, "${m.id}.zip").delete()
                    set(m.id, if (ok) ModelState.Installed else ModelState.Failed)
                }
                DownloadManager.STATUS_FAILED -> {
                    prefs.edit().remove(key(m.id)).apply(); runCatching { dm?.remove(id) }
                    set(m.id, ModelState.Failed)
                }
                else -> {
                    active = true
                    set(m.id, ModelState.Downloading(row[1].coerceAtLeast(0), if (row[2] > 0) row[2] else m.zipBytes,
                        waitingForNetwork = row[0].toInt() == DownloadManager.STATUS_PAUSED))
                }
            }
        }
        active
    }

    /** Verifies size and SHA-256, unpacks into a temp folder, then swaps it in. */
    internal fun install(m: OfflineModel, zip: File): Boolean {
        if (!zip.isFile || zip.length() != m.zipBytes) return false
        if (sha256(zip) != m.sha256) return false
        if (root.usableSpace < m.unpackedBytes + 50_000_000L) return false
        val tmp = File(root, "${m.id}.tmp").apply { deleteRecursively(); mkdirs() }
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                val out = SafeUnzip.target(tmp, e.name, m.folder)
                if (out == null) { zin.closeEntry(); continue }
                if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { zin.copyTo(it) } }
                zin.closeEntry()
            }
        }
        if (!File(tmp, "am/final.mdl").isFile) { tmp.deleteRecursively(); return false }
        File(tmp, MARKER).writeText(m.sha256)
        val target = dir(m.id)
        target.deleteRecursively()
        if (!tmp.renameTo(target)) { tmp.deleteRecursively(); return false }
        return true
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().buffered().use { i -> val buf = ByteArray(1 shl 16); while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun set(id: String, s: ModelState) = _states.update { it + (id to s) }
    private fun key(id: String) = "dl_$id"
    private fun downloadId(id: String) = prefs.getLong(key(id), -1)

    companion object { const val MARKER = ".installed" }
}
