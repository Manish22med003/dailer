package com.gitdailer.telecom

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.os.Build
import android.os.OutcomeReceiver
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import androidx.annotation.RequiresApi
import com.gitdailer.core.common.AppLog
import com.gitdailer.telecom.core.AudioRoute
import com.gitdailer.telecom.core.AudioRouteSelector
import com.gitdailer.telecom.core.AudioRouteType
import com.gitdailer.telecom.core.AudioState

/**
 * Audio routing through Telecom only — never AudioManager.setMode (pitfall: breaks OEM routing).
 * API 34+: CallEndpoint. Below: CallAudioState with per-device Bluetooth selection.
 */
internal class AudioController(private val onState: (AudioState) -> Unit) {
    private var service: InCallService? = null
    private var state = AudioState()
    private var endpoints: Map<String, Any> = emptyMap()

    fun attach(s: InCallService) { service = s }
    fun detach() { service = null; endpoints = emptyMap(); publish(AudioState()) }

    private fun publish(s: AudioState) { state = s; onState(s) }

    // ---- legacy (API < 34) ----
    @SuppressLint("MissingPermission")
    fun onLegacyAudioState(a: CallAudioState) {
        if (Build.VERSION.SDK_INT >= 34) { publish(state.copy(muted = a.isMuted)); return }
        val routes = ArrayList<AudioRoute>()
        val ids = HashMap<String, Any>()
        if (a.supportedRouteMask and CallAudioState.ROUTE_EARPIECE != 0) routes += AudioRoute(AudioRouteType.EARPIECE, null, "earpiece")
        if (a.supportedRouteMask and CallAudioState.ROUTE_WIRED_HEADSET != 0) routes += AudioRoute(AudioRouteType.WIRED_HEADSET, null, "wired")
        if (a.supportedRouteMask and CallAudioState.ROUTE_SPEAKER != 0) routes += AudioRoute(AudioRouteType.SPEAKER, null, "speaker")
        if (a.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH != 0) {
            val devices = runCatching { a.supportedBluetoothDevices.toList() }.getOrDefault(emptyList())
            if (devices.isEmpty()) {
                routes += AudioRoute(AudioRouteType.BLUETOOTH, null, "bt")
            } else devices.forEach { d ->
                val id = "bt:" + d.address
                ids[id] = d
                routes += AudioRoute(AudioRouteType.BLUETOOTH, runCatching { d.name }.getOrNull(), id)
            }
        }
        val currentType = legacyType(a.route)
        val current = if (currentType == AudioRouteType.BLUETOOTH) {
            val active = runCatching { a.activeBluetoothDevice }.getOrNull()
            routes.firstOrNull { it.id == "bt:" + active?.address } ?: routes.firstOrNull { it.type == AudioRouteType.BLUETOOTH }
        } else routes.firstOrNull { it.type == currentType }
        endpoints = ids
        publish(AudioState(current, routes, a.isMuted))
    }

    private fun legacyType(route: Int) = when (route) {
        CallAudioState.ROUTE_SPEAKER -> AudioRouteType.SPEAKER
        CallAudioState.ROUTE_BLUETOOTH -> AudioRouteType.BLUETOOTH
        CallAudioState.ROUTE_WIRED_HEADSET -> AudioRouteType.WIRED_HEADSET
        CallAudioState.ROUTE_STREAMING -> AudioRouteType.STREAMING
        else -> AudioRouteType.EARPIECE
    }

    // ROUTE_STREAMING is a compile-time constant; the legacy path never reports it below API 34.
    @android.annotation.SuppressLint("InlinedApi")
    private fun legacyRoute(type: AudioRouteType) = when (type) {
        AudioRouteType.SPEAKER -> CallAudioState.ROUTE_SPEAKER
        AudioRouteType.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
        AudioRouteType.WIRED_HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
        AudioRouteType.STREAMING -> CallAudioState.ROUTE_STREAMING
        AudioRouteType.EARPIECE -> CallAudioState.ROUTE_WIRED_OR_EARPIECE
    }

    // ---- API 34+ ----
    @RequiresApi(34)
    fun onEndpoint(current: CallEndpoint) {
        val r = route(current)
        publish(state.copy(current = state.available.firstOrNull { it.id == r.id } ?: r))
    }

    @RequiresApi(34)
    fun onAvailableEndpoints(list: List<CallEndpoint>) {
        endpoints = list.associateBy { it.identifier.toString() }
        val routes = list.map(::route)
        publish(state.copy(available = routes, current = state.current?.let { c -> routes.firstOrNull { it.id == c.id } } ?: state.current))
    }

    fun onMute(muted: Boolean) = publish(state.copy(muted = muted))

    @RequiresApi(34)
    private fun route(e: CallEndpoint): AudioRoute {
        val type = when (e.endpointType) {
            CallEndpoint.TYPE_SPEAKER -> AudioRouteType.SPEAKER
            CallEndpoint.TYPE_BLUETOOTH -> AudioRouteType.BLUETOOTH
            CallEndpoint.TYPE_WIRED_HEADSET -> AudioRouteType.WIRED_HEADSET
            CallEndpoint.TYPE_STREAMING -> AudioRouteType.STREAMING
            else -> AudioRouteType.EARPIECE
        }
        val name = e.endpointName.toString().takeIf { type == AudioRouteType.BLUETOOTH && it.isNotBlank() }
        return AudioRoute(type, name, e.identifier.toString())
    }

    // ---- commands ----
    fun setMuted(muted: Boolean) { runCatching { service?.setMuted(muted) }.onFailure { AppLog.w("setMuted failed", it) } }

    fun toggleSpeaker() {
        val target = AudioRouteSelector.speakerTarget(state.current?.type, state.available.map { it.type })
        val route = state.available.firstOrNull { it.type == target }
            ?: AudioRoute(target, null, target.name.lowercase())
        select(route)
    }

    @SuppressLint("MissingPermission")
    fun select(route: AudioRoute) {
        val s = service ?: return
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val ep = endpoints[route.id] as? CallEndpoint
                    ?: (endpoints.values.firstOrNull { (it as CallEndpoint).endpointType == endpointType(route.type) } as? CallEndpoint)
                if (ep != null) {
                    s.requestCallEndpointChange(ep, s.mainExecutor, object : OutcomeReceiver<Void?, CallEndpointException> {
                        override fun onResult(result: Void?) = Unit
                        override fun onError(error: CallEndpointException) { AppLog.w("endpoint change failed: ${error.code}") }
                    })
                    return
                }
            }
            val device = endpoints[route.id] as? BluetoothDevice
            if (device != null && route.type == AudioRouteType.BLUETOOTH) {
                s.requestBluetoothAudio(device)
            } else {
                @Suppress("DEPRECATION")
                s.setAudioRoute(legacyRoute(route.type))
            }
        } catch (e: Exception) {
            AppLog.e("audio route change failed", e)
        }
    }

    @RequiresApi(34)
    private fun endpointType(t: AudioRouteType) = when (t) {
        AudioRouteType.SPEAKER -> CallEndpoint.TYPE_SPEAKER
        AudioRouteType.BLUETOOTH -> CallEndpoint.TYPE_BLUETOOTH
        AudioRouteType.WIRED_HEADSET -> CallEndpoint.TYPE_WIRED_HEADSET
        AudioRouteType.STREAMING -> CallEndpoint.TYPE_STREAMING
        AudioRouteType.EARPIECE -> CallEndpoint.TYPE_EARPIECE
    }
}
