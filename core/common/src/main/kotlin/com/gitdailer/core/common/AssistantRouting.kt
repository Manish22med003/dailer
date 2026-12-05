package com.gitdailer.core.common

/** The "Send to my assistant" switches. All off by default. [busySims] = SIMs whose busy forwarding the operator confirmed. */
data class RoutingSwitches(
    val enabled: Boolean = false,
    val waiting: Boolean = false,
    val firstTime: Boolean = false,
    val unknown: Boolean = false,
    val busySims: Set<String> = emptySet(),
)

/** What the screening service knows about an incoming call that would otherwise ring. */
data class RoutingFacts(
    val simKey: String?,
    val hidden: Boolean,
    val emergency: Boolean,
    val favourite: Boolean,
    val alwaysRing: Boolean,
    val inContacts: Boolean,
    val seenBefore: Boolean,
    val inCall: Boolean,
)

/** Read by call screening; bound by the call assistant feature. */
interface AssistantRoutingSource {
    suspend fun switchesNow(): RoutingSwitches
}

/**
 * Whether to decline a call so the operator's busy forwarding takes it to the AI assistant.
 * Pure, so the rules are tested. Emergency numbers, favourites and "always allow" numbers are never redirected,
 * and nothing is redirected unless busy forwarding is confirmed on the SIM the call came in on.
 */
object AssistantRouting {
    fun shouldRedirect(s: RoutingSwitches, f: RoutingFacts): Boolean {
        if (!s.enabled || !(s.waiting || s.firstTime || s.unknown)) return false
        if (f.simKey == null || f.simKey !in s.busySims) return false
        if (f.emergency || f.favourite || f.alwaysRing) return false
        if (s.waiting && f.inCall) return true
        if (s.firstTime && !f.hidden && !f.inContacts && !f.seenBefore) return true
        if (s.unknown && !f.inContacts) return true
        return false
    }
}
