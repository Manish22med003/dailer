package com.gitdailer.telecom

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.core.model.Reminder
import com.gitdailer.core.model.ReminderKind
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.local.RemindersRepository
import com.gitdailer.data.sim.SimRepository
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Call-back reminders. Uses inexact, idle-allowed alarms (no exact-alarm permission): a reminder
 * may arrive a few minutes late on a dozing phone, which is acceptable for "call back later".
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: RemindersRepository,
) {
    private val alarms get() = context.getSystemService(AlarmManager::class.java)

    suspend fun remindToCallBack(number: String, name: String?, lookupKey: String?, inMillis: Long, note: String? = null): Long {
        val r = Reminder(kind = ReminderKind.CALLBACK, number = number, lookupKey = lookupKey, displayName = name, note = note,
            dueAt = System.currentTimeMillis() + inMillis, createdAt = System.currentTimeMillis())
        val id = repo.add(r)
        schedule(id, r.dueAt)
        return id
    }

    suspend fun add(r: Reminder): Long = repo.add(r).also { schedule(it, r.dueAt) }

    fun schedule(id: Long, at: Long) {
        runCatching { alarms?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(id)) }
            .onFailure { AppLog.e("reminder schedule failed", it) }
    }

    suspend fun cancel(id: Long) {
        runCatching { alarms?.cancel(pending(id)) }
        repo.delete(id)
        context.getSystemService(android.app.NotificationManager::class.java)?.cancel(notificationId(id))
    }

    suspend fun rescheduleAll() {
        repo.pending.first().forEach { schedule(it.id, it.dueAt.coerceAtLeast(System.currentTimeMillis() + 5_000)) }
    }

    private fun pending(id: Long): PendingIntent = PendingIntent.getBroadcast(
        context, notificationId(id), Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val EXTRA_ID = "reminder_id"
        const val ACTION_SNOOZE = "com.gitdailer.phone.action.SNOOZE_REMINDER"
        fun notificationId(id: Long) = 20_000 + (id % 100_000).toInt()
    }
}

@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var repo: RemindersRepository
    @Inject lateinit var scheduler: ReminderScheduler
    @Inject lateinit var daily: DailyCheck
    @Inject lateinit var notifications: CallNotifications
    @Inject lateinit var intents: CallUiIntents
    @Inject lateinit var numbers: PhoneNumbers
    @Inject lateinit var sims: SimRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        scope.launch {
            try {
                if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    scheduler.rescheduleAll()
                    daily.schedule()
                    return@launch
                }
                val id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, -1)
                if (intent.action == ReminderScheduler.ACTION_SNOOZE) {
                    // Snooze 1 hour: a fresh reminder with the same person and reason.
                    context.getSystemService(android.app.NotificationManager::class.java)?.cancel(ReminderScheduler.notificationId(id))
                    repo.get(id)?.let { old -> scheduler.add(old.copy(id = 0, done = false, dueAt = System.currentTimeMillis() + 3_600_000L, createdAt = 0)) }
                    return@launch
                }
                val r = repo.get(id) ?: return@launch
                if (r.done) return@launch
                notifications.ensureChannels()
                val who = r.displayName ?: r.number?.let { numbers.format(it, sims.regionIso(null)) }.orEmpty()
                val nid = ReminderScheduler.notificationId(id)
                val b = NotificationCompat.Builder(context, CallNotifications.CH_REMINDERS)
                    .setSmallIcon(R.drawable.ic_stat_call)
                    .setContentTitle(context.getString(if (r.note.isNullOrBlank()) R.string.reminder_call_back else R.string.reminder_call_person, who))
                    .setContentText(r.note ?: context.getString(R.string.reminder_body))
                    .setStyle(NotificationCompat.BigTextStyle().bigText(r.note ?: context.getString(R.string.reminder_body)))
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setContentIntent(PendingIntent.getActivity(context, nid, intents.recents(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                r.number?.let { n ->
                    b.addAction(R.drawable.ic_stat_call, context.getString(R.string.action_call_back), PendingIntent.getBroadcast(context, nid,
                        Intent(context, CallActionReceiver::class.java).setAction(CallNotifications.ACTION_CALL_BACK).putExtra(CallNotifications.EXTRA_NUMBER, n),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                }
                b.addAction(R.drawable.ic_stat_call, context.getString(R.string.reminder_snooze), PendingIntent.getBroadcast(context, nid + 1,
                    Intent(context, ReminderReceiver::class.java).setAction(ReminderScheduler.ACTION_SNOOZE).putExtra(ReminderScheduler.EXTRA_ID, id),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                notifications.notifySafely(nid, b.build())
                repo.markDone(id)
            } catch (e: Exception) {
                AppLog.e("reminder delivery failed", e)
            } finally { pendingResult.finish() }
        }
    }
}
