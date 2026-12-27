package com.gitdailer.phone

import android.app.Application
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.CrashJournal
import com.gitdailer.telecom.CallNotifications
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltAndroidApp
class GitDailerApp : Application() {
    @Inject lateinit var notifications: CallNotifications
    @Inject lateinit var modelDownloader: com.gitdailer.core.ai.ModelDownloader
    @Inject lateinit var onDeviceAi: com.gitdailer.core.ai.OnDeviceAi
    @Inject lateinit var accountProvider: com.gitdailer.core.common.AccountProvider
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
        runCatching { sendDiagnostics() }
        // Channels must exist before Telecom can bind the InCallService and post the first call.
        runCatching { notifications.ensureChannels() }.onFailure { AppLog.w("channels", it) }
        // Keeps tracking a Git Dailer AI download that was running when the app was closed.
        runCatching { modelDownloader.resume() }
        // AI is on by default: once the user is signed in its model downloads by itself, unless they switched AI off.
        runCatching {
            appScope.launch {
                kotlinx.coroutines.flow.combine(accountProvider.account, settings.isPro) { a, pro ->
                    com.gitdailer.core.ai.AiAuto.shouldStart(a != null, accountProvider.signInRequired, pro, onDeviceAi.userChoice())
                }.distinctUntilChanged().collect { start ->
                    if (start) { onDeviceAi.setEnabled(true); if (!modelDownloader.installed()) modelDownloader.startAuto() }
                }
            }
        }.onFailure { AppLog.w("ai auto", it) }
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

    /**
     * "Diagnostics to improve services" (on by default): sends the report a crash left behind, once. With the
     * switch off the report is deleted and nothing is sent. No account, number or name is in it.
     */
    private fun sendDiagnostics() {
        appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val lines = com.gitdailer.core.common.DiagnosticsReport.takePending(filesDir)
            if (lines.isEmpty() || !settings.behaviour.first().shareDiagnostics) return@launch
            runCatching {
                val body = com.gitdailer.core.common.DiagnosticsReport.json(
                    BuildConfig.VERSION_NAME, android.os.Build.VERSION.SDK_INT, android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL, lines,
                )
                val c = (java.net.URL(com.gitdailer.core.common.DiagnosticsReport.URL).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 10_000; doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                c.outputStream.use { it.write(body.toByteArray()) }
                c.responseCode
                c.disconnect()
            }
        }
    }

    /** Records the crash (scrubbed) into the local journal, then defers to the platform handler. */
    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { CrashJournal.record("FATAL", "uncaught on ${thread.name}", error) }
            // The first frames say where it broke; kept with the journal for the next start (see sendDiagnostics).
            runCatching {
                error.stackTrace.take(12).forEach { CrashJournal.record("AT", it.toString()) }
                com.gitdailer.core.common.DiagnosticsReport.savePending(filesDir, CrashJournal.snapshot())
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
