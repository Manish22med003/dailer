package com.gitdailer.feature.settings.backup

import android.content.Context
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.data.preferences.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android's own backup to the user's Google account ("Backup by Google One"). The app needs no
 * network for this: we keep one JSON snapshot in files/google_backup/, the system uploads it
 * (end-to-end encrypted with the screen lock; see res/xml/data_extraction_rules.xml) and puts it
 * back when the app is installed on a new phone or reinstalled.
 *
 * The database itself is excluded: its sensitive fields are sealed with a Keystore key that never
 * leaves the device, so a copied database would be unreadable. The snapshot carries the content.
 *
 * Restore detection: a marker lives in noBackupFilesDir, which Android never backs up. A snapshot
 * present without the marker therefore came from a restore and is imported once.
 */
@Singleton
class GoogleAutoBackup @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val backup: BackupManager,
    private val settings: SettingsRepository,
) {
    private val dir get() = File(context.filesDir, DIR)
    private val snapshotFile get() = File(dir, FILE)
    private val marker get() = File(context.noBackupFilesDir, MARKER)
    private val lock = Mutex()

    /** Call once at app start: imports a restored snapshot, then refreshes ours. */
    fun onAppStart(appVersion: String) {
        scope.launch {
            lock.withLock {
                if (!marker.exists()) {
                    if (snapshotFile.exists()) {
                        runCatching { backup.restoreText(snapshotFile.readText()) }
                            .onSuccess { AppLog.i("restored from Android backup: $it") }
                            .onFailure { AppLog.w("android backup restore failed", it) }
                    }
                    runCatching { marker.createNewFile() }
                }
            }
            refresh(appVersion)
        }
    }

    /** Rewrites the snapshot (or deletes it when the user turned Google backup off). */
    fun refresh(appVersion: String) {
        scope.launch {
            lock.withLock {
                if (!marker.exists()) return@withLock // never overwrite a snapshot that hasn't been imported yet
                val on = runCatching { settings.behaviourNow().googleBackup }.getOrDefault(false)
                if (!on) { snapshotFile.delete(); return@withLock }
                runCatching {
                    val text = backup.snapshot(includeNotes = true, appVersion = appVersion)
                    dir.mkdirs()
                    val tmp = File(dir, "$FILE.tmp")
                    tmp.writeText(text)
                    if (!tmp.renameTo(snapshotFile)) { snapshotFile.delete(); tmp.renameTo(snapshotFile) }
                    android.app.backup.BackupManager(context).dataChanged()
                }.onFailure { AppLog.w("android backup snapshot failed", it) }
            }
        }
    }

    fun lastSnapshotAt(): Long? = snapshotFile.takeIf { it.exists() }?.lastModified()

    companion object {
        const val DIR = "google_backup"
        const val FILE = "snapshot.json"
        private const val MARKER = "google_backup_seen"
    }
}
