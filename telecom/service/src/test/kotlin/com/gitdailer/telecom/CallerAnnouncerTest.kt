package com.gitdailer.telecom

import com.gitdailer.core.model.RuleAction
import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallerAnnouncerTest {
    private fun call(name: String? = null, key: String? = null, state: CallState = CallState.RINGING, protection: RuleAction? = null, cnap: String? = null) =
        CallSnapshot(id = "1", state = state, isIncoming = true, number = "+919800000000", isHidden = false,
            displayName = name, lookupKey = key, protection = protection, networkName = cnap)

    @Test fun contactNameIsSpoken() =
        assertEquals("Call from Asha", CallerAnnouncer.phrase(call("Asha", "k"), "an unknown number", "Call from %1\$s"))

    @Test fun unknownNumber() =
        assertEquals("Call from an unknown number", CallerAnnouncer.phrase(call(), "an unknown number", "Call from %1\$s"))

    @Test fun networkNameWhenNotAContact() =
        assertEquals("Call from ACME Bank", CallerAnnouncer.phrase(call(cnap = "ACME Bank"), "an unknown number", "Call from %1\$s"))

    @Test fun quietForSilencedOrAnswered() {
        assertNull(CallerAnnouncer.phrase(call("Asha", "k", protection = RuleAction.SILENCE), "x", "%1\$s"))
        assertNull(CallerAnnouncer.phrase(call("Asha", "k", state = CallState.ACTIVE), "x", "%1\$s"))
    }
}
