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
        val reminderId = if (at != null && at > System.currentTimeMillis()) {
            val c = repo.conversation(item.conversationId)
            item.reminderId?.let { scheduler.cancel(it) }
            scheduler.add(Reminder(kind = ReminderKind.FOLLOW_UP, number = c?.number, lookupKey = c?.contactKey?.takeUnless { it.startsWith("tel:") },
                displayName = c?.contactName, note = item.text.take(140), dueAt = at, createdAt = System.currentTimeMillis()))
        } else null
        repo.setActionStatus(item.id, ActionStatus.ACCEPTED, reminderId = reminderId, dueAt = at)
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
}
