package com.gitdailer.domain.memory

enum class ActionStatus { PROPOSED, ACCEPTED, SNOOZED, DONE, DISMISSED }

/** What the tracker knows about an already-stored item. */
data class TrackedItem(val dedupeKey: String, val contactKey: String?, val status: ActionStatus, val dueAt: Long?)

/**
 * Keeps obligations honest over time: never proposes the same promise twice for a contact, never turns
 * a suggestion or question into a task, and reports what is overdue. Everything it produces is a
 * proposal; the user accepts, edits or dismisses it.
 */
object PromiseTracker {
    /** New obligations worth proposing, without duplicates of stored or dismissed ones. */
    fun proposals(extracted: List<ExtractedAction>, existing: List<TrackedItem>, contactKey: String?): List<ExtractedAction> {
        val seen = existing.filter { it.contactKey == contactKey }.map { it.dedupeKey }.toMutableSet()
        return extracted.filter { it.isObligation }.filter { a ->
            val key = a.dedupeKey
            val similar = seen.any { s -> s == key || similarKeys(s, key) }
            if (!similar) seen += key
            !similar
        }
    }

    private fun similarKeys(a: String, b: String): Boolean {
        if (a.substringBefore(':') != b.substringBefore(':')) return false
        val x = a.substringAfter(':').split(' ').filter { it.isNotEmpty() }.toSet()
        val y = b.substringAfter(':').split(' ').filter { it.isNotEmpty() }.toSet()
        if (x.isEmpty() || y.isEmpty()) return false
        return (x intersect y).size.toFloat() / (x union y).size >= 0.75f
    }

    fun isOpen(status: ActionStatus) = status == ActionStatus.PROPOSED || status == ActionStatus.ACCEPTED || status == ActionStatus.SNOOZED

    fun isOverdue(status: ActionStatus, dueAt: Long?, now: Long) = isOpen(status) && status != ActionStatus.PROPOSED && dueAt != null && dueAt < now

    /** Only a confident, unambiguous, dated obligation may be offered as a one-tap reminder. */
    fun canOfferReminder(a: ExtractedAction): Boolean =
        a.isObligation && a.confidence >= UNCERTAIN_BELOW && a.due?.atMillis != null && a.due.ambiguous.not()
}
