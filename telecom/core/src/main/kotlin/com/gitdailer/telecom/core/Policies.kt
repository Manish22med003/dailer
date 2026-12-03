/*
 * Portions adapted from OpenDialer (https://github.com/oxcened/opendialer, commit 6b0fc39),
 * Copyright the OpenDialer authors, licensed under the Apache License, Version 2.0
 * (http://www.apache.org/licenses/LICENSE-2.0).
 *
 * Modified by Git Dailer in 2026: decoupled from android.telecom constants so the logic is
 * pure Kotlin and unit-testable; extended with additional states and rules.
 */
package com.gitdailer.telecom.core

/** Guards for commands so a stale UI tap can never send an invalid request to Telecom. */
object CallActionPolicy {
    fun canAnswer(state: CallState) = state.isIncomingRinging
    fun shouldReject(state: CallState) = state.isIncomingRinging
    fun canPlayDtmf(state: CallState) = state == CallState.ACTIVE

    enum class HoldAction { HOLD, UNHOLD, NONE }

    fun holdAction(state: CallState, canHold: Boolean, requestedHold: Boolean?): HoldAction = when (requestedHold) {
        true -> if (canHold && state == CallState.ACTIVE) HoldAction.HOLD else HoldAction.NONE
        false -> if (state == CallState.HOLDING) HoldAction.UNHOLD else HoldAction.NONE
        null -> when {
            state == CallState.HOLDING -> HoldAction.UNHOLD
            canHold && state == CallState.ACTIVE -> HoldAction.HOLD
            else -> HoldAction.NONE
        }
    }
}

/** Speaker / Bluetooth toggles pick the "private" route to return to. */
object AudioRouteSelector {
    fun speakerTarget(current: AudioRouteType?, available: Collection<AudioRouteType>): AudioRouteType =
        if (current == AudioRouteType.SPEAKER) privateTarget(available) else AudioRouteType.SPEAKER

    fun bluetoothTarget(current: AudioRouteType?, available: Collection<AudioRouteType>): AudioRouteType =
        if (current == AudioRouteType.BLUETOOTH) privateTarget(available) else AudioRouteType.BLUETOOTH

    fun privateTarget(available: Collection<AudioRouteType>): AudioRouteType = when {
        AudioRouteType.WIRED_HEADSET in available -> AudioRouteType.WIRED_HEADSET
        AudioRouteType.EARPIECE in available -> AudioRouteType.EARPIECE
        AudioRouteType.BLUETOOTH in available -> AudioRouteType.BLUETOOTH
        else -> AudioRouteType.SPEAKER
    }
}

/**
 * Decides whether an ended incoming call deserves a missed-call notification: it rang, was never
 * answered here, was not declined by the user, and was not answered on another device.
 */
class MissedCallTracker {
    private var wasRinging = false
    private var wasActive = false
    private var locallyDeclined = false
    private var answeredElsewhere = false
    private var screenedOut = false

    fun onStateChanged(state: CallState) {
        when (state) {
            CallState.RINGING, CallState.SIMULATED_RINGING -> wasRinging = true
            CallState.ACTIVE, CallState.HOLDING -> wasActive = true
            else -> Unit
        }
    }

    fun onDisconnected(kind: DisconnectKind) {
        if (kind == DisconnectKind.ANSWERED_ELSEWHERE || kind == DisconnectKind.CALL_PULLED) answeredElsewhere = true
        if (kind == DisconnectKind.REJECTED && !wasRinging) screenedOut = true
    }

    fun markLocallyDeclined() { locallyDeclined = true }

    fun shouldNotify(): Boolean = wasRinging && !wasActive && !locallyDeclined && !answeredElsewhere && !screenedOut
}
