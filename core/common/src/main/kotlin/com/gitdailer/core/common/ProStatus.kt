package com.gitdailer.core.common

/**
 * Git Dailer Pro (owner decision 2026-12-04). Calling, contacts, recents and blocking are free forever.
 * Pro = AI features, Drive backup and VCF to Drive, Calls Wrapped and statistics, calling cards and
 * call minutes. Every user gets Pro free for a year from their first app open; billing arrives in a
 * later update. In 1.0.0 there is no billing, so [ENFORCED] is false and [isPro] is always true: the
 * later update only flips the gate.
 */
object ProStatus {
    const val ENFORCED = false
    const val FREE_DAYS = 365
    private const val DAY = 24L * 60 * 60 * 1000

    fun freeUntil(startedAt: Long): Long = startedAt + FREE_DAYS * DAY

    fun isPro(startedAt: Long?, now: Long, purchased: Boolean = false, enforced: Boolean = ENFORCED): Boolean =
        !enforced || purchased || (startedAt != null && now < freeUntil(startedAt))

    /** The free year starts at the first open; a restored backup can only move it earlier, never later. */
    fun earliest(current: Long?, other: Long?): Long? = listOfNotNull(current, other).filter { it > 0 }.minOrNull()
}
