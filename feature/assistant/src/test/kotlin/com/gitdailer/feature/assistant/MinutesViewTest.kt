package com.gitdailer.feature.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MinutesViewTest {
    @Test fun detailedFromNewFields() {
        val c = AssistantJson.config("""{"minutes_left":93,"minutes_included":100,"minutes_bonus":30,"minutes_total":130,"minutes_used":37}""")
        val v = MinutesView.of(c) as MinutesView.Detailed
        assertEquals(MinutesView.Detailed(37, 130, 93, 100, 30), v)
        assertEquals(37f / 130f, v.progress, 0.0001f)
    }

    @Test fun leftComputedWhenMissing() {
        val v = MinutesView.of(AssistantJson.config("""{"minutes_total":130,"minutes_used":140}"""))
        assertEquals(0, MinutesView.left(v!!))
    }

    @Test fun unlimited() {
        assertEquals(MinutesView.Unlimited, MinutesView.of(AssistantJson.config("""{"minutes_unlimited":true,"minutes_left":5}""")))
    }

    @Test fun fallsBackToMinutesLeft() {
        assertEquals(MinutesView.LeftOnly(12), MinutesView.of(AssistantJson.config("""{"minutes_left":12}""")))
        assertNull(MinutesView.of(AssistantJson.config("""{"status":"active"}""")))
        assertNull(MinutesView.of(null))
    }
}
