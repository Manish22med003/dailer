package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ContactAskTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 12, 7, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val day = 86_400_000L
    private var id = 0L
    private fun c(type: CallType, ago: Long, dur: Long) =
        CallLogEntry(++id, "+919800000000", null, type, now - ago, dur, NumberPresentation.ALLOWED, null, null, "Mom", null, null, null, null, false, true, false, false, false, null)

    private val calls = listOf(c(CallType.OUTGOING, day, 600), c(CallType.INCOMING, 3 * day, 1200), c(CallType.MISSED, 2 * day, 0))

    @Test fun lastCall() = assertEquals("Your last call with Mom was on Sun 6 Dec, 10 min.", ContactAsk.answer("when did I last talk?", "Mom", calls, now, zone))

    @Test fun talkTime() = assertEquals("You talked to Mom for 30 min, over 2 calls.", ContactAsk.answer("how long did we talk", "Mom", calls, now, zone))

    @Test fun missedCount() = assertEquals("1 missed call with Mom.", ContactAsk.answer("how many missed calls", "Mom", calls, now, zone))

    /** More calls than the 50 the history list shows: totals must still cover all of them. */
    @Test fun totalsCoverMoreThanFiftyCalls() {
        // 79 one-minute calls, newest first, and one two-hour call that is the oldest of all.
        val many = (1..79).map { c(CallType.OUTGOING, it * 3_600_000L, 60) } + c(CallType.INCOMING, 80 * 3_600_000L, 7200)
        assertEquals("You talked to Mom for 3 h 19 min, over 80 calls.", ContactAsk.answer("how long did we talk", "Mom", many, now, zone))
        assertEquals("80 calls with Mom, 3 h 19 min of talking.", ContactAsk.answer("how many calls", "Mom", many, now, zone))
        assertEquals("Your longest call with Mom was 2 h 0 min, on Fri 4 Dec.", ContactAsk.answer("longest call", "Mom", many, now, zone))
    }

    @Test fun notesGoToAi() {
        assertNull(ContactAsk.answer("what did we agree about the rent?", "Mom", calls, now, zone))
        assertNotNull(ContactAsk.prompt("what did we agree about the rent?", "Mom", calls, listOf("Rent due on 5th"), now, zone))
    }
}
