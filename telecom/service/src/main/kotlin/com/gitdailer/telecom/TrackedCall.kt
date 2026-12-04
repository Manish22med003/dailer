package com.gitdailer.telecom

import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.PhoneAccount
import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.MissedCallTracker

/**
 * One android.telecom.Call and our enrichment of it. Only touched on the main thread.
 * Platform fields are re-read on every callback; enrichment (contact, protection) is merged in.
 */
internal class TrackedCall(
    val id: String,
    val call: Call,
    val sequence: Long,
    private val listener: Listener,
) {
    interface Listener {
        fun onChanged(call: TrackedCall)
        fun idOf(call: Call): String?
    }

    val missedTracker = MissedCallTracker()
    var enrichment: Enrichment = Enrichment()
        set(value) { field = value; listener.onChanged(this) }
    var postDialWait: String? = null
        private set

    data class Enrichment(
        val displayName: String? = null,
        val numberLabel: String? = null,
        val photoUri: String? = null,
        val lookupKey: String? = null,
        val location: String? = null,
        val simKey: String? = null,
        val simLabel: String? = null,
        val isEmergency: Boolean = false,
        val protection: com.gitdailer.core.model.RuleAction? = null,
        val protectionReasons: List<com.gitdailer.core.model.Reason> = emptyList(),
    )

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = changed()
        override fun onDetailsChanged(call: Call, details: Call.Details) = changed()
        override fun onParentChanged(call: Call, parent: Call?) = changed()
        override fun onChildrenChanged(call: Call, children: MutableList<Call>) = changed()
        override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: MutableList<Call>) = changed()
        override fun onCannedTextResponsesLoaded(call: Call, cannedTextResponses: MutableList<String>) = changed()
        override fun onPostDialWait(call: Call, remainingPostDialSequence: String) {
            postDialWait = remainingPostDialSequence.takeIf { it.isNotEmpty() }
            changed()
        }
    }

    fun register() {
        call.registerCallback(callback, Handler(Looper.getMainLooper()))
        changed()
    }

    fun unregister() {
        runCatching { call.stopDtmfTone() }
        runCatching { call.unregisterCallback(callback) }
    }

    fun clearPostDial() { postDialWait = null; changed() }

    private fun changed() {
        missedTracker.onStateChanged(state)
        listener.onChanged(this)
    }

    val state: CallState get() = runCatching { TelecomMapping.state(call.stateCompat) }.getOrDefault(CallState.DISCONNECTED)

    val number: String
        get() = call.details?.handle?.takeIf { it.scheme == PhoneAccount.SCHEME_TEL || it.scheme == PhoneAccount.SCHEME_SIP }
            ?.schemeSpecificPart.orEmpty()

    fun snapshot(): CallSnapshot {
        val d = call.details
        val e = enrichment
        val handle = d.handle
        val st = state
        val disconnect = if (st == CallState.DISCONNECTED) TelecomMapping.disconnect(d.disconnectCause) else null
        return CallSnapshot(
            id = id,
            state = st,
            isIncoming = TelecomMapping.isIncoming(d),
            number = number,
            isHidden = TelecomMapping.isHidden(d),
            isVoicemail = handle?.scheme == PhoneAccount.SCHEME_VOICEMAIL,
            isEmergency = e.isEmergency,
            isConference = TelecomMapping.isConference(d),
            parentId = call.parent?.let(listener::idOf),
            childIds = call.children.mapNotNull(listener::idOf),
            conferenceableIds = call.conferenceableCalls.mapNotNull(listener::idOf),
            capabilities = TelecomMapping.capabilities(d),
            simKey = e.simKey,
            simLabel = e.simLabel,
            connectedAtMillis = d.connectTimeMillis.takeIf { it > 0 },
            sequence = sequence,
            displayName = e.displayName,
            networkName = d.callerDisplayName?.trim()?.takeIf {
                it.isNotEmpty() && d.callerDisplayNamePresentation == android.telecom.TelecomManager.PRESENTATION_ALLOWED && it.count(Char::isLetter) >= 2
            },
            numberLabel = e.numberLabel,
            photoUri = e.photoUri,
            lookupKey = e.lookupKey,
            location = e.location,
            verified = TelecomMapping.verified(d),
            protection = e.protection,
            protectionReasons = e.protectionReasons,
            disconnect = disconnect,
            postDialWait = postDialWait,
            isVideo = TelecomMapping.isVideo(d),
            isWifi = TelecomMapping.isWifi(d),
            isHdAudio = TelecomMapping.isHd(d),
        )
    }
}
