package com.gitdailer.data.local

import com.gitdailer.core.model.Reminder
import com.gitdailer.core.model.ReminderKind

/**
 * Path `reminders` of our provider (`content://com.gitdailer.phone.recent_scam_contacts/reminders`), the Git Dailer
 * part of the shared reminders list with Kove and Daysie. Read-only. Readers ([caller]): a pinned Kove (as for every
 * other path; no rows while "Share with Kove" is off) and a pinned Daysie (this path only, owner's decision 1 Jan 2027;
 * no rows while "Share with Daysie" is off). Pending reminders due within [DAYS] days (overdue
 * ones included). We keep ringing our own reminders; a reader only lists them.
 * The contract version row is not raised: a reader finds out by asking for the path (an unknown path throws
 * IllegalArgumentException, as `version` did for v2).
 */
object SharedReminders {
    const val PATH = "reminders"
    const val DAYS = 30
    const val KIND_CALLBACK = "callback"
    const val KIND_FOLLOW_UP = "follow_up"
    val COLUMNS = arrayOf("id", "kind", "due_at", "name", "number", "note", "updated_at")

    data class Row(val id: String, val kind: String, val dueAt: Long, val name: String?, val number: String?, val note: String?, val updatedAt: Long)

    fun rows(reminders: List<Reminder>, now: Long): List<Row> = reminders
        .filter { !it.done && it.dueAt <= now + DAYS * 86_400_000L }
        .sortedBy { it.dueAt }
        .map {
            Row(
                id = DaysieEvents.reminderId(it.id),
                kind = if (it.kind == ReminderKind.FOLLOW_UP) KIND_FOLLOW_UP else KIND_CALLBACK,
                dueAt = it.dueAt,
                name = it.displayName?.trim()?.takeIf(String::isNotEmpty),
                number = it.number?.trim()?.takeIf(String::isNotEmpty),
                note = it.note?.trim()?.takeIf(String::isNotEmpty),
                updatedAt = it.createdAt,
            )
        }

    enum class Caller { SELF, KOVE, DAYSIE }

    /**
     * Who is calling our provider for [path], or null (refuse). Fail closed. Kove and ourselves: [TrustedSigners.allowed],
     * unchanged, for every path. Daysie: only [PATH], only package `com.pocketcal.app` signed with a key in
     * [DaysieSigners.PINS]. An exception from [hasCert] is a no.
     */
    fun caller(path: String?, callingUid: Int, myUid: Int, packages: List<String>, hasCert: (pkg: String, sha256: ByteArray) -> Boolean): Caller? {
        if (callingUid == myUid) return Caller.SELF
        if (TrustedSigners.allowed(callingUid, myUid, packages, hasCert)) return Caller.KOVE
        if (path != PATH || DaysieContract.PACKAGE !in packages) return null
        return if (DaysieSigners.matches(DaysieSigners.PINS) { sha -> hasCert(DaysieContract.PACKAGE, sha) }) Caller.DAYSIE else null
    }
}
