package com.gitdailer.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.data.contacts.ContactsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Telecom sends ACTION_SHOW_MISSED_CALLS_NOTIFICATION to the default dialer instead of posting
 * its own notification. This works even if our process was dead or after reboot.
 */
@AndroidEntryPoint
class MissedCallReceiver : BroadcastReceiver() {
    @Inject lateinit var notifications: CallNotifications
    @Inject lateinit var contacts: ContactsRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        val count = intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0).coerceIn(0, 999)
        val number = intent.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER)?.take(64)
        notifications.ensureChannels()
        val pending = goAsync()
        scope.launch {
            try {
                val name = if (count == 1 && !number.isNullOrBlank()) runCatching { contacts.lookupNumber(number)?.displayName }.getOrNull() else null
                notifications.showMissed(count, number, name)
            } catch (e: Exception) {
                AppLog.e("missed-call notification failed", e)
            } finally { pending.finish() }
        }
    }
}
