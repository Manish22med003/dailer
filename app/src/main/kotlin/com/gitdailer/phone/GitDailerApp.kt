package com.gitdailer.phone

import android.app.Application
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.CrashJournal
import com.gitdailer.telecom.CallNotifications
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class GitDailerApp : Application() {
    @Inject lateinit var notifications: CallNotifications

    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        // Channels must exist before Telecom can bind the InCallService and post the first call.
        runCatching { notifications.ensureChannels() }.onFailure { AppLog.w("channels", it) }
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
