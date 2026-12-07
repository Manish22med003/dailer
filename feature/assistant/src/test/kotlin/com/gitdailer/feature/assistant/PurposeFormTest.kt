package com.gitdailer.feature.assistant

import com.gitdailer.feature.assistant.OutboundRequest.Purpose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PurposeFormTest {
    @Test fun everyPurposeCanBeFilledAndSaysSomething() {
        val filled = mapOf("message" to "Parcel is at the gate", "question" to "Are you free Friday", "when" to "Tue 5 pm",
            "place" to "Clinic", "from" to "Mon 4 pm", "to" to "Wed 6 pm", "minutes" to "15", "note" to "traffic", "instructions" to "Wish him luck")
        Purpose.entries.forEach { p ->
            assertTrue(p.name, PurposeForm.ready(p, filled))
            assertTrue(p.name, PurposeForm.message(p, filled).isNotBlank())
            assertFalse(p.name, PurposeForm.ready(p, emptyMap()))
        }
    }

    @Test fun messages() {
        assertEquals("Are you free Friday?", PurposeForm.message(Purpose.ASK_QUESTION, mapOf("question" to "Are you free Friday")))
        assertEquals("I'm running about 15 minutes late. Sorry for the wait. Traffic on the bridge.",
            PurposeForm.message(Purpose.RUNNING_LATE, mapOf("minutes" to "15", "note" to "Traffic on the bridge")))
        assertEquals("I'm calling to confirm the appointment on Tue 5 pm at Clinic. Is that still fine?",
            PurposeForm.message(Purpose.CONFIRM_APPOINTMENT, mapOf("when" to "Tue 5 pm", "place" to "Clinic")))
        assertEquals("I need to move our appointment to Wed 6 pm. Does that work for you?",
            PurposeForm.message(Purpose.RESCHEDULE, mapOf("to" to "Wed 6 pm")))
    }

    @Test fun minutesMustBeANumber() {
        assertFalse(PurposeForm.ready(Purpose.RUNNING_LATE, mapOf("minutes" to "0")))
        assertFalse(PurposeForm.ready(Purpose.RUNNING_LATE, mapOf("minutes" to "soon")))
        assertTrue(PurposeForm.ready(Purpose.RUNNING_LATE, mapOf("minutes" to "10")))
    }

    @Test fun detailsOnlyHoldThePurposesFields() {
        val d = PurposeForm.details(Purpose.RUNNING_LATE, mapOf("minutes" to " 10 ", "question" to "x", "note" to ""))
        assertEquals(mapOf("minutes" to "10"), d)
        val j = OutboundRequest("+911", null, Purpose.RUNNING_LATE, "m", false, false, d).toJson()
        assertEquals("10", j.getJSONObject("details").getString("minutes"))
    }

    @Test fun replyDefaults() {
        assertTrue(PurposeForm.replyByDefault(Purpose.ASK_QUESTION))
        assertFalse(PurposeForm.replyByDefault(Purpose.RUNNING_LATE))
    }
}
