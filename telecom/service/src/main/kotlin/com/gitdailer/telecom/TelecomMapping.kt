package com.gitdailer.telecom

import android.os.Build
import android.telecom.Call
import android.telecom.Connection
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import com.gitdailer.telecom.core.Capability
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.DisconnectInfo
import com.gitdailer.telecom.core.DisconnectKind

internal val Call.stateCompat: Int
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) details.state else @Suppress("DEPRECATION") state

internal object TelecomMapping {
    fun state(s: Int): CallState = when (s) {
        Call.STATE_NEW -> CallState.NEW
        Call.STATE_DIALING -> CallState.DIALING
        Call.STATE_RINGING -> CallState.RINGING
        Call.STATE_HOLDING -> CallState.HOLDING
        Call.STATE_ACTIVE -> CallState.ACTIVE
        Call.STATE_DISCONNECTED -> CallState.DISCONNECTED
        Call.STATE_SELECT_PHONE_ACCOUNT -> CallState.SELECT_PHONE_ACCOUNT
        Call.STATE_CONNECTING -> CallState.CONNECTING
        Call.STATE_DISCONNECTING -> CallState.DISCONNECTING
        Call.STATE_PULLING_CALL -> CallState.PULLING_CALL
        Call.STATE_AUDIO_PROCESSING -> CallState.AUDIO_PROCESSING
        Call.STATE_SIMULATED_RINGING -> CallState.SIMULATED_RINGING
        else -> CallState.NEW
    }

    private val CAPS = listOf(
        Call.Details.CAPABILITY_HOLD to Capability.HOLD,
        Call.Details.CAPABILITY_SUPPORT_HOLD to Capability.SUPPORT_HOLD,
        Call.Details.CAPABILITY_MUTE to Capability.MUTE,
        Call.Details.CAPABILITY_MERGE_CONFERENCE to Capability.MERGE_CONFERENCE,
        Call.Details.CAPABILITY_SWAP_CONFERENCE to Capability.SWAP_CONFERENCE,
        Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE to Capability.SEPARATE_FROM_CONFERENCE,
        Call.Details.CAPABILITY_DISCONNECT_FROM_CONFERENCE to Capability.DISCONNECT_FROM_CONFERENCE,
        Call.Details.CAPABILITY_MANAGE_CONFERENCE to Capability.MANAGE_CONFERENCE,
        Call.Details.CAPABILITY_RESPOND_VIA_TEXT to Capability.RESPOND_VIA_TEXT,
    )

    fun capabilities(d: Call.Details): Set<Capability> = CAPS.filter { d.can(it.first) }.mapTo(HashSet()) { it.second }

    fun disconnect(c: DisconnectCause?): DisconnectInfo? {
        c ?: return null
        val kind = when (c.code) {
            DisconnectCause.LOCAL -> DisconnectKind.LOCAL
            DisconnectCause.REMOTE -> DisconnectKind.REMOTE
            DisconnectCause.MISSED -> DisconnectKind.MISSED
            DisconnectCause.REJECTED -> DisconnectKind.REJECTED
            DisconnectCause.BUSY -> DisconnectKind.BUSY
            DisconnectCause.CANCELED -> DisconnectKind.CANCELED
            DisconnectCause.ERROR -> DisconnectKind.ERROR
            DisconnectCause.RESTRICTED -> DisconnectKind.RESTRICTED
            DisconnectCause.ANSWERED_ELSEWHERE -> DisconnectKind.ANSWERED_ELSEWHERE
            DisconnectCause.CALL_PULLED -> DisconnectKind.CALL_PULLED
            DisconnectCause.UNKNOWN -> DisconnectKind.NONE
            else -> DisconnectKind.OTHER
        }
        return DisconnectInfo(kind, c.description?.toString()?.takeIf { it.isNotBlank() })
    }

    fun isHidden(d: Call.Details): Boolean =
        d.handlePresentation != TelecomManager.PRESENTATION_ALLOWED || d.handle?.schemeSpecificPart.isNullOrBlank()

    fun verified(d: Call.Details): Boolean? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        when (d.callerNumberVerificationStatus) {
            Connection.VERIFICATION_STATUS_PASSED -> true
            Connection.VERIFICATION_STATUS_FAILED -> false
            else -> null
        }
    } else null

    fun isVideo(d: Call.Details) = VideoProfile.isVideo(d.videoState)
    fun isWifi(d: Call.Details) = d.hasProperty(Call.Details.PROPERTY_WIFI)
    fun isHd(d: Call.Details) = d.hasProperty(Call.Details.PROPERTY_HIGH_DEF_AUDIO)
    fun isConference(d: Call.Details) = d.hasProperty(Call.Details.PROPERTY_CONFERENCE)
    fun isIncoming(d: Call.Details) = d.callDirection == Call.Details.DIRECTION_INCOMING
}
