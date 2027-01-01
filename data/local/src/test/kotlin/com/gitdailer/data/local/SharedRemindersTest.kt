package com.gitdailer.data.local

import com.gitdailer.core.model.Reminder
import com.gitdailer.core.model.ReminderKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The `reminders` path of our provider (the shared reminders list agreed on 27 Dec; Kove reads it). */
class SharedRemindersTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private fun r(id: Long, dueAt: Long, done: Boolean = false, kind: ReminderKind = ReminderKind.CALLBACK) =
        Reminder(id, kind, "+919876543210", "lk", "Rahul", "quote", dueAt, done, createdAt = now - day)

    @Test fun columnsAsAgreed() {
        assertThat(SharedReminders.PATH).isEqualTo("reminders")
        assertThat(SharedReminders.COLUMNS.toList()).containsExactly("id", "kind", "due_at", "name", "number", "note", "updated_at").inOrder()
    }

    @Test fun pendingWithin30DaysOnly() {
        val rows = SharedReminders.rows(
            listOf(r(1, now + day), r(2, now + 31 * day), r(3, now + day, done = true), r(4, now - day), r(5, now + 30 * day, kind = ReminderKind.FOLLOW_UP)),
            now,
        )
        assertThat(rows.map { it.id }).containsExactly("gitdailer:reminder/4", "gitdailer:reminder/1", "gitdailer:reminder/5").inOrder()
        assertThat(rows.first { it.id.endsWith("/5") }.kind).isEqualTo("follow_up")
        assertThat(rows.first { it.id.endsWith("/1") }.kind).isEqualTo("callback")
    }

    @Test fun rowCarriesTheAgreedFields() {
        val row = SharedReminders.rows(listOf(r(1, now + day)), now).single()
        assertThat(row.dueAt).isEqualTo(now + day)
        assertThat(row.name).isEqualTo("Rahul")
        assertThat(row.number).isEqualTo("+919876543210")
        assertThat(row.note).isEqualTo("quote")
        assertThat(row.updatedAt).isEqualTo(now - day)
        // Same id as the "Add to Daysie" event, so both apps can tell it is the same reminder.
        assertThat(row.id).isEqualTo(DaysieEvents.reminderId(1))
    }

    @Test fun blankTextIsNull() {
        val row = SharedReminders.rows(listOf(r(1, now).copy(displayName = " ", note = "", number = null)), now).single()
        assertThat(row.name).isNull()
        assertThat(row.note).isNull()
        assertThat(row.number).isNull()
    }
}
