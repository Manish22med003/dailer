package com.gitdailer.data.local.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class FollowUpsTest {
    private val now = ZonedDateTime.of(2026, 12, 4, 15, 0, 0, 0, ZoneId.of("Asia/Kolkata"))

    @Test fun explicitTimeKeepsReason() {
        val f = FollowUps.fromRules("Good chat. Call her back tomorrow at 5 to send the quote.", now)!!
        assertTrue(f.timeGiven)
        assertEquals("Send the quote", f.reason)
    }

    @Test fun taskWithoutTimeSuggestsTomorrow() {
        val f = FollowUps.fromRules("Need to confirm the visit on site", now)!!
        assertFalse(f.timeGiven)
        assertEquals(FollowUps.defaultTime(now), f.dueAt)
    }

    @Test fun plainNoteHasNoFollowUp() {
        assertNull(FollowUps.fromRules("Talked about the weather", now))
    }

    @Test fun parsesAiLines() {
        val out = FollowUps.parseAi("- Send the quote | tomorrow at 5 pm\nConfirm Tuesday visit | none\nnone", now)
        assertEquals(2, out.size)
        assertTrue(out[0].timeGiven)
        assertFalse(out[1].timeGiven)
        assertTrue(out.all { it.fromAi })
    }

    @Test fun rejectsJunk() {
        assertTrue(FollowUps.parseAi("none", now).isEmpty())
        assertTrue(FollowUps.parseAi(null, now).isEmpty())
        assertNotNull(FollowUps.reasonOf("check the invoice"))
    }
}
