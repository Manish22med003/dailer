package com.gitdailer.telecom.core

import com.gitdailer.core.model.Reason
import com.gitdailer.core.model.RuleAction

/** Platform-independent mirror of android.telecom.Call states. */
enum class CallState {
    NEW, DIALING, RINGING, HOLDING, ACTIVE, DISCONNECTED, SELECT_PHONE_ACCOUNT, CONNECTING,
    DISCONNECTING, PULLING_CALL, AUDIO_PROCESSING, SIMULATED_RINGING;

    val isLive: Boolean get() = this != DISCONNECTED
    val isIncomingRinging: Boolean get() = this == RINGING || this == SIMULATED_RINGING
    val isOutgoingPending: Boolean get() = this == DIALING || this == CONNECTING || this == SELECT_PHONE_ACCOUNT || this == NEW
}

enum class Capability { HOLD, SUPPORT_HOLD, MUTE, MERGE_CONFERENCE, SWAP_CONFERENCE, SEPARATE_FROM_CONFERENCE, DISCONNECT_FROM_CONFERENCE, MANAGE_CONFERENCE, RESPOND_VIA_TEXT }

enum class DisconnectKind { NONE, LOCAL, REMOTE, MISSED, REJECTED, BUSY, CANCELED, ERROR, RESTRICTED, OTHER, ANSWERED_ELSEWHERE, CALL_PULLED }

data class DisconnectInfo(val kind: DisconnectKind, val description: String? = null)

/** Immutable view of one call, produced by the platform layer and consumed by UI / notifications. */
data class CallSnapshot(
    val id: String,
    val state: CallState,
    val isIncoming: Boolean,
    val number: String,
    val isHidden: Boolean,
    val isVoicemail: Boolean = false,
    val isEmergency: Boolean = false,
    val isConference: Boolean = false,
    val parentId: String? = null,
    val childIds: List<String> = emptyList(),
    val conferenceableIds: List<String> = emptyList(),
    val capabilities: Set<Capability> = emptySet(),
    val simKey: String? = null,
    val simLabel: String? = null,
    /** Wall-clock millis when the call first became ACTIVE (from Call.Details), or null. */
    val connectedAtMillis: Long? = null,
    val sequence: Long = 0,
    val displayName: String? = null,
    /** Caller name sent by the network (CNAP, e.g. TRAI's calling-name service), shown when the number isn't a contact. */
    val networkName: String? = null,
    val numberLabel: String? = null,
    val photoUri: String? = null,
    val lookupKey: String? = null,
    val location: String? = null,
    val verified: Boolean? = null,
    val protection: RuleAction? = null,
    val protectionReasons: List<Reason> = emptyList(),
    val disconnect: DisconnectInfo? = null,
    val postDialWait: String? = null,
    val isVideo: Boolean = false,
    val isWifi: Boolean = false,
    val isHdAudio: Boolean = false,
) {
    val isConferenced: Boolean get() = parentId != null
    val canHold: Boolean get() = Capability.HOLD in capabilities || state == CallState.HOLDING
    val canMerge: Boolean get() = Capability.MERGE_CONFERENCE in capabilities || conferenceableIds.isNotEmpty()
    val canSwapConference: Boolean get() = Capability.SWAP_CONFERENCE in capabilities
    val canSplit: Boolean get() = Capability.SEPARATE_FROM_CONFERENCE in capabilities
    val canRespondViaText: Boolean get() = Capability.RESPOND_VIA_TEXT in capabilities
    /** Best user-facing title without falling back to raw numbers here; formatting is the UI's job. */
    val title: String? get() = displayName
}

enum class AudioRouteType { EARPIECE, SPEAKER, WIRED_HEADSET, BLUETOOTH, STREAMING }

data class AudioRoute(val type: AudioRouteType, val name: String?, val id: String)

data class AudioState(
    val current: AudioRoute? = null,
    val available: List<AudioRoute> = emptyList(),
    val muted: Boolean = false,
) {
    val isSpeaker: Boolean get() = current?.type == AudioRouteType.SPEAKER
    val hasBluetooth: Boolean get() = available.any { it.type == AudioRouteType.BLUETOOTH }
    /** More than earpiece + speaker → a picker is needed instead of a toggle. */
    val needsPicker: Boolean get() = available.count { it.type != AudioRouteType.SPEAKER } > 1
}

/**
 * A call owned by another app's self-managed ConnectionService (e.g. WhatsApp, Teams), visible only
 * when that app opts in to sharing calls with InCallServices. The owning app keeps its own call UI;
 * Git Dailer only shows it and offers to open that app.
 */
data class AppCall(
    val id: String,
    val packageName: String,
    val state: CallState,
    val isIncoming: Boolean,
    val displayName: String?,
    val connectedAtMillis: Long?,
)

/** Snapshot of everything the in-call UI renders. */
data class CallsState(
    val calls: List<CallSnapshot> = emptyList(),
    /** Calls from other apps (never part of [calls], never drive our call screen or notification). */
    val appCalls: List<AppCall> = emptyList(),
    val audio: AudioState = AudioState(),
    val canAddCall: Boolean = false,
    /** The most recent call that ended while it was the only call, kept briefly for "Call ended". */
    val lastEnded: CallSnapshot? = null,
) {
    private val selection by lazy { CallDisplaySelector.select(calls) }
    val primary: CallSnapshot? get() = selection.primary
    val secondary: CallSnapshot? get() = selection.secondary
    val hasCalls: Boolean get() = calls.any { it.state.isLive }
    val ringing: CallSnapshot? get() = calls.firstOrNull { it.state.isIncomingRinging && !it.isConferenced }
    fun children(of: CallSnapshot): List<CallSnapshot> = calls.filter { it.parentId == of.id }
    fun byId(id: String): CallSnapshot? = calls.firstOrNull { it.id == id }
}
