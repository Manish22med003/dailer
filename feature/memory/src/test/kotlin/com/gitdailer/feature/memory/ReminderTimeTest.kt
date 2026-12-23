package com.gitdailer.feature.memory

import com.gitdailer.feature.memory.pipeline.MemoryReminders
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** When a reminder fires for a day picked in the date picker. */
class ReminderTimeTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(day: Int, hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone)
    private fun millis(t: ZonedDateTime) = t.toInstant().toEpochMilli()

    @Test fun laterDayRemindsAtTenLocal() {
        val now = at(2, 15)
        assertThat(MemoryReminders.reminderTimeFor(LocalDate.of(2026, 12, 5), now)).isEqualTo(millis(at(5, 10)))
    }

    @Test fun todayBeforeNineStillRemindsAtTen() {
        val now = at(2, 8, 30)
        assertThat(MemoryReminders.reminderTimeFor(LocalDate.of(2026, 12, 2), now)).isEqualTo(millis(at(2, 10)))
    }

    @Test fun todayAfterTenRemindsInAnHourSoItIsNeverInThePast() {
        val now = at(2, 15, 20)
        val t = MemoryReminders.reminderTimeFor(LocalDate.of(2026, 12, 2), now)
        assertThat(t).isEqualTo(millis(at(2, 16, 20)))
        assertThat(t!!).isGreaterThan(millis(now))
    }

    @Test fun todayJustBeforeTenKeepsAFullHourAhead() {
        val now = at(2, 9, 40)
        assertThat(MemoryReminders.reminderTimeFor(LocalDate.of(2026, 12, 2), now)).isEqualTo(millis(at(2, 10, 40)))
    }

    @Test fun pastDayGivesNoReminder() {
        assertThat(MemoryReminders.reminderTimeFor(LocalDate.of(2026, 12, 1), at(2, 9))).isNull()
    }
}
