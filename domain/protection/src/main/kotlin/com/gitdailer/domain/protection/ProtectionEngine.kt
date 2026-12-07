package com.gitdailer.domain.protection

import com.gitdailer.core.model.BlockRule
import com.gitdailer.core.model.ProtectionSettings
import com.gitdailer.core.model.Reason
import com.gitdailer.core.model.ReasonCode
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.model.RuleMatch

enum class Verification { NOT_VERIFIED, PASSED, FAILED }

/** Everything known locally about an incoming call. Built by the screening host; no network. */
data class CallFacts(
    /** Number as delivered by the network (may be blank for hidden callers). */
    val number: String,
    /** E.164 form when parseable, e.g. "+919876543210". */
    val e164: String?,
    val isHidden: Boolean,
    val isEmergency: Boolean = false,
    val inContacts: Boolean = false,
    val isFavourite: Boolean = false,
    val recentOutgoing: Boolean = false,
    val reportedByUser: Boolean = false,
    val systemBlocked: Boolean = false,
    val verification: Verification = Verification.NOT_VERIFIED,
    /** Calls from this number in the last hour that lasted under 10 s or were missed. */
    val recentShortCalls: Int = 0,
    val hasCalledBefore: Boolean = false,
    /** Local minutes after midnight. */
    val minuteOfDay: Int,
    /** libphonenumber's view of the number. */
    val lineType: LineType = LineType.UNKNOWN,
    /** Calling country differs from the SIM's. */
    val isInternational: Boolean = false,
    /** Shares the first digits (after the country code) with the phone's own number, a common spoofing trick. */
    val looksLikeOwnNumber: Boolean = false,
    /** Spam reports the user filed for numbers sharing this number's first 7 digits. */
    val reportsSamePrefix: Int = 0,
    /** Earlier calls from this number that were never answered (missed / rejected). */
    val unansweredBefore: Int = 0,
    /** Earlier calls from this number that were answered and lasted 30 s or more. */
    val realConversations: Int = 0,
    /** This number already called in the last 3 minutes (the "it might be urgent" signal). */
    val calledInLast3Min: Boolean = false,
    /** Other unsaved numbers from the same 1,000-number block that called in the last 24 hours (call campaigns). */
    val samePrefixCallsToday: Int = 0,
    /** Unsaved numbers from the same 10,000-number block you declined or cut short in the last 30 days (learned on the phone). */
    val learnedSpamBlock: Int = 0,
)

enum class LineType { MOBILE, FIXED, TOLL_FREE, PREMIUM_RATE, SHARED_COST, VOIP, UNKNOWN }

data class Verdict(val action: RuleAction, val reasons: List<Reason>) {
    val primaryReason: Reason? get() = reasons.firstOrNull()
}

/**
 * Deterministic, explainable, local-only call protection. Precedence (first that applies wins
 * for ALLOW; otherwise the most severe action among the remaining signals is taken):
 *  1. Emergency numbers are always allowed.
 *  2. Exact-number BLOCK rules and numbers the user reported.
 *  3. User ALLOW rules, contacts, numbers the user called recently.
 *  4. Prefix / country / hidden / unknown rules, settings and heuristics.
 * The engine never blocks on heuristics alone — heuristics can only WARN or SILENCE.
 */
object ProtectionEngine {

