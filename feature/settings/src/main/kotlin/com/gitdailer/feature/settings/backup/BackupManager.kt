package com.gitdailer.feature.settings.backup

import android.content.Context
import android.net.Uri
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.data.local.FavoriteOrderRepository
import com.gitdailer.data.local.NotesRepository
import com.gitdailer.data.local.QuickResponsesRepository
import com.gitdailer.data.local.RemindersRepository
import com.gitdailer.data.local.RulesRepository
import com.gitdailer.data.local.SimPreferenceRepository
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.telecom.ReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class RestoreSummary(val rules: Int, val notes: Int, val reminders: Int, val simPreferences: Int)

/** Writes/reads backups to a user-chosen document (Storage Access Framework). No network. */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val settings: SettingsRepository,
    private val simPrefs: SimPreferenceRepository,
    private val favourites: FavoriteOrderRepository,
    private val notes: NotesRepository,
    private val rules: RulesRepository,
    private val reminders: RemindersRepository,
    private val quickResponses: QuickResponsesRepository,
    private val scheduler: ReminderScheduler,
) {
    suspend fun export(uri: Uri, includeNotes: Boolean, appVersion: String): Result<Unit> = withContext(io) {
        runCatching {
            val text = snapshot(includeNotes, appVersion)
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: error("cannot open file")
        }
    }

    /** The whole backup as JSON text (used for files, Android backup and Drive). */
    suspend fun snapshot(includeNotes: Boolean, appVersion: String): String = withContext(io) {
            val data = BackupData(
                appVersion = appVersion,
                createdAt = System.currentTimeMillis(),
                settings = settings.exportAll(),
                simPreferences = simPrefs.snapshot(),
                favouriteOrder = favourites.snapshot(),
                notes = if (includeNotes) notes.snapshot() else emptyList(),
                rules = rules.rulesNow(),
                reports = rules.reportsNow(),
                reminders = reminders.snapshot().filter { !it.done },
                quickResponses = quickResponses.snapshot(),
            )
            BackupCodec.encode(data)
    }

    /** Restore merges: existing rules/notes are kept, backup items are added; settings are overwritten. */
    suspend fun restore(uri: Uri): Result<RestoreSummary> = withContext(io) {
        runCatching {
            val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("cannot open file")
            restoreText(text)
        }
    }

    /** Restores from JSON text; same merge rules as [restore]. */
    suspend fun restoreText(text: String): RestoreSummary = withContext(io) {
            if (text.length > MAX_BYTES) throw BackupFormatException("file too large")
            val d = BackupCodec.decode(text)
            settings.importAll(d.settings)
            simPrefs.restore(d.simPreferences)
            if (d.favouriteOrder.isNotEmpty()) favourites.setOrder(d.favouriteOrder)
            notes.restore(d.notes)
            val existing = rules.rulesNow().map { Triple(it.match, it.pattern, it.action) }.toSet()
            val newRules = d.rules.filter { Triple(it.match, it.pattern, it.action) !in existing }
            newRules.forEach { rules.save(it) }
            d.reports.forEach { rules.report(it.number) }
            val future = d.reminders.filter { !it.done && it.dueAt > System.currentTimeMillis() }
            future.forEach { scheduler.add(it) }
            if (d.quickResponses.isNotEmpty()) quickResponses.replaceAll(d.quickResponses)
            RestoreSummary(newRules.size, d.notes.size, future.size, d.simPreferences.size)
    }

    private companion object { const val MAX_BYTES = 5 * 1024 * 1024 }
}
