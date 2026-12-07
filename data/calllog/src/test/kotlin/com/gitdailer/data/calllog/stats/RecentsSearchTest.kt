package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class RecentsSearchTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 12, 7, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val hour = 3_600_000L

    @Test fun plainNamesStayPlain() {
        assertNull(RecentsSearch.parse("Rahul", now, zone))
        assertNull(RecentsSearch.parse("98765", now, zone))
    }

    @Test fun missedYesterday() {
        val f = RecentsSearch.parse("missed calls yesterday", now, zone)!!
        assertEquals(CallType.MISSED, f.type)
        assertTrue(f.words.isEmpty())
        assertTrue(f.matches("Mom", "+919800000000", CallType.MISSED, now - 20 * hour, 0, true))
        assertFalse(f.matches("Mom", "+919800000000", CallType.MISSED, now - 2 * hour, 0, true))
        assertFalse(f.matches("Mom", "+919800000000", CallType.INCOMING, now - 20 * hour, 60, true))
    }

    @Test fun bankLastWeek() {
        val f = RecentsSearch.parse("calls from the bank last week", now, zone)!!
        assertTrue(f.bank)
        val lastWeek = now - 7 * 24 * hour
        assertTrue(f.matches("HDFC Bank", "+912212345678", CallType.INCOMING, lastWeek, 30, true))
        assertTrue(f.matches("+91 1600 123 456", "16001234567", CallType.INCOMING, lastWeek, 30, false))
        assertFalse(f.matches("Rahul", "+919800000000", CallType.INCOMING, lastWeek, 30, true))
        assertFalse(f.matches("HDFC Bank", "+912212345678", CallType.INCOMING, now, 30, true))
    }

    @Test fun durationAndNameWords() {
        val f = RecentsSearch.parse("Rahul longer than 10 min", now, zone)
        assertNotNull(f)
        assertEquals(600L, f!!.minSeconds)
        assertEquals(listOf("rahul"), f.words)
        assertTrue(f.matches("Rahul Sharma", "1", CallType.OUTGOING, now, 900, true))
        assertFalse(f.matches("Rahul Sharma", "1", CallType.OUTGOING, now, 300, true))
        assertFalse(f.matches("Priya", "1", CallType.OUTGOING, now, 900, true))
    }

    @Test fun unknownToday() {
        val f = RecentsSearch.parse("unknown numbers today", now, zone)!!
        assertTrue(f.matches("+91 98000 00000", "1", CallType.INCOMING, now - hour, 10, false))
        assertFalse(f.matches("Mom", "1", CallType.INCOMING, now - hour, 10, true))
    }
}
