package com.gitdailer.core.ai

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.PackageInfoCompat
import com.gitdailer.core.ai.heads.HeadsManifest
import com.gitdailer.core.ai.heads.HeadsModel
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    /** [total] is -1 until the size is known. */
    data class Downloading(val bytes: Long, val total: Long, val source: Int, val waitingForNetwork: Boolean = false) : ModelDownloadState
    data object Installing : ModelDownloadState
    data object Done : ModelDownloadState
    data object Failed : ModelDownloadState
}

/**
 * Downloads Git Dailer AI (the call-history model, ~20 MB) with Android's DownloadManager, from the files listed in
 * [HeadsManifest.URL]. Each file is checked (size + SHA-256), the new version is loaded and asked one question, and only
 * then does it replace the old one; on any error the old model stays. Once installed, a newer version listed in the
 * manifest is fetched in the background on Wi-Fi only (checked at most once a day, at app start), so the model can be
 * updated without a new app release. Network access in Git Dailer exists for this download only.
 */
@Singleton
class ModelDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val ai: OnDeviceAi,
    private val heads: HeadsModel,
) {
    private val prefs = context.getSharedPreferences("model_download", Context.MODE_PRIVATE)
    private val dm: DownloadManager? get() = context.getSystemService(DownloadManager::class.java)
    private val _state = MutableStateFlow<ModelDownloadState>(ModelDownloadState.Idle)
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()
    /** Size of the installed model; 0 when none. */
    val installedBytes: StateFlow<Long> get() = heads.installedBytes
    private val lock = Mutex()
    private var poller: Job? = null
    /** The manifest fetch that precedes a download; cancelled by [cancel] so a cancelled download can't start afterwards. */
    private var beginJob: Job? = null
    /** Bumped by [cancel]; a download that was being set up across a cancel is taken down again. */
    @Volatile private var generation = 0

    private val downloadDir: File? get() = context.getExternalFilesDir(DIR)

    fun installed(): Boolean = heads.installed()

    /** Picks up a download that was running when the app was last closed, and looks for a newer model once a day. */
    fun resume() {
        if (pendingIds().isNotEmpty()) { startPolling(); return }
        val now = System.currentTimeMillis()
        if (heads.installed() && now - prefs.getLong(KEY_LAST_CHECK, 0) > DAY_MS) {
            prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
            if (beginJob?.isActive != true) beginJob = scope.launch { begin(ModelDownloadNetwork.UPDATE) }
        }
    }

    /**
     * The download nobody tapped for (after sign-in). It looks and acts exactly like the one the user starts
     * (progress in Settings, Done, AI switched on when installed); the one difference is the network: Wi-Fi only
     * (owner, 27 Dec 2026). On mobile data it shows as waiting, with no question and no error.
     */
    fun startAuto() {
        if (pendingIds().isNotEmpty()) { startPolling(); return }
        if (heads.installed()) { _state.value = ModelDownloadState.Done; scope.launch { ai.setEnabled(true) }; return }
        if (beginJob?.isActive == true) return
        _state.value = ModelDownloadState.Downloading(0, -1, 0)
        beginJob = scope.launch { begin(ModelDownloadNetwork.AUTOMATIC) }
    }

    /** User said yes: download, verify, install, switch on. Safe to call twice. */
    fun start() {
        if (pendingIds().isNotEmpty()) {
            // A quiet Wi-Fi-only update is running: the user asked now, so start again on any network.
            if (prefs.getBoolean(KEY_BACKGROUND, false) && !heads.installed()) cancel()
            // The automatic download is held back for Wi-Fi and the user asks now: start it on any network. One
            // that is already running (on Wi-Fi) is left alone, so nothing downloaded is thrown away.
            else if (ModelDownloadNetwork.restartOnTap(prefs.getBoolean(KEY_WIFI_ONLY, false), pausedForWifi())) cancel()
            else { startPolling(); return }
        }
        if (heads.installed()) { _state.value = ModelDownloadState.Done; scope.launch { ai.setEnabled(true) }; return }
        if (beginJob?.isActive == true) {
            if (_state.value is ModelDownloadState.Downloading) return // already fetching the manifest for the user
            beginJob?.cancel() // a quiet update check: the user asked now
        }
        _state.value = ModelDownloadState.Downloading(0, -1, 0)
        beginJob = scope.launch { begin(ModelDownloadNetwork.USER) }
    }

    fun cancel() {
        generation++
        beginJob?.cancel()
        pendingIds().forEach { runCatching { dm?.remove(it) } }
        downloadDir?.deleteRecursively()
        clear()
        poller?.cancel()
        _state.value = ModelDownloadState.Idle
    }

    /** Deletes the installed model and anything half-downloaded. */
    fun remove() {
        cancel()
        scope.launch { heads.remove() }
    }

    private suspend fun begin(mode: ModelDownloadNetwork.Mode) = lock.withLock {
        val background = mode.quiet
        val started = generation
        val manifest = withContext(io) { fetchManifest() }
        kotlin.coroutines.coroutineContext.ensureActive() // cancelled while the manifest was on its way
        val (code, name) = appVersion()
        when {
            manifest == null || !manifest.supportsApp(code, name) -> {
                if (manifest != null) AppLog.w("model ${manifest.version} needs a newer app")
                if (!background) _state.value = ModelDownloadState.Failed
            }
            !manifest.isNewerThan(heads.activeVersion()) -> if (!background) _state.value = ModelDownloadState.Done
            // A version that already failed to install is not fetched again by itself; the user can still ask for it.
            background && prefs.getString(KEY_REJECTED, null) == manifest.version -> Unit
            else -> enqueue(manifest, mode, started)
        }
    }

    private fun fetchManifest(): HeadsManifest? = runCatching {
        val c = URL(HeadsManifest.URL).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 15_000; c.instanceFollowRedirects = true
        try {
            if (c.responseCode != 200) return null
            val bytes = c.inputStream.use { it.readNBytesCompat(MAX_MANIFEST) }
            HeadsManifest.parse(bytes.toString(Charsets.UTF_8))
        } finally { c.disconnect() }
    }.onFailure { AppLog.w("model manifest", it) }.getOrNull()

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192)
        while (out.size() < max) { val n = read(buf); if (n < 0) break; out.write(buf, 0, n) }
        return out.toByteArray()
    }

    private fun appVersion(): Pair<Long, String> = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        PackageInfoCompat.getLongVersionCode(info) to (info.versionName ?: "0")
    }.getOrDefault(0L to "0")

    /** True when a queued file is held back because the phone is not on Wi-Fi. */
    private fun pausedForWifi(): Boolean = runCatching {
        dm?.query(DownloadManager.Query().setFilterById(*pendingIds().toLongArray()))?.use { c ->
            var held = false
            while (c.moveToNext()) {
                if (c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_PAUSED &&
                    c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)) == DownloadManager.PAUSED_QUEUED_FOR_WIFI) held = true
            }
            held
        }
    }.getOrNull() == true

    private fun enqueue(manifest: HeadsManifest, mode: ModelDownloadNetwork.Mode, started: Int) {
        val background = mode.quiet
        val manager = dm ?: run { if (!background) _state.value = ModelDownloadState.Failed; return }
        pendingIds().forEach { runCatching { manager.remove(it) } }
        downloadDir?.deleteRecursively()
        val ids = mutableListOf<Long>()
        for (f in manifest.files) {
            val id = runCatching {
                manager.enqueue(
                    DownloadManager.Request(Uri.parse(f.url))
                        .setTitle(context.getString(R.string.ai_download_title))
                        .setDescription(context.getString(R.string.ai_download_desc))
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                        .setDestinationInExternalFilesDir(context, DIR, "${manifest.version}/${f.name}")
                        // Downloads nobody tapped for wait for Wi-Fi; one the user asks for goes on any network.
                        .setAllowedOverMetered(ModelDownloadNetwork.allowedOverMetered(mode))
                        .setAllowedOverRoaming(false),
                )
            }.onFailure { AppLog.w("model download enqueue", it) }.getOrNull()
            if (id == null) {
                ids.forEach { runCatching { manager.remove(it) } }
                if (!background) _state.value = ModelDownloadState.Failed
                return
            }
            ids += id
        }
        prefs.edit().putString(KEY_IDS, ids.joinToString(",")).putString(KEY_MANIFEST, manifest.toJson()).putBoolean(KEY_BACKGROUND, background).putBoolean(KEY_WIFI_ONLY, mode.wifiOnly).apply()
        if (started != generation) { // cancelled while the downloads were being queued
            ids.forEach { runCatching { manager.remove(it) } }
            clear()
            return
        }
        if (!background) _state.value = ModelDownloadState.Downloading(0, manifest.files.sumOf { it.size }, 0)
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

    private fun pendingIds(): List<Long> = prefs.getString(KEY_IDS, null)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()

    /** Called by the poller and by DOWNLOAD_COMPLETE. Returns true while still downloading. */
    internal suspend fun check(): Boolean = lock.withLock {
        val ids = pendingIds()
        if (ids.isEmpty()) return@withLock false
        val manifest = prefs.getString(KEY_MANIFEST, null)?.let(HeadsManifest::parse) ?: run { fail(ids); return@withLock false }
        val background = prefs.getBoolean(KEY_BACKGROUND, false)
        val rows = withContext(io) {
            runCatching {
                dm?.query(DownloadManager.Query().setFilterById(*ids.toLongArray()))?.use { c ->
                    buildList {
                        while (c.moveToNext()) add(Triple(
                            c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                            c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
                        ))
                    }
                }
            }.getOrNull()
        }
        if (rows == null || rows.size < ids.size) { // removed from the system's list (user cancelled in the notification)
            ids.forEach { runCatching { dm?.remove(it) } }
            clear(); if (!background) _state.value = ModelDownloadState.Idle; return@withLock false
        }
        when {
            rows.any { it.first == DownloadManager.STATUS_FAILED } -> {
                AppLog.w("model download failed, reason ${rows.first { it.first == DownloadManager.STATUS_FAILED }.third}")
                fail(ids); false
            }
            rows.all { it.first == DownloadManager.STATUS_SUCCESSFUL } -> { install(manifest, ids, background); false }
            else -> {
                // A quiet update may wait for Wi-Fi for days: nobody watches it, and DOWNLOAD_COMPLETE finishes the install.
                if (background) return@withLock false
                val waiting = rows.any { it.first == DownloadManager.STATUS_PAUSED }
                _state.value = ModelDownloadState.Downloading(rows.sumOf { it.second.coerceAtLeast(0) }, manifest.files.sumOf { it.size }, 0, waiting)
                true
            }
        }
    }

    private suspend fun install(manifest: HeadsManifest, ids: List<Long>, background: Boolean) {
        if (!background) _state.value = ModelDownloadState.Installing
        val staged = File(downloadDir, manifest.version)
        val target = File(heads.root, manifest.version)
        val ok = withContext(io) {
            runCatching {
                check(manifest.files.all { HeadsManifest.verify(File(staged, it.name), it) }) { "a file did not verify" }
                val tmp = File(heads.root, ".${manifest.version}.tmp").apply { deleteRecursively(); mkdirs() }
                manifest.files.forEach { File(staged, it.name).copyTo(File(tmp, it.name), overwrite = true) }
                check(manifest.files.all { HeadsManifest.verify(File(tmp, it.name), it) }) { "copy did not verify" }
                heads.probe(tmp)
                if (target.exists() && heads.activeVersion() != manifest.version) target.deleteRecursively()
                check(target.exists() || tmp.renameTo(target)) { "rename failed" }
                true
            }.onFailure { AppLog.w("model ${manifest.version} not installed; keeping the old one", it) }.getOrDefault(false)
                .also { File(heads.root, ".${manifest.version}.tmp").deleteRecursively() }
        }
        ids.forEach { runCatching { dm?.remove(it) } }
        downloadDir?.deleteRecursively()
        clear()
        if (ok) prefs.edit().remove(KEY_REJECTED).apply() else prefs.edit().putString(KEY_REJECTED, manifest.version).apply()
        if (ok) {
            heads.activate(manifest.version)
            if (!background) { ai.setEnabled(true); _state.value = ModelDownloadState.Done }
        } else if (!background) _state.value = ModelDownloadState.Failed
    }

    private fun fail(ids: List<Long>) {
        val background = prefs.getBoolean(KEY_BACKGROUND, false)
        ids.forEach { runCatching { dm?.remove(it) } }
        downloadDir?.deleteRecursively()
        clear()
        if (!background) _state.value = ModelDownloadState.Failed
    }

    private fun clear() { prefs.edit().remove(KEY_IDS).remove(KEY_MANIFEST).remove(KEY_BACKGROUND).remove(KEY_WIFI_ONLY).apply() }

    private fun HeadsManifest.toJson(): String = org.json.JSONObject().apply {
        put("version", version)
        put("min_app_version", minAppVersion ?: org.json.JSONObject.NULL)
        put("files", org.json.JSONArray().apply {
            files.forEach { put(org.json.JSONObject().put("name", it.name).put("url", it.url).put("size", it.size).put("sha256", it.sha256)) }
        })
    }.toString()

    private companion object {
        const val DIR = "model_download"
        const val KEY_IDS = "ids"
        const val KEY_MANIFEST = "manifest"
        const val KEY_BACKGROUND = "background"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_LAST_CHECK = "last_check"
        const val KEY_REJECTED = "rejected"
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val MAX_MANIFEST = 64 * 1024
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

/** The three kinds of model download: who started it decides what is shown and which network it may use. */
object ModelDownloadNetwork {
    /** [quiet]: nothing is shown and the AI switch is left alone. [wifiOnly]: never on mobile data. */
    data class Mode(val quiet: Boolean, val wifiOnly: Boolean)

    /** The user tapped: shown, any network. */
    val USER = Mode(quiet = false, wifiOnly = false)
    /** Starts by itself after sign-in: shown and finished exactly like [USER], but waits for Wi-Fi. */
    val AUTOMATIC = Mode(quiet = false, wifiOnly = true)
    /** A newer model for a phone that already has one: unseen, Wi-Fi only. */
    val UPDATE = Mode(quiet = true, wifiOnly = true)

    fun allowedOverMetered(mode: Mode): Boolean = !mode.wifiOnly

    /**
     * The user taps Download while a download is queued: start again on any network only when the queued one is
     * Wi-Fi-only AND held back for Wi-Fi right now. Otherwise it keeps running and keeps what it has downloaded.
     */
    fun restartOnTap(wifiOnly: Boolean, pausedForWifi: Boolean): Boolean = wifiOnly && pausedForWifi
}