    fun evaluate(facts: CallFacts, rules: List<BlockRule>, settings: ProtectionSettings): Verdict {
        if (facts.isEmergency) return Verdict(RuleAction.ALLOW, listOf(Reason(ReasonCode.EMERGENCY_NUMBER)))
        if (facts.systemBlocked) return Verdict(RuleAction.BLOCK, listOf(Reason(ReasonCode.SYSTEM_BLOCKED)))
        if (!settings.enabled) return Verdict(RuleAction.ALLOW, emptyList())

        val active = rules.filter { it.enabled && it.isActiveAt(facts.minuteOfDay) }
        val matches = active.filter { matches(it, facts) }

        matches.firstOrNull { it.match == RuleMatch.EXACT && it.action == RuleAction.BLOCK }?.let {
            return Verdict(RuleAction.BLOCK, listOf(Reason(ReasonCode.USER_BLOCK_RULE, it.label)))
        }
        if (facts.reportedByUser) return Verdict(RuleAction.BLOCK, listOf(Reason(ReasonCode.REPORTED_BY_YOU)))

        matches.firstOrNull { it.action == RuleAction.ALLOW }?.let {
            return Verdict(RuleAction.ALLOW, listOf(Reason(ReasonCode.USER_ALLOW_RULE, it.label)))
        }
        if (facts.inContacts) return Verdict(RuleAction.ALLOW, listOf(Reason(ReasonCode.IN_CONTACTS)))
        if (facts.recentOutgoing) return Verdict(RuleAction.ALLOW, listOf(Reason(ReasonCode.RECENT_OUTGOING)))

        val signals = ArrayList<Pair<RuleAction, Reason>>()
        for (rule in matches) {
            val code = when (rule.match) {
                RuleMatch.EXACT -> ReasonCode.USER_BLOCK_RULE
                RuleMatch.PREFIX -> ReasonCode.PREFIX_RULE
                RuleMatch.COUNTRY_CODE -> ReasonCode.COUNTRY_RULE
                RuleMatch.HIDDEN -> ReasonCode.HIDDEN_NUMBER
                RuleMatch.UNKNOWN_CALLERS -> ReasonCode.UNKNOWN_NUMBER
            }
            signals += rule.action to Reason(code, rule.label ?: rule.pattern.ifBlank { null })
        }
        if (facts.isHidden && settings.silenceHidden) signals += RuleAction.SILENCE to Reason(ReasonCode.HIDDEN_NUMBER)
        if (!facts.isHidden && settings.silenceUnknown) signals += RuleAction.SILENCE to Reason(ReasonCode.UNKNOWN_NUMBER)
        if (facts.verification == Verification.FAILED && settings.warnFailedVerification) {
            signals += RuleAction.WARN to Reason(ReasonCode.NETWORK_VERIFICATION_FAILED)
        }
        if (facts.recentShortCalls >= REPEATED_SHORT_CALLS_THRESHOLD && settings.warnRepeatedShortCalls) {
            signals += RuleAction.WARN to Reason(ReasonCode.REPEATED_SHORT_CALLS, facts.recentShortCalls.toString())
        }
        if (!facts.isHidden && !facts.hasCalledBefore && settings.warnFirstTimeCallers) {
            signals += RuleAction.WARN to Reason(ReasonCode.FIRST_TIME_CALLER)
        }
        if (settings.spamGuard && !facts.isHidden) {
            val score = SpamScorer.score(facts)
            if (score.probability >= SpamScorer.WARN_THRESHOLD) {
                signals += RuleAction.WARN to Reason(ReasonCode.LIKELY_SPAM, SpamScorer.detail(score))
            }
        }
        if (settings.quietHoursEnabled && inWindow(facts.minuteOfDay, settings.quietHoursStart, settings.quietHoursEnd)) {
            signals += RuleAction.SILENCE to Reason(ReasonCode.QUIET_HOURS)
        }

        // Repeated calls: like a person who rings twice because it's urgent. Lifts only the "quiet"
        // silencers (quiet hours, unknown callers); rules, reports and spam warnings still apply.
        var breakthrough = false
        if (settings.repeatCallersRing && facts.calledInLast3Min && !facts.isHidden) {
            val lifted = signals.removeAll { it.first == RuleAction.SILENCE && it.second.code in LIFTABLE }
            breakthrough = lifted
        }
        if (signals.isEmpty() && breakthrough) return Verdict(RuleAction.ALLOW, listOf(Reason(ReasonCode.REPEAT_CALL_BREAKTHROUGH)))
        if (signals.isEmpty()) {
            val info = if (facts.verification == Verification.PASSED) listOf(Reason(ReasonCode.NETWORK_VERIFIED)) else emptyList()
            return Verdict(RuleAction.ALLOW, info)
        }
        val worst = signals.maxOf { it.first.severity }
        val action = RuleAction.entries.first { it.severity == worst }
        // Most severe reasons first, then the rest, without duplicates.
        val reasons = signals.sortedByDescending { it.first.severity }.map { it.second }.distinct() +
            listOfNotNull(Reason(ReasonCode.REPEAT_CALL_BREAKTHROUGH).takeIf { breakthrough })
        return Verdict(action, reasons)
    }

    const val REPEATED_SHORT_CALLS_THRESHOLD = 3
    private val LIFTABLE = setOf(ReasonCode.QUIET_HOURS, ReasonCode.UNKNOWN_NUMBER)

    private val RuleAction.severity: Int get() = when (this) {
        RuleAction.ALLOW -> 0
        RuleAction.WARN -> 1
        RuleAction.SILENCE -> 2
        RuleAction.BLOCK -> 3
    }

    fun matches(rule: BlockRule, f: CallFacts): Boolean = when (rule.match) {
        RuleMatch.HIDDEN -> f.isHidden
        RuleMatch.UNKNOWN_CALLERS -> !f.isHidden && !f.inContacts
        RuleMatch.EXACT -> !f.isHidden && sameNumber(rule.pattern, f)
        RuleMatch.PREFIX -> !f.isHidden && prefixMatches(rule.pattern, f)
        RuleMatch.COUNTRY_CODE -> {
            val cc = rule.pattern.filter { it.isDigit() }
            !f.isHidden && cc.isNotEmpty() && f.e164?.startsWith("+$cc") == true
        }
    }

    private fun digits(s: String) = s.filter { it.isDigit() }

    private fun sameNumber(pattern: String, f: CallFacts): Boolean {
        val p = digits(pattern)
        if (p.isEmpty()) return false
        val candidates = listOfNotNull(digits(f.number), f.e164?.let(::digits)).filter { it.isNotEmpty() }
        return candidates.any { c ->
            c == p || (p.length >= 7 && c.length >= 7 && c.takeLast(minOf(9, p.length, c.length)) == p.takeLast(minOf(9, p.length, c.length)))
        }
    }

    private fun prefixMatches(pattern: String, f: CallFacts): Boolean {
        val trimmed = pattern.trim()
        if (trimmed.startsWith("+")) {
            val p = "+" + digits(trimmed)
            return p.length > 1 && f.e164?.startsWith(p) == true
        }
        val p = digits(trimmed)
        return p.isNotEmpty() && digits(f.number).startsWith(p)
    }

    /** Inclusive start, exclusive end; windows may wrap past midnight (22:00–07:00). */
    fun inWindow(minute: Int, start: Int, end: Int): Boolean = when {
        start == end -> false
        start < end -> minute in start until end
        else -> minute >= start || minute < end
    }

    private fun BlockRule.isActiveAt(minute: Int): Boolean {
        val s = startMinute
        val e = endMinute
        return s == null || e == null || inWindow(minute, s, e)
    }
}
