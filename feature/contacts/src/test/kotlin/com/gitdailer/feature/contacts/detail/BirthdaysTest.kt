package com.gitdailer.feature.contacts.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class BirthdaysTest {
    private val today = LocalDate.of(2026, 12, 7)

    @Test fun todayTomorrowAndAWeek() {
        assertEquals(0, Birthdays.daysUntil(listOf("1990-12-07"), today))
        assertEquals(1, Birthdays.daysUntil(listOf("--12-08"), today))
        assertEquals(7, Birthdays.daysUntil(listOf("1985-12-14"), today))
    }

    @Test fun wrapsToNextYearAndPicksNearest() {
        assertEquals(359, Birthdays.daysUntil(listOf("2000-12-01"), today))
        assertEquals(3, Birthdays.daysUntil(listOf("2000-12-01", "--12-10"), today))
        assertEquals(5, Birthdays.daysUntil(listOf("1999-01-01"), LocalDate.of(2026, 12, 27)))
    }

    @Test fun unreadableIsNull() {
        assertNull(Birthdays.daysUntil(emptyList(), today))
        assertNull(Birthdays.daysUntil(listOf("soon"), today))
    }
}
