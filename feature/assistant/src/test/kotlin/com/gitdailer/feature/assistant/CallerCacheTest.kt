package com.gitdailer.feature.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CallerCacheTest {
    private fun m(id: String, caller: String, at: String, summary: String?, outbound: Boolean = false) = AssistantMessage(
        id = id, caller = caller, agentNumber = null, startedAt = at, durationS = 30, callerName = null, reason = "reason $id",
        callbackTime = "after 5 pm", urgent = false, transcript = listOf(TranscriptTurn(false, "hello this is the bank"), TranscriptTurn(true, "ok")),
        outbound = outbound, category = "delivery", summary = summary,
    )

    @Test fun newestInboundForNumber() {
        val list = listOf(
            m("a", "+919876543210", "2026-12-01T10:00:00Z", "old"),
            m("b", "09876543210", "2026-12-05T10:00:00Z", "new"),
            m("c", "+919876543210", "2026-12-07T10:00:00Z", "asked by owner", outbound = true),
            m("d", "+911111111111", "2026-12-08T10:00:00Z", "other"),
        )
        val c = CallerCache.find(list, "98765 43210")!!
        assertEquals("new", c.note)
        assertEquals("delivery", c.category)
        assertEquals("hello this is the bank", c.callerText)
        assertEquals("after 5 pm", c.callbackTime)
        assertNull(CallerCache.find(list, "123"))
    }

    @Test fun fallsBackToReasonAndRoundTrips() {
        val list = listOf(m("a", "+919876543210", "2026-12-01T10:00:00Z", null))
        assertEquals("reason a", CallerCache.find(list, "+919876543210")?.note)
        val decoded = CallerCache.decodeFind(CallerCache.encode(list), "9876543210")
        assertEquals(CallerCache.find(list, "9876543210"), decoded)
        assertNull(CallerCache.decodeFind("not json", "9876543210"))
    }
}
