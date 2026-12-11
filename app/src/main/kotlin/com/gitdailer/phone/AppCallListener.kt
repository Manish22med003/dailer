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

    override fun onListenerConnected() {
        // A call may already be ringing or a missed-call notice waiting when access is (re)connected.
        runCatching { activeNotifications?.forEach { onNotificationPosted(it) } }
    }

    override fun onListenerDisconnected() {
        // Some phones (OnePlus/Oppo) unbind listeners to save battery; ask to be bound again.
        runCatching { requestRebind(android.content.ComponentName(this, AppCallListener::class.java)) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        if (n.packageName !in AppCallDetector.APPS) return
        val extras = n.notification?.extras ?: return
        // Android 12+ CallStyle notifications keep the caller in EXTRA_CALL_PERSON and may leave the text empty.
        val person = if (android.os.Build.VERSION.SDK_INT >= 31) runCatching {
            @Suppress("DEPRECATION") (extras.getParcelable(Notification.EXTRA_CALL_PERSON) as? android.app.Person)?.name?.toString()
        }.getOrNull() else null
        val rawTitle = (extras.getCharSequence(Notification.EXTRA_TITLE) ?: extras.getCharSequence(Notification.EXTRA_TITLE_BIG))?.toString()
        val title = AppCallDetector.callerName(n.packageName, rawTitle, person)
        // The main text first ("Incoming voice call", "Calling…"); other lines only when it is empty.
        val text = listOf(
            extras.getCharSequence(Notification.EXTRA_TEXT), extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT), n.notification.tickerText,
        ).firstOrNull { !it.isNullOrBlank() }?.toString()
        val callType = extras.getInt("android.callType", 0)
        val kind = AppCallDetector.classify(
            n.packageName, n.notification.category, title, text,
            fullScreen = n.notification.fullScreenIntent != null,
            groupSummary = n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            callType = callType,
        )
        val category = n.notification.category
        if (category == Notification.CATEGORY_CALL || category == "missed_call" || kind != null) {
            // Call notifications only; never names, numbers or message text.
            AppLog.i("app call notification pkg=${n.packageName} work=${n.user != android.os.Process.myUserHandle()} category=$category callType=$callType " +
                "fullScreen=${n.notification.fullScreenIntent != null} title=${!rawTitle.isNullOrBlank()} person=${!person.isNullOrBlank()} " +
                "text=${!text.isNullOrBlank()} -> ${kind ?: "ignored"}")
        }
        if (kind == null) return
        AppCallLinks.remember(n.key, n.notification.contentIntent)
        scope.launch {
            runCatching {
                val b = settings.behaviourNow()
                if (!b.appCalls || n.packageName in b.appCallsOff) return@runCatching
                calls.record(n.packageName, title, n.postTime, kind, n.key)
            }.onFailure { AppLog.w("app call not saved", it) }
        }
    }
}
