package com.gitdailer.feature.calls.keypad

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ContextRankTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(day: Int, hour: Int) = ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val now = at(7, 9) // Monday 9:00

    @Test fun callsAtTheSameTimeOfDayRankAboveOtherTimes() {
        val mornings = listOf(at(1, 9), at(2, 9), at(3, 10), at(4, 9)) // weekday mornings
        val evenings = listOf(at(1, 20), at(2, 21), at(3, 20), at(4, 21))
        assertThat(ContextRank.score(mornings, now, zone)).isAtLeast(ContextRank.MIN_SCORE)
        assertThat(ContextRank.score(evenings, now, zone)).isEqualTo(0.0)
    }

    @Test fun oldAndFutureCallsDoNotCount() {
        assertThat(ContextRank.score(listOf(now - 100L * 86_400_000, now + 3_600_000), now, zone)).isEqualTo(0.0)
    }
}
