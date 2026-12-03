/*
 * Portions adapted from OpenDialer (https://github.com/oxcened/opendialer, commit 6b0fc39),
 * Copyright the OpenDialer authors, licensed under the Apache License, Version 2.0
 * (http://www.apache.org/licenses/LICENSE-2.0).
 *
 * Modified by Git Dailer in 2026: decoupled from android.telecom constants so the logic is
 * pure Kotlin and unit-testable; extended with additional states and rules.
 */
package com.gitdailer.telecom.core

/**
 * Chooses the call shown full-screen (primary) and the one shown in the secondary strip.
 * Ringing beats dialing beats active beats held; conference children are never chosen
 * directly (their parent conference is). Ties break by arrival order.
 */
object CallDisplaySelector {
    private val PRIMARY_PRIORITY = listOf(
        CallState.RINGING, CallState.SIMULATED_RINGING, CallState.DIALING, CallState.CONNECTING,
        CallState.SELECT_PHONE_ACCOUNT, CallState.PULLING_CALL, CallState.ACTIVE, CallState.AUDIO_PROCESSING,
        CallState.HOLDING, CallState.DISCONNECTING, CallState.NEW,
    )
    private val SECONDARY_PRIORITY = listOf(CallState.ACTIVE, CallState.HOLDING, CallState.DIALING, CallState.CONNECTING, CallState.DISCONNECTING)

    data class Selection(val primary: CallSnapshot?, val secondary: CallSnapshot?)

    fun select(calls: Collection<CallSnapshot>): Selection {
        val ordered = calls.filter { !it.isConferenced && it.state.isLive }.sortedBy { it.sequence }
        val primary = firstMatching(ordered, PRIMARY_PRIORITY, null)
        val secondary = firstMatching(ordered, SECONDARY_PRIORITY, primary)
        return Selection(primary, secondary)
    }

    private fun firstMatching(calls: List<CallSnapshot>, priorities: List<CallState>, ignored: CallSnapshot?): CallSnapshot? {
        for (state in priorities) for (c in calls) if (c !== ignored && c.state == state) return c
        return null
    }
}
