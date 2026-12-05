package com.gitdailer.telecom.core

/**
 * Intelligent redial: after an outgoing call that never connected, offer to call again on the same SIM.
 * Only a busy line redials on its own (after a short countdown the user can cancel), at most [MAX_AUTO] times.
 * Emergency numbers, voicemail and errors such as an invalid number are never redialled automatically.
 */
object RedialPolicy {
    const val MAX_AUTO = 3
    const val COUNTDOWN_S = 5
    private val OFFER = setOf(DisconnectKind.BUSY, DisconnectKind.REMOTE, DisconnectKind.REJECTED, DisconnectKind.OTHER, DisconnectKind.CANCELED)

    fun offer(c: CallSnapshot): Boolean = !c.isIncoming && c.state == CallState.DISCONNECTED && c.connectedAtMillis == null &&
        !c.isEmergency && !c.isVoicemail && !c.isConference && c.number.isNotBlank() && c.disconnect?.kind in OFFER

    fun auto(c: CallSnapshot, attemptsSoFar: Int): Boolean = offer(c) && c.disconnect?.kind == DisconnectKind.BUSY && attemptsSoFar < MAX_AUTO
}
