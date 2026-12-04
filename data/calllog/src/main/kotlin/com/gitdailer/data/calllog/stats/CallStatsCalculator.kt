package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

enum class StatsPeriod { DAY, WEEK, MONTH, YEAR }

/** One call as the statistics see it. [key] groups numbers of the same person; [source] is null for SIM calls, else an app label. */
data class StatCall(
    val date: Long,
    val key: String,
    val label: String,
    val number: String,
    val type: CallType,
    val durationSeconds: Long,
    val source: String? = null,
)

data class StatsBucket(val start: Long, val calls: Int, val seconds: Long)

data class TopCaller(val key: String, val label: String, val number: String, val calls: Int, val seconds: Long)

data class CallStats(
    val period: StatsPeriod,
    val start: Long,
    val endExclusive: Long,
    val total: Int,
    val incoming: Int,
    val outgoing: Int,
    val missed: Int,
    val declined: Int,
    val talkSeconds: Long,
    val longestSeconds: Long,
    val buckets: List<StatsBucket>,
    val topByCalls: List<TopCaller>,
    val topByTime: List<TopCaller>,
    /** Calls per source; the null key is mobile/SIM calls. */
    val bySource: Map<String?, Int>,
) {
    val averageSeconds: Long get() = (incoming + outgoing).let { if (it == 0) 0 else talkSeconds / it }
}

/**
 * Pure aggregation over a list of calls, so it is unit-tested without Android. [offset] moves the window
 * (0 = current period, -1 = previous one, ...). Weeks start on [firstDayOfWeek].
 */
object CallStatsCalculator {
    fun range(period: StatsPeriod, offset: Int, now: Long, zone: ZoneId, firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): Pair<ZonedDateTime, ZonedDateTime> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start: LocalDate = when (period) {
            StatsPeriod.DAY -> today.plusDays(offset.toLong())
            StatsPeriod.WEEK -> today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek)).plusWeeks(offset.toLong())
            StatsPeriod.MONTH -> today.withDayOfMonth(1).plusMonths(offset.toLong())
            StatsPeriod.YEAR -> today.withDayOfYear(1).plusYears(offset.toLong())
        }
        val end = when (period) {
            StatsPeriod.DAY -> start.plusDays(1)
            StatsPeriod.WEEK -> start.plusWeeks(1)
            StatsPeriod.MONTH -> start.plusMonths(1)
            StatsPeriod.YEAR -> start.plusYears(1)
        }
        return start.atStartOfDay(zone) to end.atStartOfDay(zone)
    }

    fun compute(
        calls: List<StatCall>,
        period: StatsPeriod,
        offset: Int,
        now: Long,
        zone: ZoneId,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        topCount: Int = 5,
    ): CallStats {
        val (start, end) = range(period, offset, now, zone, firstDayOfWeek)
        val from = start.toInstant().toEpochMilli()
        val to = end.toInstant().toEpochMilli()
        val inRange = calls.filter { it.date in from until to }

        val bucketStarts = buildList {
            var t = start
            while (t.isBefore(end)) {
                add(t)
                t = when (period) { StatsPeriod.DAY -> t.plusHours(1); StatsPeriod.YEAR -> t.plusMonths(1); else -> t.plusDays(1) }
            }
        }.map { it.toInstant().toEpochMilli() }
        val bucketCalls = IntArray(bucketStarts.size)
        val bucketSeconds = LongArray(bucketStarts.size)
        for (c in inRange) {
            val i = bucketStarts.binarySearch(c.date).let { if (it >= 0) it else -it - 2 }
            if (i in bucketStarts.indices) { bucketCalls[i]++; bucketSeconds[i] += c.talk() }
        }

        val people = inRange.filter { it.key.isNotEmpty() }.groupBy { it.key }.map { (key, list) ->
            val newest = list.maxBy { it.date }
            TopCaller(key, list.firstOrNull { it.label != it.number && it.label.isNotBlank() }?.label ?: newest.label, newest.number, list.size, list.sumOf { it.talk() })
        }
        return CallStats(
            period = period, start = from, endExclusive = to,
            total = inRange.size,
            incoming = inRange.count { it.type == CallType.INCOMING || it.type == CallType.ANSWERED_EXTERNALLY },
            outgoing = inRange.count { it.type == CallType.OUTGOING },
            missed = inRange.count { it.type == CallType.MISSED },
            declined = inRange.count { it.type == CallType.REJECTED || it.type == CallType.BLOCKED },
            talkSeconds = inRange.sumOf { it.talk() },
            longestSeconds = inRange.maxOfOrNull { it.talk() } ?: 0,
            buckets = bucketStarts.indices.map { StatsBucket(bucketStarts[it], bucketCalls[it], bucketSeconds[it]) },
            topByCalls = people.sortedWith(compareByDescending<TopCaller> { it.calls }.thenByDescending { it.seconds }).take(topCount),
            topByTime = people.filter { it.seconds > 0 }.sortedWith(compareByDescending<TopCaller> { it.seconds }.thenByDescending { it.calls }).take(topCount),
            bySource = inRange.groupingBy { it.source }.eachCount(),
        )
    }

    /** Only connected calls count toward talk time; a missed call's duration is ring time on some devices. */
    private fun StatCall.talk(): Long = if (type == CallType.INCOMING || type == CallType.OUTGOING || type == CallType.ANSWERED_EXTERNALLY) durationSeconds.coerceAtLeast(0) else 0
}
