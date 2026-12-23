package com.gitdailer.feature.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AutoStatusTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 12, 8, 23, 30, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun hoursAcrossMidnight() {
        assertTrue(AutoStatus.inHours(23 * 60 + 30, 23 * 60, 7 * 60))
        assertTrue(AutoStatus.inHours(3 * 60, 23 * 60, 7 * 60))
        assertFalse(AutoStatus.inHours(7 * 60, 23 * 60, 7 * 60))
        assertTrue(AutoStatus.inHours(14 * 60, 13 * 60, 15 * 60))
        assertFalse(AutoStatus.inHours(10, 10, 10))
    }

    @Test fun dndCountsOnlyAtNight() {
        assertTrue(AutoStatus.sleeping(22 * 60, 23 * 60, 7 * 60, dndOn = true))
        assertFalse(AutoStatus.sleeping(15 * 60, 23 * 60, 7 * 60, dndOn = true))
        assertFalse(AutoStatus.sleeping(22 * 60, 23 * 60, 7 * 60, dndOn = false))
    }

    @Test fun drivingBeatsMeetingBeatsSleeping() {
        assertEquals(Availability.DRIVING, AutoStatus.pick(true, now + 3_600_000, true, 7 * 60, now, zone)?.availability)
        // Owner decision (17 Dec 2026): the calendar status says busy, not "in a meeting".
        assertEquals(Availability.BUSY, AutoStatus.pick(false, now + 3_600_000, true, 7 * 60, now, zone)?.availability)
        val s = AutoStatus.pick(false, null, true, 7 * 60, now, zone)
        assertEquals(Availability.SLEEPING, s?.availability)
        assertEquals("after 7:00 AM", s?.backOn)
        assertNull(AutoStatus.pick(false, null, false, 7 * 60, now, zone))
    }

    private val today = java.time.LocalDate.of(2026, 12, 21) // a Monday

    private fun pc(state: String, backOn: java.time.LocalDate?, label: String? = null) =
        com.gitdailer.data.local.PocketCalContract.Status(state, label, backOn?.minusDays(1), backOn, "pocketcal")

    @Test fun pocketCalAwayStates() {
        assertEquals(AutoStatus.Pick(Availability.OUT_OF_OFFICE, "on Friday"), AutoStatus.away(pc("leave", today.plusDays(4)), today))
        assertEquals(AutoStatus.Pick(Availability.TRAVELLING, "tomorrow"), AutoStatus.away(pc("travel", today.plusDays(1)), today))
        // The holiday's name is never used: only the state and the date.
        val h = AutoStatus.away(pc("holiday", today.plusDays(10), label = "Christmas"), today)
        assertEquals(AutoStatus.Pick(Availability.ON_HOLIDAY, "on 31 December"), h)
        assertFalse(h!!.backOn.contains("Christmas"))
        assertEquals("", AutoStatus.away(pc("leave", null), today)?.backOn)
        assertNull(AutoStatus.away(pc("working", null), today))
        assertNull(AutoStatus.away(pc("weekend", today.plusDays(1)), today))
        assertNull(AutoStatus.away(null, today))
    }

    @Test fun backOnDayWords() {
        assertEquals("", AutoStatus.backOnDay(today, today))
        assertEquals("", AutoStatus.backOnDay(today.minusDays(2), today))
        assertEquals("on Sunday", AutoStatus.backOnDay(today.plusDays(6), today))
        assertEquals("on 28 December", AutoStatus.backOnDay(today.plusDays(7), today))
        assertTrue(AutoStatus.backOnDay(java.time.LocalDate.of(2026, 9, 30), java.time.LocalDate.of(2026, 9, 1)).length <= AssistantProfile.MAX_BACK_ON)
    }

    @Test fun drivingBeatsAwayBeatsMeetingAndSleeping() {
        val away = AutoStatus.away(pc("leave", today.plusDays(2)), today)
        assertEquals(Availability.DRIVING, AutoStatus.pick(true, now + 3_600_000, true, 7 * 60, now, zone, away)?.availability)
        assertEquals(away, AutoStatus.pick(false, now + 3_600_000, true, 7 * 60, now, zone, away))
        assertEquals(Availability.BUSY, AutoStatus.pick(false, now + 3_600_000, true, 7 * 60, now, zone, null)?.availability)
    }
}
