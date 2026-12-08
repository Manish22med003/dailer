package com.gitdailer.domain.protection

import com.gitdailer.core.model.ReasonCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScamShieldTest {
    private val now = 1_000_000_000_000L
    private val min = 60_000L

    @Test fun transcriptPatterns() {
        assertEquals(ScamKind.DIGITAL_ARREST, ScamShield.fromText("You are under digital arrest, stay on video"))
        assertEquals(ScamKind.POLICE_CBI, ScamShield.fromText("This is CBI calling about your case"))
        assertEquals(ScamKind.COURIER_CUSTOMS, ScamShield.fromText("Your FedEx parcel is held"))
        assertEquals(ScamKind.ACCOUNT_BLOCKED, ScamShield.fromText("your account will be blocked today"))
        assertEquals(ScamKind.KYC, ScamShield.fromText("please complete KYC"))
        assertEquals(ScamKind.OTP, ScamShield.fromText("tell me the OTP you got"))
        assertNull(ScamShield.fromText("Hi, calling about dinner tonight"))
        assertNull(ScamShield.fromText("the hotpot place"))  // "otp" inside a word is not a hit
        assertNull(ScamShield.fromText(null))
    }

    @Test fun koveSmsWithinADay() {
        val w = ScamShield.assess(now, false, emptyList(), listOf(ScamClue("scam", "fake_kyc", now - 10 * min, true)), null, false)
        assertEquals(ScamWarning(ScamKind.KYC, 10, true), w)
        assertNull(ScamShield.assess(now, false, emptyList(), listOf(ScamClue("scam", "fake_kyc", now - 25 * 60 * min, true)), null, false))
    }

    @Test fun otpThenStrangerCalls() {
        val clue = ScamClue("otp_recent", "otp_request", now - 3 * min, true)
        assertEquals(ScamKind.OTP, ScamShield.assess(now, false, emptyList(), listOf(clue), null, false)?.kind)
        assertNull(ScamShield.assess(now, true, emptyList(), listOf(clue), null, false))
        assertNull(ScamShield.assess(now, false, emptyList(), listOf(clue.copy(at = now - 11 * min)), null, false))
    }

    @Test fun contactsOnlyWarnOnRealScamSignals() {
        assertNull(ScamShield.assess(now, true, listOf(ReasonCode.LIKELY_SPAM), emptyList(), null, true))
        assertEquals(ScamKind.POLICE_CBI, ScamShield.assess(now, true, emptyList(), emptyList(), "police case", false)?.kind)
    }

    @Test fun blockedInKove() {
        val w = ScamShield.assess(now, false, emptyList(), listOf(ScamClue("blocked", "blocked_in_kove", now - 5 * 24 * 60 * min, true)), null, true)
        assertEquals(ScamKind.BLOCKED_IN_KOVE, w?.kind)
        // Our own blocks aren't repeated back as a warning; contacts are left alone.
        assertNull(ScamShield.assess(now, false, emptyList(), listOf(ScamClue("blocked", "user_blocked", now, false)), null, false))
        assertNull(ScamShield.assess(now, true, emptyList(), listOf(ScamClue("blocked", "blocked_in_kove", now, true)), null, false))
    }

    @Test fun sharedListAndSpam() {
        assertEquals(ScamKind.SHARED_SPAM, ScamShield.assess(now, false, emptyList(), emptyList(), null, true)?.kind)
        assertEquals(ScamKind.SPAM_CALLER, ScamShield.assess(now, false, listOf(ReasonCode.LIKELY_SPAM), emptyList(), null, false)?.kind)
        assertNull(ScamShield.assess(now, false, emptyList(), emptyList(), null, false))
    }

    @Test fun familyGate() {
        assertEquals(FamilyGate.Route.RING, FamilyGate.route(false, false, false, false, false))
        assertEquals(FamilyGate.Route.RING, FamilyGate.route(true, true, false, false, false))
        assertEquals(FamilyGate.Route.RING, FamilyGate.route(true, false, true, false, false))
        assertEquals(FamilyGate.Route.RING, FamilyGate.route(true, false, false, true, false))
        assertEquals(FamilyGate.Route.ASSISTANT, FamilyGate.route(true, false, false, false, true))
        assertEquals(FamilyGate.Route.SILENCE, FamilyGate.route(true, false, false, false, false))
    }
}
