package com.gitdailer.telecom

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.model.BehaviourSettings
import com.gitdailer.core.model.RuleAction
import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.CallsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale

/**
 * "Call from Asha": speaks the caller's name while the phone rings, if the user turned it on.
 * Respects silent and vibrate mode (unless headphones are connected), never speaks for silenced or
 * blocked calls, and stops as soon as the call is answered or ends. Text-to-speech runs on the phone.
 */
class CallerAnnouncer(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false
    /** False once the call was answered or ended: a speech engine that finishes starting after that must stay quiet. */
    private var wanted = false

    suspend fun run(calls: Flow<CallsState>, settings: Flow<BehaviourSettings>) {
        // Not over a live call: a second (waiting) call is never announced.
        combine(calls.map { s -> s.primary?.takeIf { it.state == CallState.RINGING && s.calls.size == 1 } }, settings) { c, b -> c to b }
            .distinctUntilChanged { a, b -> a.first?.id == b.first?.id && a.first?.displayName == b.first?.displayName && a.first?.protection == b.first?.protection && a.second == b.second }
            .collectLatest { (c, b) ->
                if (c == null || !b.announceCallers) { stop(); return@collectLatest }
                if (b.announceOnlyWithHeadphones && !headphones()) return@collectLatest
                if (!headphones() && audio()?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return@collectLatest
                delay(1_800) // let the first ring and the contact lookup land
                val text = phrase(c, context.getString(R.string.announce_unknown), context.getString(R.string.announce_call_from)) ?: return@collectLatest
                repeat(3) {
                    speak(text)
                    delay(7_000)
                }
            }
    }

    companion object {
        /** What to say for this ringing call, or null to stay quiet. Pure, so it is unit-testable. */
        internal fun phrase(c: CallSnapshot, unknown: String, template: String): String? {
            if (c.state != CallState.RINGING || c.isEmergency) return null
            if (c.protection == RuleAction.BLOCK || c.protection == RuleAction.SILENCE) return null
            val who = c.displayName?.takeIf { c.lookupKey != null }
                ?: c.networkName?.takeIf { it.isNotBlank() }
                ?: unknown
            return String.format(Locale.getDefault(), template, who)
        }
    }

    fun release() { stop(); runCatching { tts?.shutdown() }; tts = null; ready = false }

    private fun stop() { wanted = false; runCatching { tts?.stop() } }

    private fun speak(text: String) {
        wanted = true
        val t = tts
        if (t == null) {
            tts = TextToSpeech(context) { status ->
                ready = status == TextToSpeech.SUCCESS
                if (ready && wanted) speakNow(text)
            }
            return
        }
        if (ready) speakNow(text)
    }

    private fun speakNow(text: String) {
        val t = tts ?: return
        runCatching {
            t.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "caller")
        }.onFailure { AppLog.w("announce failed", it) }
    }

    private fun audio() = context.getSystemService(AudioManager::class.java)

    private fun headphones(): Boolean = audio()?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.any {
        it.type in setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLE_HEADSET,
        )
    } == true
}
