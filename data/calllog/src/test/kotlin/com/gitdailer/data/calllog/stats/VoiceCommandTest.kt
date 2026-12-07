package com.gitdailer.data.calllog.stats

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandTest {
    @Test fun calls() {
        assertEquals(VoiceCommand.Call("mom"), VoiceCommand.parse("Call Mom"))
        assertEquals(VoiceCommand.Call("rahul sharma"), VoiceCommand.parse("please call Rahul Sharma now."))
        assertEquals(VoiceCommand.Call("papa"), VoiceCommand.parse("Papa ko call karo"))
    }

    @Test fun messagesInsightsAndSearch() {
        assertEquals(VoiceCommand.Message("priya"), VoiceCommand.parse("text Priya"))
        assertEquals(VoiceCommand.Insights, VoiceCommand.parse("who should I call today?"))
        assertEquals(VoiceCommand.Search("missed calls yesterday"), VoiceCommand.parse("missed calls yesterday"))
    }

    @Test fun matchesNames() {
        val names = listOf("Rahul Sharma", "Mom", "Priya Singh")
        assertEquals("Mom", VoiceCommand.match("mom", names))
        assertEquals("Rahul Sharma", VoiceCommand.match("rahul", names))
        assertEquals("Priya Singh", VoiceCommand.match("singh", names))
    }
}
