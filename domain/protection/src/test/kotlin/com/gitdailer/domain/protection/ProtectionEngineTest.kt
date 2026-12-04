package com.gitdailer.domain.protection

import com.gitdailer.core.model.BlockRule
import com.gitdailer.core.model.ProtectionSettings
import com.gitdailer.core.model.ReasonCode
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.model.RuleMatch
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProtectionEngineTest {
    private val noon = 12 * 60
    private fun facts(number: String = "+14155550123", hidden: Boolean = false, minute: Int = noon, block: CallFacts.() -> CallFacts = { this }) =
        CallFacts(number = number, e164 = if (hidden) null else number.takeIf { it.startsWith("+") }, isHidden = hidden, minuteOfDay = minute).block()
    private val defaults = ProtectionSettings()
    private fun eval(f: CallFacts, rules: List<BlockRule> = emptyList(), s: ProtectionSettings = defaults) = ProtectionEngine.evaluate(f, rules, s)

    @Test fun `unknown caller with defaults is allowed`() {
        assertThat(eval(facts()).action).isEqualTo(RuleAction.ALLOW)
    }

    @Test fun `second call within 3 minutes breaks through quiet hours and unknown silencing`() {
        val quiet = defaults.copy(quietHoursEnabled = true, silenceUnknown = true)
        val night = 23 * 60
        assertThat(eval(facts(minute = night), s = quiet).action).isEqualTo(RuleAction.SILENCE)
        val again = eval(facts(minute = night) { copy(calledInLast3Min = true, hasCalledBefore = true) }, s = quiet)
        assertThat(again.action).isEqualTo(RuleAction.ALLOW)
        assertThat(again.primaryReason?.code).isEqualTo(ReasonCode.REPEAT_CALL_BREAKTHROUGH)
        // Off: stays silenced.
        assertThat(eval(facts(minute = night) { copy(calledInLast3Min = true) }, s = quiet.copy(repeatCallersRing = false)).action).isEqualTo(RuleAction.SILENCE)
    }

    @Test fun `repeat calls never lift user rules or hidden silencing`() {
        val rule = BlockRule(id = 1, match = RuleMatch.PREFIX, pattern = "+1415", action = RuleAction.SILENCE)
        assertThat(eval(facts { copy(calledInLast3Min = true) }, listOf(rule)).action).isEqualTo(RuleAction.SILENCE)
        assertThat(eval(facts(hidden = true, number = "") { copy(calledInLast3Min = true) }, s = defaults.copy(silenceHidden = true)).action).isEqualTo(RuleAction.SILENCE)
    }

    @Test fun `emergency beats everything including system block`() {
        val v = eval(facts { copy(isEmergency = true, systemBlocked = true) }, listOf(BlockRule(match = RuleMatch.HIDDEN, action = RuleAction.BLOCK)))
        assertThat(v.action).isEqualTo(RuleAction.ALLOW)
        assertThat(v.primaryReason?.code).isEqualTo(ReasonCode.EMERGENCY_NUMBER)
    }

    @Test fun `disabled protection allows everything except system block`() {
        val off = defaults.copy(enabled = false, silenceUnknown = true)
        assertThat(eval(facts(), s = off).action).isEqualTo(RuleAction.ALLOW)
        assertThat(eval(facts { copy(systemBlocked = true) }, s = off).action).isEqualTo(RuleAction.BLOCK)
    }

    @Test fun `exact block rule beats contacts`() {
        val v = eval(facts { copy(inContacts = true) }, listOf(BlockRule(match = RuleMatch.EXACT, pattern = "(415) 555-0123", action = RuleAction.BLOCK)))
        assertThat(v.action).isEqualTo(RuleAction.BLOCK)
        assertThat(v.primaryReason?.code).isEqualTo(ReasonCode.USER_BLOCK_RULE)
    }

    @Test fun `contacts beat prefix block`() {
        val v = eval(facts { copy(inContacts = true) }, listOf(BlockRule(match = RuleMatch.PREFIX, pattern = "+1415", action = RuleAction.BLOCK)))
        assertThat(v.action).isEqualTo(RuleAction.ALLOW)
        assertThat(v.primaryReason?.code).isEqualTo(ReasonCode.IN_CONTACTS)
    }

    @Test fun `prefix rule with plus compares e164`() {
        val rules = listOf(BlockRule(match = RuleMatch.PREFIX, pattern = "+1 415", action = RuleAction.SILENCE))
        assertThat(eval(facts(), rules).action).isEqualTo(RuleAction.SILENCE)
        assertThat(eval(facts("+14165550123"), rules).action).isEqualTo(RuleAction.ALLOW)
    }

    @Test fun `prefix rule without plus compares raw digits`() {
        val rules = listOf(BlockRule(match = RuleMatch.PREFIX, pattern = "140", action = RuleAction.BLOCK))
        assertThat(eval(facts("1400123456"), rules).action).isEqualTo(RuleAction.BLOCK)
    }

    @Test fun `country code rule`() {
        val rules = listOf(BlockRule(match = RuleMatch.COUNTRY_CODE, pattern = "234", action = RuleAction.WARN))
        val v = eval(facts("+2348012345678"), rules)
        assertThat(v.action).isEqualTo(RuleAction.WARN)
        assertThat(v.primaryReason?.code).isEqualTo(ReasonCode.COUNTRY_RULE)
    }

    @Test fun `allow rule beats prefix block`() {
        val rules = listOf(
            BlockRule(match = RuleMatch.PREFIX, pattern = "+1415", action = RuleAction.BLOCK),
            BlockRule(match = RuleMatch.EXACT, pattern = "+14155550123", action = RuleAction.ALLOW),
        )
        assertThat(eval(facts(), rules).action).isEqualTo(RuleAction.ALLOW)
    }

    @Test fun `hidden rule and setting`() {
        assertThat(eval(facts("", hidden = true), listOf(BlockRule(match = RuleMatch.HIDDEN, action = RuleAction.BLOCK))).action).isEqualTo(RuleAction.BLOCK)
        assertThat(eval(facts("", hidden = true), s = defaults.copy(silenceHidden = true)).action).isEqualTo(RuleAction.SILENCE)
        assertThat(eval(facts(), s = defaults.copy(silenceHidden = true)).action).isEqualTo(RuleAction.ALLOW)
    }

    @Test fun `unknown callers rule does not apply to contacts or hidden`() {
        val rules = listOf(BlockRule(match = RuleMatch.UNKNOWN_CALLERS, action = RuleAction.SILENCE))
        assertThat(eval(facts(), rules).action).isEqualTo(RuleAction.SILENCE)
        assertThat(eval(facts { copy(inContacts = true) }, rules).action).isEqualTo(RuleAction.ALLOW)
        assertThat(eval(facts("", hidden = true), rules).action).isEqualTo(RuleAction.ALLOW)
    }

    @Test fun `recent outgoing call allows`() {
        val v = eval(facts { copy(recentOutgoing = true) }, s = defaults.copy(silenceUnknown = true))
        assertThat(v.primaryReason?.code).isEqualTo(ReasonCode.RECENT_OUTGOING)
    }

    @Test fun `user report blocks`() {
        assertThat(eval(facts { copy(reportedByUser = true) }).action).isEqualTo(RuleAction.BLOCK)
    }

    @Test fun `heuristics only warn never block`() {
        val v = eval(facts { copy(verification = Verification.FAILED, recentShortCalls = 5) }, s = defaults.copy(warnFirstTimeCallers = true))
        assertThat(v.action).isEqualTo(RuleAction.WARN)
        assertThat(v.reasons.map { it.code }).containsAtLeast(ReasonCode.NETWORK_VERIFICATION_FAILED, ReasonCode.REPEATED_SHORT_CALLS, ReasonCode.FIRST_TIME_CALLER)
    }

    @Test fun `most severe reason first`() {
        val v = eval(facts { copy(verification = Verification.FAILED) }, s = defaults.copy(silenceUnknown = true))
        assertThat(v.action).isEqualTo(RuleAction.SILENCE)
        assertThat(v.primaryReason?.code).isEqualTo(ReasonCode.UNKNOWN_NUMBER)
    }

    @Test fun `quiet hours wrap midnight`() {
        val s = defaults.copy(quietHoursEnabled = true, quietHoursStart = 22 * 60, quietHoursEnd = 7 * 60)
        assertThat(eval(facts(minute = 23 * 60), s = s).action).isEqualTo(RuleAction.SILENCE)
        assertThat(eval(facts(minute = 3 * 60), s = s).action).isEqualTo(RuleAction.SILENCE)
        assertThat(eval(facts(minute = 7 * 60), s = s).action).isEqualTo(RuleAction.ALLOW)
        assertThat(eval(facts(minute = 23 * 60) { copy(inContacts = true) }, s = s).action).isEqualTo(RuleAction.ALLOW)
    }

    @Test fun `scheduled rule only active in window`() {
        val rules = listOf(BlockRule(match = RuleMatch.UNKNOWN_CALLERS, action = RuleAction.SILENCE, startMinute = 9 * 60, endMinute = 17 * 60))
        assertThat(eval(facts(minute = noon), rules).action).isEqualTo(RuleAction.SILENCE)
        assertThat(eval(facts(minute = 18 * 60), rules).action).isEqualTo(RuleAction.ALLOW)
    }

    @Test fun `disabled rule ignored`() {
        assertThat(eval(facts(), listOf(BlockRule(match = RuleMatch.UNKNOWN_CALLERS, action = RuleAction.BLOCK, enabled = false))).action).isEqualTo(RuleAction.ALLOW)
    }

    @Test fun `verified passes adds info reason`() {
        val v = eval(facts { copy(verification = Verification.PASSED) })
        assertThat(v.action).isEqualTo(RuleAction.ALLOW)
        assertThat(v.primaryReason?.code).isEqualTo(ReasonCode.NETWORK_VERIFIED)
    }

    @Test fun `window edge cases`() {
        assertThat(ProtectionEngine.inWindow(100, 100, 100)).isFalse()
        assertThat(ProtectionEngine.inWindow(100, 100, 200)).isTrue()
        assertThat(ProtectionEngine.inWindow(200, 100, 200)).isFalse()
    }
}
