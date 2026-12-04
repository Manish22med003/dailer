package com.gitdailer.telecom

import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AfterCallPromptTest {
    private val end = 1_000_000L
    private fun call(talkMs: Long? = 60_000, lookup: String? = "lk", emergency: Boolean = false, voicemail: Boolean = false, conf: Boolean = false) =
        CallSnapshot(id = "1", state = CallState.DISCONNECTED, isIncoming = true, number = "+12025550123", isHidden = false,
            isEmergency = emergency, isVoicemail = voicemail, isConference = conf, lookupKey = lookup,
            connectedAtMillis = talkMs?.let { end - it })

    @Test fun realConversationWithContact() = assertThat(AfterCallPrompt.shouldOffer(call(), end)).isTrue()
    @Test fun neverAnswered() = assertThat(AfterCallPrompt.shouldOffer(call(talkMs = null), end)).isFalse()
    @Test fun tooShort() = assertThat(AfterCallPrompt.shouldOffer(call(talkMs = 8_000), end)).isFalse()
    @Test fun unknownNumber() = assertThat(AfterCallPrompt.shouldOffer(call(lookup = null), end)).isFalse()
    @Test fun specialCalls() {
        assertThat(AfterCallPrompt.shouldOffer(call(emergency = true), end)).isFalse()
        assertThat(AfterCallPrompt.shouldOffer(call(voicemail = true), end)).isFalse()
        assertThat(AfterCallPrompt.shouldOffer(call(conf = true), end)).isFalse()
    }
}
