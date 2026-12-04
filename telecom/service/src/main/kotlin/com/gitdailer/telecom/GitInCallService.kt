package com.gitdailer.telecom

import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.InCallService
import androidx.annotation.RequiresApi
import com.gitdailer.core.common.AppLog
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.CallsState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Bound by Telecom while we are the default dialer. Rule #1: never crash — every callback is
 * guarded, because a crash here drops the user's call UI (research pitfall #1).
 */
@AndroidEntryPoint
class GitInCallService : InCallService() {
    @Inject lateinit var store: CallStore
    @Inject lateinit var notifications: CallNotifications
    @Inject lateinit var intents: CallUiIntents
    @Inject lateinit var settings: SettingsRepository

    private var scope: CoroutineScope? = null
    private var proximity: ProximityController? = null
    private var announcer: CallerAnnouncer? = null
    private var foreground = false
    private var shownIncomingUiFor: String? = null
    @Volatile private var privateLockScreen = false

    private inline fun guard(what: String, block: () -> Unit) {
        try { block() } catch (t: Throwable) { AppLog.e("InCallService.$what failed", t) }
    }

    override fun onBind(intent: Intent?): IBinder? {
        guard("onBind") {
            notifications.ensureChannels()
            proximity = ProximityController(this)
            store.attach(this)
            val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            scope = s
            s.launch { settings.behaviour.collectLatest { privateLockScreen = it.privateLockScreen } }
            s.launch { observe() }
            announcer = CallerAnnouncer(this).also { a -> s.launch { a.run(store.state, settings.behaviour) } }
        }
        return super.onBind(intent)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        guard("onUnbind") {
            scope?.cancel(); scope = null
            announcer?.release(); announcer = null
            proximity?.release(); proximity = null
            stopForegroundCompat()
            notifications.cancel(CallNotifications.ID_CALL)
            store.detach()
        }
        return super.onUnbind(intent)
    }

    override fun onCallAdded(call: Call) {
        guard("onCallAdded") {
            if (isFromOtherApp(call)) { store.addAppCall(call); return@guard }
            store.add(call)
            // Outgoing calls: bring up our UI immediately. Incoming calls use the full-screen intent.
            if (call.details.callDirection == Call.Details.DIRECTION_OUTGOING) openUi()
        }
    }

    override fun onCallRemoved(call: Call) {
        guard("onCallRemoved") { if (isFromOtherApp(call)) store.removeAppCall(call) else store.remove(call) }
    }

    @Deprecated("Deprecated in API 34")
    override fun onCallAudioStateChanged(audioState: CallAudioState) { guard("onCallAudioStateChanged") { store.onAudioState(audioState) } }

    @RequiresApi(34)
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) { guard("onCallEndpointChanged") { store.onEndpoint(callEndpoint) } }

    @RequiresApi(34)
    override fun onAvailableCallEndpointsChanged(availableEndpoints: MutableList<CallEndpoint>) {
        guard("onAvailableCallEndpointsChanged") { store.onEndpoints(availableEndpoints) }
    }

    @RequiresApi(34)
    override fun onMuteStateChanged(isMuted: Boolean) { guard("onMuteStateChanged") { store.onMute(isMuted) } }

    override fun onCanAddCallChanged(canAddCall: Boolean) { guard("onCanAddCallChanged") { store.onCanAddCall(canAddCall) } }

    override fun onBringToForeground(showDialpad: Boolean) { guard("onBringToForeground") { openUi() } }

    override fun onSilenceRinger() { /* Telecom owns the ringer; nothing of ours is playing. */ }

    private fun openUi() {
        try {
            startActivity(intents.inCallScreen(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            AppLog.w("could not open in-call UI from background", e)
        }
    }

    private suspend fun observe() {
        // Notification updates are throttled to ≥300 ms (pitfall: NotificationManager rate limits)
        // except for state transitions, which go out immediately.
        var lastKey: Any? = null
        store.state.map { it to notificationKey(it) }.distinctUntilChanged { a, b -> a.second == b.second && a.first.audio == b.first.audio }
            .collectLatest { (s, key) ->
                proximity?.update(s)
                if (key != lastKey) { lastKey = key } else delay(300)
                render(s)
            }
    }

    private fun notificationKey(s: CallsState): Any? = s.primary?.let { listOf(it.id, it.state, it.displayName, it.photoUri, it.protection, s.secondary?.state, it.connectedAtMillis) }

    private fun render(s: CallsState) {
        val p = s.primary
        if (p == null || !s.hasCalls) {
            stopForegroundCompat()
            notifications.cancel(CallNotifications.ID_CALL)
            shownIncomingUiFor = null
            return
        }
        // Without full-screen-intent permission (API 34+ revocable), show the UI directly when possible.
        if (p.state == CallState.RINGING && shownIncomingUiFor != p.id) {
            shownIncomingUiFor = p.id
            if (!notifications.canUseFullScreenIntent()) openUi()
        }
        val n = notifications.buildCallNotification(s, privateLockScreen) ?: return
        if (startForegroundCompat(n)) return
        // CallStyle requires FGS or FSI; fall back to a plain style if the system refused.
        val plain = notifications.buildCallNotification(s, privateLockScreen, useCallStyle = false) ?: return
        notifications.notifySafely(CallNotifications.ID_CALL, plain)
    }

    private fun startForegroundCompat(n: android.app.Notification): Boolean = try {
        startForeground(CallNotifications.ID_CALL, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        foreground = true
        true
    } catch (e: Exception) {
        AppLog.w("startForeground refused", e)
        false
    }

    private fun stopForegroundCompat() {
        if (!foreground) return
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        foreground = false
    }
}
