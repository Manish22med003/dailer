package com.gitdailer.domain.protection

import com.gitdailer.core.model.ProtectionSettings
import com.gitdailer.core.model.ReasonCode
import com.gitdailer.core.model.RuleAction
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SpamScorerTest {
    private fun facts(
        lineType: LineType = LineType.MOBILE, own: Boolean = false, intl: Boolean = false, reports: Int = 0,
        short: Int = 0, unanswered: Int = 0, real: Int = 0, before: Boolean = false, minute: Int = 12 * 60,
        verification: Verification = Verification.NOT_VERIFIED, inContacts: Boolean = false,
    ) = CallFacts("+15550100", "+15550100", isHidden = false, inContacts = inContacts, hasCalledBefore = before, minuteOfDay = minute,
        lineType = lineType, looksLikeOwnNumber = own, isInternational = intl, reportsSamePrefix = reports,
        recentShortCalls = short, unansweredBefore = unanswered, realConversations = real, verification = verification)

    @Test fun ordinaryFirstTimeMobileCaller_isNotSpam() {
        assertThat(SpamScorer.score(facts()).probability).isLessThan(SpamScorer.WARN_THRESHOLD)
    }

    @Test fun spoofedLookalike_firstContact_isSpam() {
        val s = SpamScorer.score(facts(own = true, minute = 23 * 60 + 30))
        assertThat(s.probability).isAtLeast(SpamScorer.WARN_THRESHOLD)
        assertThat(s.features).contains(SpamScorer.Feature.LOOKS_LIKE_OWN_NUMBER)
    }

    @Test fun premiumRate_isSpam() {
        assertThat(SpamScorer.score(facts(lineType = LineType.PREMIUM_RATE)).probability).isAtLeast(SpamScorer.WARN_THRESHOLD)
    }

    @Test fun realConversationHistory_overridesSuspiciousSignals() {
        assertThat(SpamScorer.score(facts(intl = true, lineType = LineType.VOIP, before = true, real = 3)).probability).isLessThan(0.3)
    }

    @Test fun contactsAreNeverScored() {
        assertThat(SpamScorer.score(facts(lineType = LineType.PREMIUM_RATE, inContacts = true)).probability).isEqualTo(0.0)
    }

    @Test fun engine_warnsButNeverBlocks_onSpamScore() {
        val v = ProtectionEngine.evaluate(facts(own = true, reports = 1, short = 3), emptyList(), ProtectionSettings())
        assertThat(v.action).isEqualTo(RuleAction.WARN)
        assertThat(v.reasons.map { it.code }).contains(ReasonCode.LIKELY_SPAM)
        val off = ProtectionEngine.evaluate(facts(own = true, reports = 1), emptyList(), ProtectionSettings(spamGuard = false))
        assertThat(off.reasons.map { it.code }).doesNotContain(ReasonCode.LIKELY_SPAM)
    }
}
