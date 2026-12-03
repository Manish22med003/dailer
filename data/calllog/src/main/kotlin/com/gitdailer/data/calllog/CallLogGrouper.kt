package com.gitdailer.data.calllog

import com.gitdailer.core.model.CallGroup
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Groups a newest-first call log into rows. Entries join the previous group only when they are
 * consecutive and share: the same number (or are both private), the same local calendar day,
 * the same SIM, and the same "missed" status — so a missed call is never hidden inside a group
 * of answered calls.
 */
object CallLogGrouper {
    fun group(entries: List<CallLogEntry>, zone: ZoneId = ZoneId.systemDefault(), numberKey: (CallLogEntry) -> String = ::defaultKey): List<CallGroup> {
        val out = ArrayList<CallGroup>()
        var current = ArrayList<CallLogEntry>()
        var currentDay: LocalDate? = null
        var currentKey: String? = null
        for (e in entries) {
            val day = Instant.ofEpochMilli(e.date).atZone(zone).toLocalDate()
            val key = numberKey(e)
            val first = current.firstOrNull()
            val joins = first != null && key == currentKey && day == currentDay &&
                e.simKey == first.simKey && isMissed(e) == isMissed(first)
            if (!joins && current.isNotEmpty()) {
                out += CallGroup(current)
                current = ArrayList()
            }
            if (current.isEmpty()) { currentDay = day; currentKey = key }
            current += e
        }
        if (current.isNotEmpty()) out += CallGroup(current)
        return out
    }

    fun isMissed(e: CallLogEntry) = e.type == CallType.MISSED

    /** Private callers share one key; others compare by their last 9 digits ("+1 555…" == "555…"). */
    fun defaultKey(e: CallLogEntry): String {
        if (e.isPrivate) return "private:${e.presentation}"
        val digits = (e.normalizedNumber ?: e.number).filter { it.isDigit() }
        return if (digits.length > 9) digits.takeLast(9) else digits
    }
}
