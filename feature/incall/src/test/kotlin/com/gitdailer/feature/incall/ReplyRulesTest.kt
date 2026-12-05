package com.gitdailer.feature.incall

import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.Capability
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** B3: OnePlus's SMS app gives calls no "respond via text" capability, which hid the whole reply list. */
class ReplyRulesTest {
    private fun ringing(caps: Set<Capability> = emptySet(), number: String = "+919800000000", hidden: Boolean = false, emergency: Boolean = false) =
        CallSnapshot("1", CallState.RINGING, isIncoming = true, number = number, isHidden = hidden, isEmergency = emergency, capabilities = caps)

    @Test fun repliesShowWithoutTelecomTextSupport() {
        assertThat(ReplyRules.canReply(ringing())).isTrue()
        assertThat(ReplyRules.telecomSends(ringing())).isFalse() // the SMS app finishes it
    }

    @Test fun telecomSendsWhenSupported() {
        assertThat(ReplyRules.telecomSends(ringing(setOf(Capability.RESPOND_VIA_TEXT)))).isTrue()
    }

    @Test fun noReplyToHiddenEmptyOrEmergency() {
        assertThat(ReplyRules.canReply(ringing(hidden = true))).isFalse()
        assertThat(ReplyRules.canReply(ringing(number = ""))).isFalse()
        assertThat(ReplyRules.canReply(ringing(emergency = true))).isFalse()
    }
}
