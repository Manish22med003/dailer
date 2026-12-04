package com.gitdailer.data.calllog.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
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
}
