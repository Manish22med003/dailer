package com.gitdailer.phone

import android.app.Application
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.CrashJournal
import com.gitdailer.telecom.CallNotifications
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltAndroidApp
class GitDailerApp : Application() {
    @Inject lateinit var notifications: CallNotifications
    @Inject lateinit var modelDownloader: com.gitdailer.core.ai.ModelDownloader
    @Inject lateinit var dailyCheck: com.gitdailer.telecom.DailyCheck
    @Inject lateinit var googleBackup: com.gitdailer.feature.settings.backup.GoogleAutoBackup
    @Inject lateinit var memoryScheduler: com.gitdailer.feature.memory.pipeline.MemoryScheduler
    @Inject lateinit var callIsland: CallIsland
    @Inject lateinit var callRecorder: CallAutoRecorder
    @Inject lateinit var settings: com.gitdailer.data.preferences.SettingsRepository
    @Inject lateinit var koveFamily: KoveFamilySync
    @Inject lateinit var daysieSync: DaysieSync
    @Inject @com.gitdailer.core.common.di.ApplicationScope lateinit var appScope: kotlinx.coroutines.CoroutineScope

    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        // Channels must exist before Telecom can bind the InCallService and post the first call.
        runCatching { notifications.ensureChannels() }.onFailure { AppLog.w("channels", it) }
        // Keeps tracking a Git Dailer AI download that was running when the app was closed.
        runCatching { modelDownloader.resume() }
        // Birthday reminders and temporary-contact cleanup, once a day.
        runCatching { dailyCheck.schedule() }
        // Imports a snapshot Android restored from the user's Google account, then refreshes ours.
        runCatching { googleBackup.onAppStart(BuildConfig.VERSION_NAME) }.onFailure { AppLog.w("google backup", it) }
        // Conversations: daily retention and recorder-folder import, plus one run now (in the background) that
        // recovers a recording interrupted by a crash or reboot and resumes unfinished transcription.
        // Floating call pill over other apps while a call is live (only with the user's overlay permission).
        runCatching { callIsland.start(this) }.onFailure { AppLog.w("call pill", it) }
        // Personal call recording (only in builds with the recording service, and only once the user turns it on).
        runCatching { callRecorder.start() }.onFailure { AppLog.w("call recording", it) }
        runCatching { memoryScheduler.scheduleMaintenance(); memoryScheduler.runMaintenanceNow() }.onFailure { AppLog.w("memory work", it) }
        // 1.3: shared spam list once a day; uploads only when the user switched sharing / web copy on. A switch change runs it soon.
        runCatching {
            com.gitdailer.feature.assistant.CloudSyncWorker.schedule(this)
            appScope.launch {
                settings.smart.map { Triple(it.shareSpam, it.webSync, it.sharedSpamDownload) }.distinctUntilChanged().drop(1)
                    .collect { com.gitdailer.feature.assistant.CloudSyncWorker.runSoon(this@GitDailerApp) }
            }
        }.onFailure { AppLog.w("cloud sync", it) }
        // 1.6: family mode set up once for Git Dailer and Kove (contract v3); reads Kove's row now and when it changes.
        runCatching { koveFamily.start() }.onFailure { AppLog.w("kove family", it) }
        // Daysie link v1: re-check the assistant's automatic status when Daysie (the calendar) says today's status changed.
        runCatching { daysieSync.start() }.onFailure { AppLog.w("daysie", it) }
        // 1.4: the birthday / anniversary wish look-ahead (does nothing unless the call assistant is on).
        runCatching { com.gitdailer.feature.assistant.WishPlannerWorker.schedule(this) }.onFailure { AppLog.w("wish planner", it) }
    }

    /** Records the crash (scrubbed) into the local journal, then defers to the platform handler. */
    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { CrashJournal.record("FATAL", "uncaught on ${thread.name}", error) }
            previous?.uncaughtException(thread, error)
        }
    }
}
