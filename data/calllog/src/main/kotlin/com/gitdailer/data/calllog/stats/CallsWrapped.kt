package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** "Your year in calls": a handful of fun, true numbers from the archive. */
data class Wrapped(
    val year: Int,
    val calls: Int,
    val talkSeconds: Long,
    val people: Int,
    val topPerson: TopCaller?,
    val longestSeconds: Long,
    val longestWith: String?,
    val busiestDay: LocalDate?,
    val busiestDayCalls: Int,
    val favouriteWeekday: DayOfWeek?,
    val peakHour: Int?,
    val missed: Int,
    val newPeople: Int,
)

object CallsWrapped {
    private fun StatCall.talked() = (type == CallType.INCOMING || type == CallType.OUTGOING || type == CallType.ANSWERED_EXTERNALLY) && durationSeconds > 0

    /** Null when the year has fewer than 10 calls (nothing worth celebrating). */
    fun build(all: List<StatCall>, year: Int, zone: ZoneId = ZoneId.systemDefault()): Wrapped? {
        val start = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val calls = all.filter { it.date in start until end }
        if (calls.size < 10) return null
        val talks = calls.filter { it.talked() }
        val byPerson = talks.filter { it.key.isNotEmpty() }.groupBy { it.key }
        val top = byPerson.map { (k, l) -> TopCaller(k, l.first().label, l.first().number, l.size, l.sumOf { it.durationSeconds }) }.maxByOrNull { it.seconds }
        val longest = talks.maxByOrNull { it.durationSeconds }
        val days = calls.groupBy { Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate() }
        val busiest = days.maxByOrNull { it.value.size }
        val weekday = calls.groupingBy { Instant.ofEpochMilli(it.date).atZone(zone).dayOfWeek }.eachCount().maxByOrNull { it.value }?.key
        val hour = talks.groupingBy { Instant.ofEpochMilli(it.date).atZone(zone).hour }.eachCount().maxByOrNull { it.value }?.key
        val before = all.filter { it.date < start && it.key.isNotEmpty() }.map { it.key }.toHashSet()
        return Wrapped(
            year = year,
            calls = calls.size,
            talkSeconds = talks.sumOf { it.durationSeconds },
            people = calls.map { it.key }.filter { it.isNotEmpty() }.toSet().size,
            topPerson = top,
            longestSeconds = longest?.durationSeconds ?: 0,
            longestWith = longest?.label,
            busiestDay = busiest?.key,
            busiestDayCalls = busiest?.value?.size ?: 0,
            favouriteWeekday = weekday,
            peakHour = hour,
            missed = calls.count { it.type == CallType.MISSED },
            newPeople = byPerson.keys.count { it !in before },
        )
    }
}
