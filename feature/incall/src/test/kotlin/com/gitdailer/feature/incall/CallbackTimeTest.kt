package com.gitdailer.feature.incall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CallbackTimeTest {
    private val now = ZonedDateTime.of(2026, 12, 8, 14, 0, 0, 0, ZoneId.of("Asia/Kolkata"))
    private val min = 60_000L

    @Test fun parsesPromises() {
        assertEquals(10 * min, CallbackTime.remindIn("I'll call you back in 10 min", now))
        assertEquals(60 * min, CallbackTime.remindIn("In a meeting, will call in an hour", now))
        assertEquals(120 * min, CallbackTime.remindIn("call you in 2 hours", now))
        assertEquals(3 * 60 * min, CallbackTime.remindIn("I'll call after 5 pm", now))
        assertEquals(19 * 60 * min, CallbackTime.remindIn("call you at 9 am", now))
        assertEquals(30 * min, CallbackTime.remindIn("I'll call you right back.", now))
        assertEquals(30 * min, CallbackTime.remindIn("Can't talk now, call you later", now))
    }

    @Test fun noPromiseNoReminder() {
        assertNull(CallbackTime.remindIn("Can't talk now. What's up?", now))
        assertNull(CallbackTime.remindIn("Please text me", now))
    }
}
