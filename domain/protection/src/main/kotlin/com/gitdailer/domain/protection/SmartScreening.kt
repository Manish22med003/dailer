package com.gitdailer.domain.protection

import com.gitdailer.core.model.Reason
import com.gitdailer.core.model.ReasonCode
import com.gitdailer.core.model.RuleAction

/**
 * 1.3 additions on top of [ProtectionEngine]'s verdict, kept apart so the engine stays as it was.
 * Pure, so the rules are tested.
 */
object SmartScreening {
    data class Outcome(val verdict: Verdict, val toAssistant: Boolean)

    /**
     * - The shared spam list can only turn a ringing, unsaved caller into a warning (never silence or block).
     * - Family mode (Pro): unsaved callers don't ring; they go to the assistant when it can take them, else are silenced.
     */
    fun adjust(
        v: Verdict,
        facts: CallFacts,
        sharedSpam: Boolean,
        familyMode: Boolean,
        familyToAssistant: Boolean,
        assistantCanTake: Boolean,
        toAssistant: Boolean,
    ): Outcome {
        var verdict = v
        if (sharedSpam && verdict.action == RuleAction.ALLOW && !facts.inContacts && !facts.isEmergency && verdict.reasons.none { it.code == ReasonCode.USER_ALLOW_RULE || it.code == ReasonCode.RECENT_OUTGOING }) {
            verdict = Verdict(RuleAction.WARN, listOf(Reason(ReasonCode.SHARED_SPAM_LIST)) + verdict.reasons)
        }
        if (verdict.action == RuleAction.ALLOW || verdict.action == RuleAction.WARN) {
            val alwaysRing = verdict.reasons.any { it.code == ReasonCode.USER_ALLOW_RULE || it.code == ReasonCode.RECENT_OUTGOING || it.code == ReasonCode.EMERGENCY_NUMBER }
            when (FamilyGate.route(familyMode, facts.inContacts || alwaysRing, facts.isEmergency, facts.calledInLast3Min, familyToAssistant && assistantCanTake)) {
                FamilyGate.Route.ASSISTANT -> return Outcome(Verdict(verdict.action, listOf(Reason(ReasonCode.FAMILY_MODE)) + verdict.reasons), true)
                FamilyGate.Route.SILENCE -> return Outcome(Verdict(RuleAction.SILENCE, listOf(Reason(ReasonCode.FAMILY_MODE)) + verdict.reasons), false)
                FamilyGate.Route.RING -> Unit
            }
        }
        return Outcome(verdict, toAssistant)
    }

    /**
     * What to remember for the other app (Kove) about this call: (verdict, reason_code) in the shared contract's
     * words, or null. Blocks and the user's own spam marks are read from their own tables, so they aren't repeated.
     */
    fun signal(v: Verdict): Pair<String, String>? {
        val codes = v.reasons.map { it.code }
        return when {
            v.action == RuleAction.ALLOW -> null
            ReasonCode.LIKELY_SPAM in codes -> {
                val series = v.reasons.firstOrNull { it.code == ReasonCode.LIKELY_SPAM }?.detail?.contains("TELEMARKETING_SERIES") == true
                "spam" to if (series) "spam_series" else "scam_pattern"
            }
            ReasonCode.SHARED_SPAM_LIST in codes -> "spam" to "spam_marked"
            else -> null
        }
    }
}
