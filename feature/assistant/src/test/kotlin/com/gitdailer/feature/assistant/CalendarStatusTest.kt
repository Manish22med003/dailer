package com.gitdailer.feature.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarStatusTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, 7, h, m, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun freeWhenNoMeeting() = assertNull(CalendarStatus.busyUntil(listOf(CalendarStatus.Block(at(9), at(10))), at(11)))

    @Test fun allDayIgnored() = assertNull(CalendarStatus.busyUntil(listOf(CalendarStatus.Block(at(0), at(23, 59), allDay = true)), at(11)))

    @Test fun backToBackMeetingsChain() {
        val end = CalendarStatus.busyUntil(listOf(
            CalendarStatus.Block(at(14), at(15)),
            CalendarStatus.Block(at(15, 3), at(15, 30)),
            CalendarStatus.Block(at(16), at(17)),
        ), at(14, 20))
        assertEquals(at(15, 30), end)
        assertEquals("after 3:30 PM", CalendarStatus.backOnText(end!!, at(14, 20), zone))
    }
}
