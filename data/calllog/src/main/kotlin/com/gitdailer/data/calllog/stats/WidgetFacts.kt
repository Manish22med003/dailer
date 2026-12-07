package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId

/** Plain-code numbers for the home-screen widgets. Everything is computed on the phone. */
object WidgetFacts {
    data class Today(val toCallBack: Int, val promisesDue: Int, val birthdays: List<String>, val spamBlocked: Int)

    /**
     * [promiseDueTimes]: due times of pending call-back reminders; [birthdays]: (name, event date) pairs
     * with dates as "1990-05-14" or "--05-14".
     */
    fun today(
        calls: List<CallLogEntry>,
        promiseDueTimes: List<Long>,
        birthdays: List<Pair<String, String>>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        isContact: (String) -> Boolean = { false },
    ): Today {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val startOfDay = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val endOfDay = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val toCallBack = SmartInsights.missedDigest(calls, now, 48, isContact).count { it.priority >= 100 || it.name != null }
        val today = MonthDay.from(date)
        val names = birthdays.filter { (_, raw) -> monthDay(raw) == today }.map { it.first }.distinct()
        val spam = calls.count { it.date in startOfDay until endOfDay && it.type == CallType.BLOCKED }
        return Today(toCallBack, promiseDueTimes.count { it < endOfDay }, names, spam)
    }

    data class MissedRow(val number: String, val name: String?, val photoUri: String?, val lastAt: Long, val times: Int)

    /** Latest missed calls, one row per caller (newest first), with how many times they tried since you last talked. */
    fun latestMissed(calls: List<CallLogEntry>, limit: Int = 4): List<MissedRow> {
        val sorted = calls.sortedByDescending { it.date }
        val out = LinkedHashMap<String, MissedRow>()
        val talked = HashSet<String>()
        for (c in sorted) {
            val key = Relationships.key(c.number) ?: c.number
            if (c.type != CallType.MISSED) { if (c.durationSeconds > 0) talked += key; continue }
            if (key in talked || c.number.isBlank()) continue
            val prev = out[key]
            out[key] = prev?.copy(times = prev.times + 1) ?: MissedRow(c.number, c.cachedName, c.cachedPhotoUri, c.date, 1)
            if (out.size > limit) break
        }
        return out.values.take(limit)
    }

    private fun monthDay(raw: String): MonthDay? = runCatching {
        val t = raw.trim()
        if (t.startsWith("--")) MonthDay.parse(t.take(7)) else MonthDay.from(LocalDate.parse(t.take(10)))
    }.getOrNull()
}
