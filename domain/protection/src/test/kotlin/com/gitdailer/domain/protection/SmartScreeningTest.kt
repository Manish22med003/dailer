package com.gitdailer.domain.protection

import com.gitdailer.core.model.Reason
import com.gitdailer.core.model.ReasonCode
import com.gitdailer.core.model.RuleAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartScreeningTest {
    private val stranger = CallFacts(number = "9876543210", e164 = "+919876543210", isHidden = false, minuteOfDay = 600)
    private val allow = Verdict(RuleAction.ALLOW, emptyList())

    @Test fun sharedListOnlyWarns() {
        val o = SmartScreening.adjust(allow, stranger, sharedSpam = true, familyMode = false, familyToAssistant = false, assistantCanTake = false, toAssistant = false)
        assertEquals(RuleAction.WARN, o.verdict.action)
        assertEquals(ReasonCode.SHARED_SPAM_LIST, o.verdict.primaryReason?.code)
        // Contacts and the user's own allow rules are untouched.
        assertEquals(allow, SmartScreening.adjust(allow, stranger.copy(inContacts = true), true, false, false, false, false).verdict)
        val allowed = Verdict(RuleAction.ALLOW, listOf(Reason(ReasonCode.USER_ALLOW_RULE)))
        assertEquals(allowed, SmartScreening.adjust(allowed, stranger, true, false, false, false, false).verdict)
        // A block stays a block.
        val block = Verdict(RuleAction.BLOCK, listOf(Reason(ReasonCode.USER_BLOCK_RULE)))
        assertEquals(block, SmartScreening.adjust(block, stranger, true, true, true, true, false).verdict)
    }

    @Test fun familyMode() {
        val silenced = SmartScreening.adjust(allow, stranger, false, familyMode = true, familyToAssistant = true, assistantCanTake = false, toAssistant = false)
        assertEquals(RuleAction.SILENCE, silenced.verdict.action)
        assertEquals(ReasonCode.FAMILY_MODE, silenced.verdict.primaryReason?.code)
        assertTrue(SmartScreening.adjust(allow, stranger, false, true, true, true, false).toAssistant)
        val contact = SmartScreening.adjust(allow, stranger.copy(inContacts = true), false, true, true, true, false)
        assertEquals(allow, contact.verdict); assertFalse(contact.toAssistant)
        assertEquals(allow, SmartScreening.adjust(allow, stranger.copy(calledInLast3Min = true), false, true, false, false, false).verdict)
        assertEquals(allow, SmartScreening.adjust(allow, stranger.copy(isEmergency = true), false, true, false, false, false).verdict)
    }

    @Test fun signals() {
        assertNull(SmartScreening.signal(allow))
        assertEquals("spam" to "spam_series", SmartScreening.signal(Verdict(RuleAction.WARN, listOf(Reason(ReasonCode.LIKELY_SPAM, "88|TELEMARKETING_SERIES")))))
        assertEquals("spam" to "scam_pattern", SmartScreening.signal(Verdict(RuleAction.SILENCE, listOf(Reason(ReasonCode.LIKELY_SPAM, "70|VOIP")))))
        assertEquals("spam" to "spam_marked", SmartScreening.signal(Verdict(RuleAction.WARN, listOf(Reason(ReasonCode.SHARED_SPAM_LIST)))))
        assertNull(SmartScreening.signal(Verdict(RuleAction.BLOCK, listOf(Reason(ReasonCode.USER_BLOCK_RULE)))))
    }
}
