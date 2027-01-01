package com.gitdailer.phone

import android.content.Context
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.core.common.observe
import com.gitdailer.data.local.KoveContract
import com.gitdailer.data.local.KoveReader
import com.gitdailer.data.preferences.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Kove contract v3, K5 "family mode across both apps": one setup in either app. Reads Kove's `family` row when the
 * app starts and whenever Kove says it changed; if Kove's is newer, its `enabled`, `family_number` and `scam_alert`
 * become ours (never `unknown_callers`). Tells Kove when ours changes. Nothing is written into Kove, nothing leaves
 * the phone, and nothing is read while "Share with Kove" is off.
 */
@Singleton
class KoveFamilySync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val kove: KoveReader,
    private val reminders: com.gitdailer.data.local.RemindersRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            settings.smart.map { it.shareWithKove }.distinctUntilChanged().collectLatest { share ->
                if (!share || !kove.installed()) return@collectLatest
                // Emits once now (the read at app start) and then on every change Kove notifies.
                context.contentResolver.observe(kove.familyUri, notifyForDescendants = false).collect { pull() }
            }
        }
        scope.launch {
            combine(
                settings.smart.map { listOf(it.familyMode, it.familyUnknown, it.familyContactNumber, it.familyScamAlert, it.shareWithKove) }.distinctUntilChanged(),
                settings.familyUpdatedAt,
            ) { family, at -> family to at }.distinctUntilChanged().drop(1).collect { RecentScamContactsProvider.notifyChanged(context) }
        }
        // Shared reminders: tell a reader of our `reminders` path when a reminder is added, done or removed.
        scope.launch { reminders.pending.distinctUntilChanged().drop(1).collect { RecentScamContactsProvider.notifyReminders(context) } }
    }

    private suspend fun pull() {
        try {
            val theirs = kove.family() ?: return
            if (KoveContract.koveFamilyWins(settings.familyUpdatedAtNow(), theirs)) {
                settings.applyKoveFamily(theirs.enabled, theirs.familyNumber, theirs.scamAlert, theirs.updatedAtMs)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w("kove family", e)
        }
    }
}
