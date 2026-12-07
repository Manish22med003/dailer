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
    private val callLog: com.gitdailer.data.calllog.CallLogRepository,
) {
    fun schedule(now: ZonedDateTime = ZonedDateTime.now()) {
        var next = now.toLocalDate().atTime(9, 0).atZone(now.zone)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val pi = PendingIntent.getBroadcast(context, 7001, Intent(context, DailyCheckReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching { context.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pi) }
            .onFailure { AppLog.w("daily check schedule", it) }
        // Evening digest at 19:00, its own alarm.
        var evening = now.toLocalDate().atTime(19, 0).atZone(now.zone)
        if (!evening.isAfter(now)) evening = evening.plusDays(1)
        val epi = PendingIntent.getBroadcast(context, 7002, Intent(context, DailyCheckReceiver::class.java).setAction(ACTION_EVENING),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching { context.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, evening.toInstant().toEpochMilli(), epi) }
            .onFailure { AppLog.w("evening digest schedule", it) }
    }

    /** "Still waiting for a call back: Mom, Rahul and 1 more". Only when there is someone to call back. */
    suspend fun evening() {
        if (!runCatching { settings.behaviourNow().missedDigest }.getOrDefault(true) || !callLog.hasReadPermission()) return
        val today = LocalDate.now(ZoneId.systemDefault())
        val prefs = context.getSharedPreferences("daily_check", Context.MODE_PRIVATE)
        if (prefs.getString("digest_for", null) == today.toString()) return
        prefs.edit().putString("digest_for", today.toString()).apply()
        val now = System.currentTimeMillis()
        val calls = runCatching { callLog.since(now - 2 * 86_400_000L, 2000) }.getOrDefault(emptyList())
        // Saved contacts and repeat callers only: one-off unknown numbers are mostly sales calls.
        val waiting = com.gitdailer.data.calllog.stats.SmartInsights.missedDigest(calls, now, hours = 14).filter { it.name != null || it.times >= 2 }
        if (waiting.isEmpty()) return
        val names = waiting.map { it.name ?: it.number }
        val text = when (names.size) {
            1 -> names[0]
            2 -> context.getString(R.string.digest_two, names[0], names[1])
            else -> context.getString(R.string.digest_many, names[0], names[1], names.size - 2)
        }
        notifications.ensureChannels()
        val open = PendingIntent.getActivity(context, 30_100, intents.recents(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val first = waiting.first()
        val call = PendingIntent.getBroadcast(context, 30_101,
            Intent(context, CallActionReceiver::class.java).setAction(CallNotifications.ACTION_CALL_BACK).putExtra(CallNotifications.EXTRA_NUMBER, first.number),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CallNotifications.CH_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(context.resources.getQuantityString(R.plurals.digest_title, waiting.size, waiting.size))
            .setContentText(text)
            .setContentIntent(open)
            .addAction(R.drawable.ic_stat_call, context.getString(R.string.digest_call, first.name ?: first.number), call)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        notifications.notifySafely(30_100, n)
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

    companion object { const val ACTION_EVENING = "com.gitdailer.telecom.EVENING_DIGEST" }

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
            try { if (intent.action == DailyCheck.ACTION_EVENING) check.evening() else check.run() } catch (e: Exception) { AppLog.w("daily check", e) } finally {
                check.schedule()
                pending.finish()
            }
        }
    }
}
