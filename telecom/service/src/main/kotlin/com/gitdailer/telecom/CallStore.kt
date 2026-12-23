package com.gitdailer.telecom

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.InCallService
import android.telecom.VideoProfile
import android.telephony.TelephonyManager
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.sim.SimRepository
import com.gitdailer.telecom.core.AudioRoute
import com.gitdailer.telecom.core.AudioState
import com.gitdailer.telecom.core.CallActionPolicy
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.CallsState
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.IdentityHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single source of truth for live calls (the "CallStateStore"). The InCallService feeds it;
 * UI and notifications observe [state]. Survives activity recreation and process-level UI churn
 * because it lives as long as the service binding.
 */
@Singleton
class CallStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val appScope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val contacts: ContactsRepository,
    private val sims: SimRepository,
    private val numbers: PhoneNumbers,
    private val verdicts: ProtectionVerdictCache,
    private val afterCall: dagger.Lazy<AfterCallPrompt>,
) : CallController {

    private val main = Handler(Looper.getMainLooper())
    private val tracked = IdentityHashMap<Call, TrackedCall>()
    private var sequence = 0L
    private val _state = MutableStateFlow(CallsState())
    override val state: StateFlow<CallsState> = _state.asStateFlow()
    private val audio = AudioController { a -> _state.update { it.copy(audio = a) } }
    private var service: InCallService? = null
    private val clearEnded = Runnable { _state.update { it.copy(lastEnded = null) } }

    /** Called with a call that just ended (after removal); used for "missed" bookkeeping by the service. */
    var onCallEnded: ((TrackedCallInfo) -> Unit)? = null

    data class TrackedCallInfo(val number: String, val shouldNotifyMissed: Boolean)

    // ---------------- service lifecycle ----------------
    internal fun attach(s: InCallService) {
        service = s
        audio.attach(s)
        // Recover calls if we were re-bound mid-call (process restart).
        runCatching { s.calls.forEach { if (isFromOtherApp(it)) addAppCall(it) else add(it) } }
    }

    internal fun detach() {
        tracked.values.forEach { it.unregister() }
        tracked.clear()
        appCalls.forEach { (c, e) -> runCatching { c.unregisterCallback(e.second) } }
        appCalls.clear()
        audio.detach()
        service = null
        // The ended call stays for its linger time (clearEnded removes it): the system unbinds the service about 2 s after the last
        // call, which would otherwise close the call screen before "Redial" or the busy auto-redial can be used.
        _state.update { CallsState(lastEnded = it.lastEnded) }
    }

    internal fun add(call: Call) {
        if (tracked.containsKey(call)) return
        val t = TrackedCall("call-${sequence}", call, sequence++, listener)
        tracked[call] = t
        t.register()
        // Conference children are reported via the parent; track them too.
        call.children.forEach(::add)
        enrich(t)
    }

    // ---------------- calls from other apps (self-managed) ----------------
    private val appCalls = IdentityHashMap<Call, Pair<String, Call.Callback>>()

    internal fun addAppCall(call: Call) {
        if (appCalls.containsKey(call)) return
        val cb = object : Call.Callback() {
            override fun onStateChanged(c: Call, state: Int) = publishAppCalls()
            override fun onDetailsChanged(c: Call, details: Call.Details) = publishAppCalls()
        }
        appCalls[call] = "app-${sequence++}" to cb
        runCatching { call.registerCallback(cb, main) }
        publishAppCalls()
    }

    internal fun removeAppCall(call: Call) {
        val entry = appCalls.remove(call) ?: return
        runCatching { call.unregisterCallback(entry.second) }
        publishAppCalls()
    }

    private fun publishAppCalls() {
        val list = appCalls.mapNotNull { (call, entry) ->
            runCatching {
                val d = call.details
                @Suppress("DEPRECATION") val st = TelecomMapping.state(if (android.os.Build.VERSION.SDK_INT >= 31) call.details.state else call.state)
                com.gitdailer.telecom.core.AppCall(
                    id = entry.first,
                    packageName = d.accountHandle?.componentName?.packageName ?: return@runCatching null,
                    state = st,
                    isIncoming = TelecomMapping.isIncoming(d),
                    displayName = d.callerDisplayName?.takeIf { it.isNotBlank() }
                        ?: (if (android.os.Build.VERSION.SDK_INT >= 30) d.contactDisplayName else null)?.takeIf { it.isNotBlank() },
                    connectedAtMillis = d.connectTimeMillis.takeIf { it > 0 },
                )
            }.getOrNull()
        }.filter { it.state.isLive }
        _state.update { it.copy(appCalls = list) }
    }

    internal fun remove(call: Call) {
        val t = tracked.remove(call) ?: return
        val last = t.snapshot()
        t.unregister()
        t.missedTracker.onDisconnected(last.disconnect?.kind ?: com.gitdailer.telecom.core.DisconnectKind.NONE)
        onCallEnded?.invoke(TrackedCallInfo(t.number, t.missedTracker.shouldNotify()))
        appScope.launch { runCatching { afterCall.get().onEnded(last) }.onFailure { AppLog.w("after-call prompt", it) } }
        publish(endedCandidate = if (tracked.isEmpty()) last.copy(state = CallState.DISCONNECTED) else null)
    }

    internal fun onAudioState(a: android.telecom.CallAudioState) = audio.onLegacyAudioState(a)
    internal fun onEndpoint(e: android.telecom.CallEndpoint) { if (android.os.Build.VERSION.SDK_INT >= 34) audio.onEndpoint(e) }
    internal fun onEndpoints(l: List<android.telecom.CallEndpoint>) { if (android.os.Build.VERSION.SDK_INT >= 34) audio.onAvailableEndpoints(l) }
    internal fun onMute(m: Boolean) = audio.onMute(m)
    internal fun onCanAddCall(can: Boolean) = _state.update { it.copy(canAddCall = can) }

    private val listener = object : TrackedCall.Listener {
        override fun onChanged(call: TrackedCall) { if (tracked.containsKey(call.call)) publish() }
        override fun idOf(call: Call): String? = tracked[call]?.id
    }

    private fun publish(endedCandidate: com.gitdailer.telecom.core.CallSnapshot? = null) {
        val snaps = tracked.values.map { runCatching { it.snapshot() }.getOrNull() }.filterNotNull()
        _state.update { s ->
            val ended = endedCandidate ?: s.lastEnded?.takeIf { snaps.isEmpty() }
            s.copy(calls = snaps, lastEnded = ended)
        }
        if (endedCandidate != null) {
            main.removeCallbacks(clearEnded)
            // A call that can be redialled stays on screen longer so the Redial button can be used.
            main.postDelayed(clearEnded, if (_state.value.lastEnded?.let(com.gitdailer.telecom.core.RedialPolicy::offer) == true) REDIAL_LINGER_MS else ENDED_LINGER_MS)
        }
    }

    // ---------------- enrichment ----------------
    private fun enrich(t: TrackedCall) {
        val number = t.number
        val handle = t.call.details?.accountHandle
        val sim = handle?.let { sims.accountFor(it) }
        val emergency = number.isNotBlank() && runCatching {
            context.getSystemService(TelephonyManager::class.java)?.isEmergencyNumber(number) == true
        }.getOrDefault(false)
        val verdict = if (t.call.details?.callDirection == Call.Details.DIRECTION_INCOMING) verdicts.get(number) else null
        t.enrichment = t.enrichment.copy(
            simKey = sim?.key,
            simLabel = sim?.label?.takeIf { sims.isMultiSim() },
            isEmergency = emergency,
            protection = verdict?.action,
            protectionReasons = verdict?.reasons.orEmpty(),
        )
        if (number.isBlank()) return
        appScope.launch {
            val region = sims.regionIso(sim?.key)
            val contact = runCatching { contacts.lookupNumber(number) }.getOrNull()
            val location = if (contact == null) withContext(io) { runCatching { numbers.describeLocation(number, region) }.getOrNull() } else null
            val label = contact?.phones?.firstOrNull()?.let { p ->
                ContactsContract.CommonDataKinds.Phone.getTypeLabel(context.resources, p.type, p.label).toString()
            }
            main.post {
                if (tracked[t.call] !== t) return@post
                t.enrichment = t.enrichment.copy(
                    displayName = contact?.displayName,
                    numberLabel = label,
                    photoUri = contact?.photoUri ?: contact?.thumbnailUri,
                    lookupKey = contact?.lookupKey?.takeUnless { contact.isWork },
                    location = location,
                )
            }
        }
    }

    // ---------------- commands ----------------
    private fun find(id: String): TrackedCall? = tracked.values.firstOrNull { it.id == id }

    private inline fun safely(what: String, block: () -> Unit) {
        try { block() } catch (e: Exception) { AppLog.e("call command failed: $what", e) }
    }

    override fun answer(id: String) {
        val t = find(id) ?: return
        if (CallActionPolicy.canAnswer(t.state)) safely("answer") { t.call.answer(VideoProfile.STATE_AUDIO_ONLY) }
    }

    override fun reject(id: String, message: String?) {
        val t = find(id) ?: return
        if (CallActionPolicy.shouldReject(t.state)) {
            t.missedTracker.markLocallyDeclined()
            safely("reject") { t.call.reject(message != null, message) }
        } else end(id)
    }

    override fun end(id: String) {
        val t = find(id) ?: return
        if (CallActionPolicy.shouldReject(t.state)) { reject(id, null); return }
        safely("disconnect") { t.call.disconnect() }
    }

    override fun endAndAnswer(id: String) {
        tracked.values.filter { it.id != id && (it.state == CallState.ACTIVE || it.state == CallState.HOLDING) && it.call.parent == null }
            .forEach { o -> safely("disconnect other") { o.call.disconnect() } }
        answer(id)
    }

    override fun toggleHold(id: String) {
        val t = find(id) ?: return
        val snap = t.snapshot()
        when (CallActionPolicy.holdAction(snap.state, snap.canHold, null)) {
            CallActionPolicy.HoldAction.HOLD -> safely("hold") { t.call.hold() }
            CallActionPolicy.HoldAction.UNHOLD -> safely("unhold") { t.call.unhold() }
            CallActionPolicy.HoldAction.NONE -> Unit
        }
    }

    override fun swap() {
        val s = _state.value
        val p = s.primary ?: return
        val sec = s.secondary
        if (sec != null && sec.state == CallState.HOLDING) {
            find(sec.id)?.let { safely("swap") { it.call.unhold() } }
        } else if (p.isConference && p.canSwapConference) {
            find(p.id)?.let { safely("swapConference") { it.call.swapConference() } }
        }
    }

    override fun merge(id: String) {
        val t = find(id) ?: return
        safely("merge") {
            val others = t.call.conferenceableCalls
            if (others.isNotEmpty()) t.call.conference(others.first())
            else if (t.call.details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE)) t.call.mergeConference()
        }
    }

    override fun split(id: String) {
        val t = find(id) ?: return
        if (t.call.details.can(Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE)) safely("split") { t.call.splitFromConference() }
    }

    override fun playDtmf(id: String, digit: Char) {
        val t = find(id) ?: return
        if (CallActionPolicy.canPlayDtmf(t.state)) safely("dtmf") { t.call.playDtmfTone(digit) }
    }

    override fun stopDtmf(id: String) { find(id)?.let { safely("stopDtmf") { it.call.stopDtmfTone() } } }

    override fun postDialContinue(id: String, proceed: Boolean) {
        val t = find(id) ?: return
        safely("postDial") { t.call.postDialContinue(proceed) }
        t.clearPostDial()
    }

    override fun setMuted(muted: Boolean) = audio.setMuted(muted)
    override fun toggleSpeaker() = audio.toggleSpeaker()
    override fun selectRoute(route: AudioRoute) = audio.select(route)
    override fun cannedResponses(id: String): List<String> = find(id)?.call?.cannedTextResponses.orEmpty()

    /** Current audio snapshot (for proximity decisions). */
    internal val audioState: AudioState get() = _state.value.audio

    private companion object { const val ENDED_LINGER_MS = 1800L; const val REDIAL_LINGER_MS = 15_000L }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class TelecomBindings {
    @Binds abstract fun controller(impl: CallStore): CallController
}

/** Self-managed calls belong to another app (WhatsApp, Teams, …), which shows its own UI. */
internal fun isFromOtherApp(call: Call): Boolean =
    runCatching { call.details.hasProperty(Call.Details.PROPERTY_SELF_MANAGED) }.getOrDefault(false)
