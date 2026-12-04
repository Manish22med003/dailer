package com.gitdailer.data.local.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallMinutesTest {
    private val segs = listOf("Hello", "Hi, it's Asha", "Can you send the quote", "Sure, by Friday")

    @Test fun alternatesFromFirstSpeaker() {
        val t = CallMinutes.alternate(segs, youSpeakFirst = true)
        assertTrue(t[0].mine); assertFalse(t[1].mine); assertTrue(t[2].mine)
    }

    @Test fun appliesModelSpeakers() {
        val fallback = CallMinutes.alternate(segs, youSpeakFirst = true)
        val out = CallMinutes.applySpeakers("1: me\n2: them\n3: them\n4: me", fallback)
        assertFalse(out[2].mine)
        assertTrue(out[3].mine)
        assertEquals(fallback, CallMinutes.applySpeakers(null, fallback))
    }

    @Test fun parsesSummaryAndActions() {
        val (summary, actions) = CallMinutes.parseSummary("Summary: Asha asked for a quote.\n- send the quote by Friday\n- call back Monday")
        assertEquals("Asha asked for a quote.", summary)
        assertEquals(listOf("Send the quote by Friday", "Call back Monday"), actions)
        assertNull(CallMinutes.parseSummary("").first)
    }

    @Test fun noteHasTranscript() {
        val m = Minutes(CallMinutes.alternate(segs, true), "Quote requested.", listOf("Send quote"))
        val n = CallMinutes.noteText("Asha", "4 Dec", m)
        assertTrue(n.contains("Asha: Hi, it's Asha"))
        assertTrue(n.contains("speakers guessed"))
        assertTrue(n.contains("• Send quote"))
    }
}
