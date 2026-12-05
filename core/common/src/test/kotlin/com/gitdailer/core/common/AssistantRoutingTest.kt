package com.gitdailer.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AssistantRoutingTest {
    private val stranger = RoutingFacts("sim1", hidden = false, emergency = false, favourite = false, alwaysRing = false,
        inContacts = false, seenBefore = false, inCall = false)
    private val on = RoutingSwitches(enabled = true, busySims = setOf("sim1"))

    @Test fun defaultsNeverRedirect() {
        val all = listOf(true, false)
        for (h in all) for (e in all) for (fav in all) for (a in all) for (c in all) for (seen in all) for (call in all)
            assertThat(AssistantRouting.shouldRedirect(RoutingSwitches(), RoutingFacts("sim1", h, e, fav, a, c, seen, call))).isFalse()
    }

    @Test fun needsBusyForwardingOnThatSim() {
        val s = on.copy(firstTime = true, unknown = true, waiting = true)
        assertThat(AssistantRouting.shouldRedirect(s.copy(busySims = emptySet()), stranger)).isFalse()
        assertThat(AssistantRouting.shouldRedirect(s, stranger.copy(simKey = "sim2"))).isFalse()
        assertThat(AssistantRouting.shouldRedirect(s.copy(enabled = false), stranger)).isFalse()
        assertThat(AssistantRouting.shouldRedirect(s, stranger)).isTrue()
    }

    @Test fun firstTimeCallers() {
        val s = on.copy(firstTime = true)
        assertThat(AssistantRouting.shouldRedirect(s, stranger)).isTrue()
        assertThat(AssistantRouting.shouldRedirect(s, stranger.copy(seenBefore = true))).isFalse()
        assertThat(AssistantRouting.shouldRedirect(s, stranger.copy(inContacts = true))).isFalse()
    }

    @Test fun unknownNumbers() {
        val s = on.copy(unknown = true)
        assertThat(AssistantRouting.shouldRedirect(s, stranger.copy(seenBefore = true))).isTrue()
        assertThat(AssistantRouting.shouldRedirect(s, stranger.copy(inContacts = true))).isFalse()
    }

    @Test fun waitingCalls() {
        val s = on.copy(waiting = true)
        val friend = stranger.copy(inContacts = true, seenBefore = true)
        assertThat(AssistantRouting.shouldRedirect(s, friend.copy(inCall = true))).isTrue()
        assertThat(AssistantRouting.shouldRedirect(s, friend)).isFalse()
    }

    @Test fun neverEmergencyFavouriteOrAlwaysRing() {
        val s = on.copy(waiting = true, firstTime = true, unknown = true)
        val c = stranger.copy(inCall = true)
        assertThat(AssistantRouting.shouldRedirect(s, c.copy(emergency = true))).isFalse()
        assertThat(AssistantRouting.shouldRedirect(s, c.copy(favourite = true))).isFalse()
        assertThat(AssistantRouting.shouldRedirect(s, c.copy(alwaysRing = true))).isFalse()
    }
}
