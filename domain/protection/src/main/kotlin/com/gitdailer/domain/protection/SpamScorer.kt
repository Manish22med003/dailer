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
    }

    fun score(f: CallFacts): Score {
        if (f.inContacts || f.recentOutgoing || f.isEmergency) return Score(0.0, emptyList())
        val feats = features(f)
        val z = BIAS + feats.sumOf { it.weight }
        return Score(1.0 / (1.0 + exp(-z)), feats.filter { it.weight > 0 })
    }
}
