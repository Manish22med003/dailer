package com.gitdailer.domain.protection

import kotlin.math.exp

/**
 * A tiny on-device spam model: logistic regression over call-pattern features, a few hundred
 * bytes of weights, no lookups. Weights are hand-set from well-known spam patterns (spoofed look-
 * alike numbers, premium/shared-cost lines, never-answered repeat callers) rather than trained on
 * user data, so the model is explainable and identical on every phone. Every positive feature is
 * returned as an explanation for the warning shown on the incoming-call screen.
 */
object SpamScorer {
    const val WARN_THRESHOLD = 0.7

    enum class Feature(val weight: Double) {
        PREMIUM_OR_SHARED_COST(3.0),
        VOIP(1.2),
        LOOKS_LIKE_OWN_NUMBER(2.9),
        INTERNATIONAL_UNKNOWN(1.3),
        REPORTED_PREFIX(1.6),
        REPEATED_SHORT(1.5),
        NEVER_ANSWERED_BEFORE(0.9),
        FAILED_VERIFICATION(1.8),
        FIRST_CONTACT(0.6),
        NIGHT_CALL(0.5),
        /** India: 140-series numbers are reserved for telemarketing (TRAI). */
        TELEMARKETING_SERIES(3.2),
        /** Several similar unknown numbers called within a day: a calling campaign. */
        CAMPAIGN_BURST(1.7),
        /** A number block you keep declining, learned on this phone. */
        LEARNED_SPAM_BLOCK(1.5),
        /** Missed one-ring calls from abroad ("wangiri"): calling back can cost money. */
        INTERNATIONAL_ONE_RING(1.6),
        /** India: 1600-series numbers are reserved for banks and regulated services. */
        REGULATED_SERVICE(-2.4),
        /** Strong evidence of a real relationship. */
        REAL_CONVERSATIONS(-3.5),
        NETWORK_VERIFIED(-1.2),
    }

    private const val BIAS = -2.6

    data class Score(val probability: Double, val features: List<Feature>)

    fun features(f: CallFacts): List<Feature> = buildList {
        if (f.lineType == LineType.PREMIUM_RATE || f.lineType == LineType.SHARED_COST) add(Feature.PREMIUM_OR_SHARED_COST)
        if (f.lineType == LineType.VOIP) add(Feature.VOIP)
        if (f.looksLikeOwnNumber) add(Feature.LOOKS_LIKE_OWN_NUMBER)
        if (f.isInternational && !f.hasCalledBefore) add(Feature.INTERNATIONAL_UNKNOWN)
        if (f.reportsSamePrefix > 0) add(Feature.REPORTED_PREFIX)
        if (f.recentShortCalls >= 2) add(Feature.REPEATED_SHORT)
        if (f.unansweredBefore >= 2 && f.realConversations == 0) add(Feature.NEVER_ANSWERED_BEFORE)
        if (f.verification == Verification.FAILED) add(Feature.FAILED_VERIFICATION)
        if (!f.hasCalledBefore) add(Feature.FIRST_CONTACT)
        if (f.minuteOfDay < 6 * 60 || f.minuteOfDay >= 23 * 60) add(Feature.NIGHT_CALL)
        if (f.realConversations > 0) add(Feature.REAL_CONVERSATIONS)
        if (f.verification == Verification.PASSED) add(Feature.NETWORK_VERIFIED)
        val india = f.e164?.takeIf { it.startsWith("+91") }?.drop(3)
        if (india != null && india.startsWith("140")) add(Feature.TELEMARKETING_SERIES)
        if (india != null && india.startsWith("1600")) add(Feature.REGULATED_SERVICE)
        if (f.samePrefixCallsToday >= 2) add(Feature.CAMPAIGN_BURST)
        if (f.learnedSpamBlock >= 3 && f.realConversations == 0) add(Feature.LEARNED_SPAM_BLOCK)
        if (f.isInternational && f.unansweredBefore >= 1 && f.realConversations == 0) add(Feature.INTERNATIONAL_ONE_RING)
    }

    /** "87|TELEMARKETING_SERIES,CAMPAIGN_BURST": the percentage, then the reasons strongest first, for the call screen. */
    fun detail(s: Score): String = (s.probability * 100).toInt().toString() + "|" + s.features.sortedByDescending { it.weight }.joinToString(",") { it.name }

    /** The reasons in a [detail] string, strongest first. */
    fun reasonsOf(detail: String?): List<Feature> =
        detail?.substringAfter('|', "")?.split(',')?.mapNotNull { n -> Feature.entries.firstOrNull { it.name == n } }.orEmpty()

    fun score(f: CallFacts): Score {
        if (f.inContacts || f.recentOutgoing || f.isEmergency) return Score(0.0, emptyList())
        val feats = features(f)
        val z = BIAS + feats.sumOf { it.weight }
        return Score(1.0 / (1.0 + exp(-z)), feats.filter { it.weight > 0 })
    }
}
