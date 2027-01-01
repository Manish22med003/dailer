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

    /** Daysie may read `reminders` (and only that path) when signed with a pinned Daysie key; Kove keeps its own check. */
    @Test fun whoMayReadReminders() {
        val daysiePlay = TrustedSigners.bytes(DaysieSigners.PLAY)
        val daysieV32 = TrustedSigners.bytes(DaysieSigners.PLAY_V32)
        val kove = TrustedSigners.bytes(TrustedSigners.KOVE_PLAY_LEGACY)
        val stranger = ByteArray(32) { 3 }
        fun signedWith(cert: ByteArray) = { _: String, sha: ByteArray -> sha.contentEquals(cert) }
        fun who(path: String?, pkgs: List<String>, cert: ByteArray, uid: Int = 10123) =
            SharedReminders.caller(path, uid, 10001, pkgs, signedWith(cert))

        assertThat(who("reminders", listOf("com.pocketcal.app"), daysiePlay)).isEqualTo(SharedReminders.Caller.DAYSIE)
        assertThat(who("reminders", listOf("com.pocketcal.app"), daysieV32)).isEqualTo(SharedReminders.Caller.DAYSIE)
        // Daysie gets no other path.
        listOf("recent", "ask", "family", "version", null).forEach { assertThat(who(it, listOf("com.pocketcal.app"), daysiePlay)).isNull() }
        // A fake Daysie, or Daysie's key on another package: no.
        assertThat(who("reminders", listOf("com.pocketcal.app"), stranger)).isNull()
        assertThat(who("reminders", listOf("com.evil"), daysiePlay)).isNull()
        assertThat(who("reminders", listOf("com.pocketcal.app"), kove)).isNull()
        // Kove: every path, as before.
        listOf("reminders", "recent", "ask").forEach { assertThat(who(it, listOf("org.giantrock.kove"), kove)).isEqualTo(SharedReminders.Caller.KOVE) }
        assertThat(who("recent", listOf("org.giantrock.kove"), stranger)).isNull()
        // Ourselves.
        assertThat(who("recent", emptyList(), stranger, uid = 10001)).isEqualTo(SharedReminders.Caller.SELF)
        // A package manager that throws: no.
        assertThat(SharedReminders.caller("reminders", 10123, 10001, listOf("com.pocketcal.app")) { _, _ -> error("boom") }).isNull()
    }
}
