package com.gitdailer.data.local

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.ConcurrentHashMap

/** Opening another app's call: the notification's own tap action while we still hold it, else the app itself. */
object AppCallLinks {
    private val byKey = ConcurrentHashMap<String, PendingIntent>()

    fun remember(key: String, intent: PendingIntent?) { if (intent != null) byKey[key] = intent }

    /** Opens the chat (if the notification's link is still alive) or the app. False if neither works. */
    fun open(context: Context, app: String, notificationKey: String?): Boolean {
        notificationKey?.let { byKey[it] }?.let { pi ->
            if (runCatching { pi.send() }.isSuccess) return true
            byKey.remove(notificationKey)
        }
        val launch = context.packageManager.getLaunchIntentForPackage(app)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return false
        return runCatching { context.startActivity(launch) }.isSuccess
    }

    /** Whether the user has given this app Notification access (needed to see other apps' calls). */
    fun hasAccess(context: Context): Boolean = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    /** The system screen where the user turns on Notification access. */
    fun accessSettings(context: Context): Intent {
        val component = android.content.ComponentName(context.packageName, "com.gitdailer.phone.AppCallListener")
        return if (android.os.Build.VERSION.SDK_INT >= 30) {
            Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
        } else Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
}
