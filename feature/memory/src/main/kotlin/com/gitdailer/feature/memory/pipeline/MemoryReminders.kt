package com.gitdailer.feature.memory.pipeline

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import com.gitdailer.core.model.Reminder
import com.gitdailer.core.model.ReminderKind
import com.gitdailer.data.memory.ActionItem
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.domain.memory.ActionStatus
import com.gitdailer.telecom.ReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns an action the user approved into a reminder. Nothing here runs without a tap: extracted items
 * stay proposals until accepted. Calendar entries open the calendar app for the user to save, so no
 * calendar permission is needed and nothing is written silently.
 */
@Singleton
class MemoryReminders @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: ConversationRepository,
    private val scheduler: ReminderScheduler,
) {
    suspend fun accept(item: ActionItem, dueAt: Long?) {
        val at = dueAt ?: item.dueAt
        // Re-accepting replaces the earlier reminder, whether or not a new one is set below.
        item.reminderId?.let { scheduler.cancel(it) }
        val reminderId = if (at != null && at > System.currentTimeMillis()) {
            val c = repo.conversation(item.conversationId)
            scheduler.add(Reminder(kind = ReminderKind.FOLLOW_UP, number = c?.number, lookupKey = c?.contactKey?.takeUnless { it.startsWith("tel:") },
                displayName = c?.contactName, note = item.text.take(140), dueAt = at, createdAt = System.currentTimeMillis()))
        } else null
        repo.setActionStatus(item.id, ActionStatus.ACCEPTED, reminderId = reminderId, dueAt = at)
    }

    /** "Track": accepted and listed as open, but no reminder is set (an earlier one is removed). */
    suspend fun track(item: ActionItem) {
        item.reminderId?.let { scheduler.cancel(it) }
        repo.setActionStatus(item.id, ActionStatus.ACCEPTED)
    }

    suspend fun snooze(item: ActionItem, untilMillis: Long) {
        item.reminderId?.let { scheduler.cancel(it) }
        val c = repo.conversation(item.conversationId)
        val rid = scheduler.add(Reminder(kind = ReminderKind.FOLLOW_UP, number = c?.number, lookupKey = c?.contactKey?.takeUnless { it.startsWith("tel:") },
            displayName = c?.contactName, note = item.text.take(140), dueAt = untilMillis, createdAt = System.currentTimeMillis()))
        repo.setActionStatus(item.id, ActionStatus.SNOOZED, reminderId = rid, dueAt = untilMillis)
    }

    suspend fun complete(item: ActionItem) {
        item.reminderId?.let { scheduler.cancel(it) }
        repo.setActionStatus(item.id, ActionStatus.DONE)
    }

    suspend fun dismiss(item: ActionItem) {
        item.reminderId?.let { scheduler.cancel(it) }
        repo.setActionStatus(item.id, ActionStatus.DISMISSED)
    }

    fun calendarIntent(item: ActionItem, title: String): Intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, item.text.take(120))
        .putExtra(CalendarContract.Events.DESCRIPTION, title)
        .apply { item.dueAt?.let { putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it); putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it + 30 * 60_000L) } }

    companion object {
        /**
         * When to remind for a day picked in the date picker: 10:00 local on a later day; today, 10:00 or
         * an hour from now, whichever is later (so the reminder is always still ahead); null for a past day.
         */
        fun reminderTimeFor(day: LocalDate, now: ZonedDateTime): Long? {
            val today = now.toLocalDate()
            if (day.isBefore(today)) return null
            val tenAm = day.atTime(LocalTime.of(10, 0)).atZone(now.zone).toInstant().toEpochMilli()
            return if (day == today) maxOf(tenAm, now.toInstant().toEpochMilli() + 3_600_000L) else tenAm
        }
    }
}
