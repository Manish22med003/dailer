package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class WidgetFactsTest {
    private val zone = ZoneId.of("UTC")
    private val now = ZonedDateTime.of(2026, 12, 7, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val hour = 3_600_000L
    private fun e(number: String, type: CallType, at: Long, dur: Long = 0, name: String? = null) = CallLogEntry(at, number, null, type, at, dur,
        NumberPresentation.ALLOWED, null, null, name, null, null, null, null, false, true, false, false, false, null)

    @Test fun todayCounts() {
        val calls = listOf(
            e("+919800000001", CallType.MISSED, now - hour, name = "Asha"),
            e("+919800000002", CallType.MISSED, now - 2 * hour, name = "Ravi"),
            e("+919800000002", CallType.OUTGOING, now - hour, dur = 60), // Ravi was called back
            e("+911400000000", CallType.BLOCKED, now - 3 * hour),
            e("+911400000001", CallType.BLOCKED, now - 30 * hour), // yesterday
        )
        val t = WidgetFacts.today(calls, listOf(now - hour, now + 2 * hour, now + 30 * hour),
            listOf("Mom" to "1960-12-07", "Dad" to "--12-08", "Bad" to "soon"), now, zone)
        assertEquals(1, t.toCallBack)
        assertEquals(2, t.promisesDue)
        assertEquals(listOf("Mom"), t.birthdays)
        assertEquals(1, t.spamBlocked)
    }

    @Test fun latestMissedOneRowPerCallerNewestFirst() {
        val calls = listOf(
            e("+919800000001", CallType.MISSED, now - hour, name = "Asha"),
            e("+919800000001", CallType.MISSED, now - 2 * hour, name = "Asha"),
            e("+919800000003", CallType.MISSED, now - 3 * hour),
            e("+919800000002", CallType.INCOMING, now - 4 * hour, dur = 30),
            e("+919800000002", CallType.MISSED, now - 5 * hour), // talked after: not waiting
        )
        val rows = WidgetFacts.latestMissed(calls)
        assertEquals(listOf("+919800000001", "+919800000003"), rows.map { it.number })
        assertEquals(2, rows.first().times)
    }
}
