package com.gitdailer.feature.assistant

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AssistantEntryPoint {
    fun assistantRepository(): AssistantRepository
}

/**
 * Every 30 minutes while the call assistant is on: fetch messages and post a local notification for new
 * ones. No network constraint (the app has no network-state permission); a failed fetch just waits.
 */
class AssistantSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = EntryPointAccessors.fromApplication(applicationContext, AssistantEntryPoint::class.java).assistantRepository()
        runCatching { repo.refresh().take(5).forEach { notify(applicationContext, it) } }
        runCatching { repo.applyCalendar() }
        return Result.success()
    }

    companion object {
        private const val NAME = "call-assistant-sync"
        private const val CHANNEL = "call_assistant"

        fun schedule(context: Context, on: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!on) { wm.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<AssistantSyncWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun notify(context: Context, m: AssistantMessage) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.assistant_channel), NotificationManager.IMPORTANCE_DEFAULT))
            }
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                PendingIntent.getActivity(context, 0, it.putExtra(EXTRA_OPEN_MESSAGES, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            val who = m.callerName ?: m.caller
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.sym_call_missed)
                .setContentTitle(context.getString(R.string.assistant_notif_title, who))
                .setContentText(m.reason ?: m.callbackTime.orEmpty())
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            runCatching { nm.notify(m.id.hashCode(), n) }
        }

        /** Set on the launch intent so the app opens the messages screen. */
        const val EXTRA_OPEN_MESSAGES = "com.gitdailer.assistant.OPEN_MESSAGES"
    }
}
