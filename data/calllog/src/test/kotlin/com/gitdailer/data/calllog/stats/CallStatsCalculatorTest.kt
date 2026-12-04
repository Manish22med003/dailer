package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

class CallStatsCalculatorTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0) = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()
    private val now = at(2026, 12, 4, 15) // Friday
    private fun call(date: Long, key: String, type: CallType = CallType.OUTGOING, secs: Long = 60, source: String? = null, label: String = key) =
        StatCall(date, key, label, "+91$key", type, secs, source)

    @Test fun day_countsOnlyToday_andBucketsByHour() {
        val calls = listOf(
            call(at(2026, 12, 4, 9, 5), "a", secs = 120),
            call(at(2026, 12, 4, 9, 40), "b", CallType.INCOMING, 30),
            call(at(2026, 12, 4, 14), "a", CallType.MISSED, 25),
            call(at(2026, 12, 3, 23, 59), "a"), // yesterday
        )
        val s = CallStatsCalculator.compute(calls, StatsPeriod.DAY, 0, now, zone)
        assertThat(s.total).isEqualTo(3)
        assertThat(s.outgoing).isEqualTo(1)
        assertThat(s.incoming).isEqualTo(1)
        assertThat(s.missed).isEqualTo(1)
        assertThat(s.talkSeconds).isEqualTo(150) // missed ring time excluded
        assertThat(s.buckets).hasSize(24)
        assertThat(s.buckets[9].calls).isEqualTo(2)
        assertThat(s.buckets[9].seconds).isEqualTo(150)
        assertThat(s.buckets[14].calls).isEqualTo(1)
        assertThat(s.longestSeconds).isEqualTo(120)
        assertThat(s.averageSeconds).isEqualTo(75)
    }

    @Test fun week_startsOnConfiguredDay_andOffsetGoesBack() {
        val (start, end) = CallStatsCalculator.range(StatsPeriod.WEEK, 0, now, zone, DayOfWeek.MONDAY)
        assertThat(start.toLocalDate().toString()).isEqualTo("2026-11-30")
        assertThat(end.toLocalDate().toString()).isEqualTo("2026-12-07")
        val (prevStart, _) = CallStatsCalculator.range(StatsPeriod.WEEK, -1, now, zone, DayOfWeek.SUNDAY)
        assertThat(prevStart.toLocalDate().toString()).isEqualTo("2026-11-22")
        val s = CallStatsCalculator.compute(listOf(call(at(2026, 11, 30, 0, 1), "a")), StatsPeriod.WEEK, 0, now, zone)
        assertThat(s.buckets).hasSize(7)
        assertThat(s.buckets[0].calls).isEqualTo(1)
    }

    @Test fun month_andYear_bucketSizes() {
        assertThat(CallStatsCalculator.compute(emptyList(), StatsPeriod.MONTH, 0, now, zone).buckets).hasSize(31)
        assertThat(CallStatsCalculator.compute(emptyList(), StatsPeriod.MONTH, -10, now, zone).buckets).hasSize(28) // Feb 2026
        val year = CallStatsCalculator.compute(listOf(call(at(2026, 3, 15), "a"), call(at(2025, 3, 15), "a")), StatsPeriod.YEAR, 0, now, zone)
        assertThat(year.buckets).hasSize(12)
        assertThat(year.buckets[2].calls).isEqualTo(1)
        assertThat(year.total).isEqualTo(1)
    }

    @Test fun topCallers_byCountAndByTime_differ() {
        val calls = listOf(
            call(at(2026, 12, 1), "chatty", secs = 10), call(at(2026, 12, 2), "chatty", secs = 10), call(at(2026, 12, 3), "chatty", secs = 10),
            call(at(2026, 12, 2), "long", secs = 3600, label = "Mom"),
            call(at(2026, 12, 2), "ghost", CallType.MISSED, 0),
        )
        val s = CallStatsCalculator.compute(calls, StatsPeriod.MONTH, 0, now, zone)
        assertThat(s.topByCalls.first().key).isEqualTo("chatty")
        assertThat(s.topByTime.first().key).isEqualTo("long")
        assertThat(s.topByTime.first().label).isEqualTo("Mom")
        assertThat(s.topByTime.map { it.key }).doesNotContain("ghost") // no talk time
    }

    @Test fun bySource_splitsMobileAndApps() {
        val calls = listOf(call(at(2026, 12, 4, 10), "a"), call(at(2026, 12, 4, 11), "b", source = "WhatsApp"), call(at(2026, 12, 4, 12), "c", source = "WhatsApp"))
        val s = CallStatsCalculator.compute(calls, StatsPeriod.DAY, 0, now, zone)
        assertThat(s.bySource).containsExactly(null, 1, "WhatsApp", 2)
    }

    @Test fun privateNumbers_countInTotals_butNotTopCallers() {
        val s = CallStatsCalculator.compute(listOf(call(at(2026, 12, 4, 10), "", CallType.INCOMING, 40)), StatsPeriod.DAY, 0, now, zone)
        assertThat(s.total).isEqualTo(1)
        assertThat(s.topByCalls).isEmpty()
    }
}
