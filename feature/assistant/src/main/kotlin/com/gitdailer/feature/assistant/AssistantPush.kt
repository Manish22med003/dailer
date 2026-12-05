package com.gitdailer.feature.assistant

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.gitdailer.core.common.AppLog
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Instant assistant notes (owner decision 2026-12-05: push is allowed for assistant notes only).
 * The server sends a data message when the AI agent finishes a call; we show it at once and fetch the full note.
 * Builds without Firebase (debug) simply never get a token, and nothing else changes.
 */
@AndroidEntryPoint
class AssistantMessagingService : FirebaseMessagingService() {
    @Inject lateinit var repo: AssistantRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        scope.launch { runCatching { repo.registerPushToken(token) } }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        if (d["type"] != "assistant_note") return
        AssistantNotifications.show(this, d["id"].orEmpty(), d["caller_name"].orEmpty().ifBlank { d["caller"].orEmpty() },
            d["summary"].orEmpty(), d["urgent"] == "true", d["direction"] == "outbound")
        // Fetch the full note: this also creates the callback reminder.
        scope.launch { runCatching { repo.refresh() }.onFailure { AppLog.w("assistant push refresh", it) } }
    }
}

object AssistantPush {
    /** Asks Firebase for this phone's token and registers it with the server. Safe to call often; no-op without Firebase. */
    fun register(repo: AssistantRepository, scope: CoroutineScope) {
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { t -> scope.launch(Dispatchers.IO) { runCatching { repo.registerPushToken(t) } } }
        }.onFailure { AppLog.w("assistant push token", it) }
    }
}

object AssistantNotifications {
    private const val CHANNEL = "assistant_notes"

    fun show(context: Context, id: String, who: String, summary: String, urgent: Boolean, outbound: Boolean) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.assistant_channel), NotificationManager.IMPORTANCE_HIGH))
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, id.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val title = context.getString(
            when { outbound -> R.string.assistant_push_outbound; urgent -> R.string.assistant_push_urgent; else -> R.string.assistant_push_title },
            who.ifBlank { context.getString(R.string.assistant_caller) },
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_missed_call)
            .setContentTitle(title)
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .apply { open?.let(::setContentIntent) }
            .build()
        runCatching { nm.notify(30_000 + (id.hashCode() and 0xFFFF), n) }
    }
}
