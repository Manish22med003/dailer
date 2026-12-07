package com.gitdailer.data.calllog.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import java.time.ZoneId

class AiSummariesTest {
    @Test fun noFactsNoPrompt() {
        assertNull(AiSummaries.contactPrompt("Asha", emptyList(), emptyList(), 0L))
    }

    @Test fun promptHoldsNotes() {
        val p = AiSummaries.contactPrompt("Asha", emptyList(), listOf("Send the invoice by Friday"), 0L, ZoneId.of("UTC"))!!
        assertTrue(p.contains("Send the invoice by Friday"))
        assertTrue(p.contains("Asha"))
    }

    @Test fun cleanRejectsJunk() {
        assertNull(AiSummaries.clean(null))
        assertNull(AiSummaries.clean("ok"))
        assertNull(AiSummaries.clean("See https://example.com for more"))
        assertNull(AiSummaries.clean("{\"a\": 1, \"b\": 2}"))
        assertEquals("You promised to send the invoice. Call after 6.", AiSummaries.clean("\"You promised to send the invoice.\nCall after 6.\""))
    }

    private fun e(date: Long, type: CallType, dur: Long = 0) = CallLogEntry(date, "+1", null, type, date, dur, NumberPresentation.ALLOWED,
        null, null, null, null, null, null, null, false, true, false, false, false, null)

    @Test fun basicSummaryAlwaysAnswers() {
        val day = 86_400_000L
        val now = 40 * day
        val calls = listOf(e(now - day, CallType.OUTGOING, 16 * 60), e(now - 2 * day, CallType.INCOMING, 300), e(now - 3 * day, CallType.INCOMING, 120),
            e(now - 3 * day + 1000, CallType.OUTGOING, 0))
        val s = AiSummaries.basicContactSummary(calls, listOf("Call back about the flat"), now, ZoneId.of("UTC"))!!
        assertTrue(s, s.startsWith("3 conversations, 23 min in total. Last talked yesterday"))
        assertTrue(s, s.contains("You usually talk in the"))
        assertTrue(s, s.contains("1 call didn't connect this week."))
        assertTrue(s, s.contains("Latest note: “Call back about the flat”"))
        assertNull(AiSummaries.basicContactSummary(emptyList(), emptyList(), now))
        assertEquals("Latest note: “Hi there”", AiSummaries.basicContactSummary(emptyList(), listOf("Hi there"), now))
    }

    @Test fun summariseIsBulletPoints() {
        val day = 86_400_000L
        val now = 40 * day
        val calls = listOf(e(now - day, CallType.OUTGOING, 16 * 60), e(now - 2 * day, CallType.INCOMING, 300), e(now - 3 * day, CallType.INCOMING, 120))
        val b = AiSummaries.basicContactBullets(calls, listOf("Call back about the flat"), now, ZoneId.of("UTC"))!!
        val lines = b.lines()
        assertTrue(b, lines.size in 2..5)
        assertTrue(b, lines.all { it.startsWith("• ") })
        assertNull(AiSummaries.basicContactBullets(emptyList(), emptyList(), now))
        assertTrue(AiSummaries.contactBulletsPrompt("Asha", calls, emptyList(), now, ZoneId.of("UTC"))!!.contains("bullet"))
    }

    @Test fun cleanBulletsKeepsThreeToFive() {
        assertEquals("• Promised the invoice by Friday\n• Usually talks in the evening\n• Missed one call this week",
            AiSummaries.cleanBullets("Here you go:\n- Promised the invoice by Friday\n* Usually talks in the evening\n1. Missed one call this week"))
        assertEquals(5, AiSummaries.cleanBullets((1..8).joinToString("\n") { "- Point number $it here" })!!.lines().size)
        assertNull(AiSummaries.cleanBullets("Just one line of text without bullets"))
        assertNull(AiSummaries.cleanBullets(null))
        assertNull(AiSummaries.cleanBullets("- see https://x.y\n- {json: 1}"))
    }
}
