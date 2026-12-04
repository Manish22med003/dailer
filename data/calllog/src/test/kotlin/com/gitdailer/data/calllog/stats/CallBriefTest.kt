package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CallBriefTest {
    private fun e(date: Long, type: CallType, dur: Long = 0) = CallLogEntry(date, "+1", null, type, date, dur, NumberPresentation.ALLOWED,
        null, null, null, null, null, null, null, false, true, false, false, false, null)

    @Test fun lastConversationAndMissedSince() {
        val b = CallBriefBuilder.build(listOf(e(100, CallType.OUTGOING, 300), e(200, CallType.MISSED), e(300, CallType.REJECTED), e(50, CallType.INCOMING, 60)), "Send quote\nmore")
        assertThat(b.lastTalkedAt).isEqualTo(100)
        assertThat(b.lastTalkSeconds).isEqualTo(300)
        assertThat(b.missedSince).isEqualTo(2)
        assertThat(b.note).isEqualTo("Send quote")
    }

    @Test fun unansweredOutgoingIsNotAConversation() {
        val b = CallBriefBuilder.build(listOf(e(100, CallType.OUTGOING, 0)), null)
        assertThat(b.lastTalkedAt).isNull()
        assertThat(b.isEmpty).isTrue()
    }

    @Test fun longNoteTruncated() {
        assertThat(CallBriefBuilder.build(emptyList(), "x".repeat(200)).note!!.length).isEqualTo(88)
    }
}
