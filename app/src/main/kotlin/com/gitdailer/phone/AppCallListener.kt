package com.gitdailer.phone

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.data.local.AppCallDetector
import com.gitdailer.data.local.AppCallLinks
import com.gitdailer.data.local.AppCallsRepository
import com.gitdailer.data.preferences.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Sees incoming and missed call notifications from WhatsApp, WhatsApp Business, Teams, Google Meet,
 * Signal and Telegram, and saves who called and when in this app's own database, so Recents can show
 * them. Only those six apps' call notifications are looked at; message text is never stored, and
 * nothing leaves the phone. Works only after the user turns on Notification access.
 */
@AndroidEntryPoint
class AppCallListener : NotificationListenerService() {
    @Inject lateinit var calls: AppCallsRepository
    @Inject lateinit var settings: SettingsRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        if (n.packageName !in AppCallDetector.APPS) return
        val extras = n.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val kind = AppCallDetector.classify(
            n.packageName, n.notification.category, title, text,
            fullScreen = n.notification.fullScreenIntent != null,
            groupSummary = n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
        ) ?: return
        AppCallLinks.remember(n.key, n.notification.contentIntent)
        scope.launch {
            runCatching {
                val b = settings.behaviourNow()
                if (!b.appCalls || n.packageName in b.appCallsOff) return@runCatching
                calls.record(n.packageName, title!!.trim().take(80), n.postTime, kind, n.key)
            }.onFailure { AppLog.w("app call not saved", it) }
        }
    }
}
