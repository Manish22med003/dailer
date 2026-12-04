package com.gitdailer.telecom

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.TemporaryContactsRepository
import com.gitdailer.data.preferences.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Once a day (around 9:00): birthday reminders and removal of expired temporary contacts.
 * Inexact, idle-allowed alarm, rescheduled after each run, on boot and on app start.
 */
@Singleton
class DailyCheck @Inject constructor(
    @ApplicationContext private val context: Context,
    private val contacts: ContactsRepository,
    private val temporary: TemporaryContactsRepository,
    private val settings: SettingsRepository,
    private val notifications: CallNotifications,
    private val intents: CallUiIntents,
) {
    fun schedule(now: ZonedDateTime = ZonedDateTime.now()) {
        var next = now.toLocalDate().atTime(9, 0).atZone(now.zone)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val pi = PendingIntent.getBroadcast(context, 7001, Intent(context, DailyCheckReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching { context.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pi) }
            .onFailure { AppLog.w("daily check schedule", it) }
    }

    suspend fun run() {
        cleanTemporary()
        if (runCatching { settings.behaviourNow().birthdayReminders }.getOrDefault(false)) birthdays()
    }

    suspend fun cleanTemporary() {
        temporary.expired(System.currentTimeMillis()).forEach { key ->
            if (runCatching { contacts.delete(key) }.getOrDefault(false)) AppLog.i("temporary contact removed")
            temporary.set(key, null)
        }
    }

    private suspend fun birthdays() {
        val today = LocalDate.now(ZoneId.systemDefault())
        val prefs = context.getSharedPreferences("daily_check", Context.MODE_PRIVATE)
        if (prefs.getString("birthdays_for", null) == today.toString()) return // once per day
        val people = contacts.birthdaysOn(today.monthValue, today.dayOfMonth)
        prefs.edit().putString("birthdays_for", today.toString()).apply()
        if (people.isEmpty()) return
        notifications.ensureChannels()
        people.take(5).forEachIndexed { i, p ->
            val nid = 30_000 + i
            val open = PendingIntent.getActivity(context, nid, intents.contact(context, p.lookupKey).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(context, CallNotifications.CH_REMINDERS)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(context.getString(R.string.birthday_title, p.name))
                .setContentText(context.getString(R.string.birthday_body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .build()
            notifications.notifySafely(nid, n)
        }
    }
}

@AndroidEntryPoint
class DailyCheckReceiver : BroadcastReceiver() {
    @Inject lateinit var check: DailyCheck
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch {
            try { check.run() } catch (e: Exception) { AppLog.w("daily check", e) } finally {
                check.schedule()
                pending.finish()
            }
        }
    }
}
