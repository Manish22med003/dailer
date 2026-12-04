package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import java.time.Instant
import java.time.ZoneId

/** Someone you used to talk to regularly but haven't for much longer than usual. */
data class KeepInTouch(
    /** Last 9 digits, the grouping key. */
    val key: String,
    val number: String,
    val name: String?,
    val lastTalkedAt: Long,
    /** Typical days between conversations. */
    val usualGapDays: Int,
    val daysSince: Int,
)

/** When this person tends to be reachable: the 2-hour window with the most real conversations. */
data class BestTime(val startHour: Int, val endHour: Int, val conversations: Int, val weekendsOnly: Boolean = false)

object Relationships {
    private const val DAY = 86_400_000L

    private fun CallLogEntry.isConversation() =
        durationSeconds >= 20 && (type == CallType.INCOMING || type == CallType.OUTGOING || type == CallType.ANSWERED_EXTERNALLY)

    internal fun key(number: String) = number.filter(Char::isDigit).takeLast(9).takeIf { it.length >= 7 }

    /**
     * Nudges: people with at least [minConversations] conversations on different days in the last
     * year, whose current silence is at least twice their median gap and at least [minDays] days.
     * Ranked by how overdue they are; [isWanted] can drop numbers (e.g. non-contacts).
     */
    fun keepInTouch(
        calls: List<CallLogEntry>, now: Long, limit: Int = 3, minConversations: Int = 5, minDays: Int = 14,
        isWanted: (String) -> Boolean = { true },
    ): List<KeepInTouch> {
        val since = now - 365 * DAY
        return calls.asSequence()
            .filter { it.date in since..now && it.isConversation() }
            .groupBy { key(it.number) }
            .mapNotNull { (k, list) ->
                if (k == null || !isWanted(list.first().number)) return@mapNotNull null
                val days = list.map { it.date / DAY }.distinct().sorted()
                if (days.size < minConversations) return@mapNotNull null
                val gaps = days.zipWithNext { a, b -> b - a }.sorted()
                val median = gaps[gaps.size / 2].coerceAtLeast(1)
                val last = list.maxBy { it.date }
                val daysSince = ((now - last.date) / DAY).toInt()
                if (daysSince < minDays || daysSince < 2 * median) return@mapNotNull null
                KeepInTouch(k, last.number, list.firstNotNullOfOrNull { it.cachedName }, last.date, median.toInt(), daysSince) to daysSince.toDouble() / median
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
            .toList()
    }

    /** Needs at least 4 conversations; null otherwise or when no window holds a third of them. */
    fun bestTime(history: List<CallLogEntry>, zone: ZoneId = ZoneId.systemDefault()): BestTime? {
        val talks = history.filter { it.isConversation() }
        if (talks.size < 4) return null
        val times = talks.map { Instant.ofEpochMilli(it.date).atZone(zone) }
        val byHour = IntArray(24).also { a -> times.forEach { a[it.hour]++ } }
        val (start, count) = (0 until 24).map { h -> h to byHour[h] + byHour[(h + 1) % 24] }.maxBy { it.second }
        if (count * 3 < talks.size) return null
        val inWindow = times.filter { it.hour == start || it.hour == (start + 1) % 24 }
        val weekends = inWindow.count { it.dayOfWeek.value >= 6 }
        return BestTime(start, (start + 2) % 24, count, weekendsOnly = weekends * 10 >= inWindow.size * 8)
    }
}
