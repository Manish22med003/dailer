package com.gitdailer.telecom

import android.annotation.SuppressLint
import android.content.Context
import android.os.PowerManager
import com.gitdailer.telecom.core.AudioRouteType
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.CallsState

/** Screen off near the ear, only when audio is on the earpiece and a call is connecting or active. */
internal class ProximityController(context: Context) {
    private val lock: PowerManager.WakeLock? = context.getSystemService(PowerManager::class.java)?.let { pm ->
        if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "GitDailer:proximity") else null
    }

    fun update(s: CallsState) {
        val p = s.primary
        val route = s.audio.current?.type ?: AudioRouteType.EARPIECE
        val wanted = p != null && route == AudioRouteType.EARPIECE &&
            (p.state == CallState.ACTIVE || p.state == CallState.DIALING || p.state == CallState.CONNECTING)
        if (wanted) acquire() else release()
    }

    @SuppressLint("WakelockTimeout")
    private fun acquire() { lock?.takeIf { !it.isHeld }?.let { runCatching { it.acquire() } } }

    fun release() { lock?.takeIf { it.isHeld }?.let { runCatching { it.release(0) } } }
}
