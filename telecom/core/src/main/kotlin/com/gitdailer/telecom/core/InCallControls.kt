package com.gitdailer.telecom.core

/** What the in-call control tray offers for the current state. Pure, so every combination is testable. */
data class InCallControls(
    val showIncoming: Boolean,
    val canMute: Boolean,
    val canKeypad: Boolean,
    val canAudioRoute: Boolean,
    val canAddCall: Boolean,
    val canHold: Boolean,
    val isHeld: Boolean,
    val canSwap: Boolean,
    val canMerge: Boolean,
    val canManageConference: Boolean,
    val canEnd: Boolean,
    val canRespondViaText: Boolean,
    /** Incoming call while another is active: "Hold & answer" / "End & answer". */
    val callWaiting: Boolean,
) {
    companion object {
        fun from(state: CallsState): InCallControls {
            val p = state.primary
            val s = state.secondary
            val ps = p?.state
            val connected = ps == CallState.ACTIVE || ps == CallState.HOLDING
            val incoming = ps?.isIncomingRinging == true
            val otherLive = s != null && (s.state == CallState.ACTIVE || s.state == CallState.HOLDING)
            return InCallControls(
                showIncoming = incoming,
                canMute = p != null && !incoming && ps != CallState.DISCONNECTED,
                canKeypad = ps == CallState.ACTIVE,
                canAudioRoute = p != null && ps != CallState.DISCONNECTED,
                canAddCall = connected && state.canAddCall && s == null,
                canHold = connected && p.canHold && s == null,
                isHeld = ps == CallState.HOLDING,
                canSwap = !incoming && connected && otherLive,
                canMerge = connected && p.canMerge && (s != null || p.isConference),
                canManageConference = p?.isConference == true && state.children(p).isNotEmpty(),
                canEnd = p != null && ps != CallState.DISCONNECTED,
                canRespondViaText = incoming && p.canRespondViaText && !p.isHidden,
                callWaiting = incoming && otherLive,
            )
        }
    }
}
