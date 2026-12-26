package com.pocketcal.app.notify

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Two daily jobs, each a one-time request that books the next one when it finishes.
 * This keeps them on the clock: periodic work drifts over days.
 *
 * - 08:00 — notify today's birthdays and anniversaries.
 * - 00:00:30 — refresh the home-screen widget for the new day.
 */
object ReminderScheduler {
    private const val REMINDER_WORK = "morning_reminder"
    private const val MIDNIGHT_WORK = "midnight_refresh"

    private val REMINDER_TIME: LocalTime = LocalTime.of(8, 0)
    private val MIDNIGHT_TIME: LocalTime = LocalTime.of(0, 0, 30)

    /** Called at app start. KEEP leaves already-booked jobs alone. */
    fun scheduleAll(context: Context) {
        enqueue(context, REMINDER_WORK, ReminderWorker::class.java, REMINDER_TIME, ExistingWorkPolicy.KEEP)
        enqueue(context, MIDNIGHT_WORK, MidnightWorker::class.java, MIDNIGHT_TIME, ExistingWorkPolicy.KEEP)
    }

    /** Called by a running worker: APPEND_OR_REPLACE queues the next run after the current one. */
    fun scheduleNextReminder(context: Context) =
        enqueue(context, REMINDER_WORK, ReminderWorker::class.java, REMINDER_TIME, ExistingWorkPolicy.APPEND_OR_REPLACE)

    fun scheduleNextMidnight(context: Context) =
        enqueue(context, MIDNIGHT_WORK, MidnightWorker::class.java, MIDNIGHT_TIME, ExistingWorkPolicy.APPEND_OR_REPLACE)

    private fun enqueue(
        context: Context,
        name: String,
        worker: Class<out ListenableWorker>,
        time: LocalTime,
        policy: ExistingWorkPolicy,
    ) {
        val request = OneTimeWorkRequest.Builder(worker)
            .setInitialDelay(delayUntil(time))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(name, policy, request)
    }

    /** Time from now until the next occurrence of [time] (tomorrow if it has passed today). */
    private fun delayUntil(time: LocalTime): Duration {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(time)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }
}
