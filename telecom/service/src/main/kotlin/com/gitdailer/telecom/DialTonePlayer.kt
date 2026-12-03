package com.gitdailer.telecom

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.provider.Settings
import com.gitdailer.core.common.AppLog
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local keypad feedback tones (not sent to the network). Silent when the ringer is silent or on
 * vibrate, or when the system "dial pad tones" setting is off.
 */
@Singleton
class DialTonePlayer @Inject constructor(@ApplicationContext private val context: Context) {
    private var generator: ToneGenerator? = null
    private val audio get() = context.getSystemService(AudioManager::class.java)

    fun start() {
        if (generator != null) return
        generator = runCatching { ToneGenerator(AudioManager.STREAM_DTMF, TONE_VOLUME) }.onFailure { AppLog.w("tone generator unavailable") }.getOrNull()
    }

    fun stop() { runCatching { generator?.release() }; generator = null }

    fun play(key: Char, enabledInApp: Boolean) {
        if (!enabledInApp || !systemAllows()) return
        val tone = TONES[key] ?: return
        runCatching { (generator ?: run { start(); generator })?.startTone(tone, TONE_LENGTH_MS) }
    }

    private fun systemAllows(): Boolean {
        val mode = runCatching { audio?.ringerMode }.getOrNull() ?: return false
        if (mode == AudioManager.RINGER_MODE_SILENT || mode == AudioManager.RINGER_MODE_VIBRATE) return false
        return runCatching { Settings.System.getInt(context.contentResolver, Settings.System.DTMF_TONE_WHEN_DIALING, 1) == 1 }.getOrDefault(true)
    }

    private companion object {
        const val TONE_VOLUME = 80
        const val TONE_LENGTH_MS = 150
        val TONES = mapOf(
            '0' to ToneGenerator.TONE_DTMF_0, '1' to ToneGenerator.TONE_DTMF_1, '2' to ToneGenerator.TONE_DTMF_2,
            '3' to ToneGenerator.TONE_DTMF_3, '4' to ToneGenerator.TONE_DTMF_4, '5' to ToneGenerator.TONE_DTMF_5,
            '6' to ToneGenerator.TONE_DTMF_6, '7' to ToneGenerator.TONE_DTMF_7, '8' to ToneGenerator.TONE_DTMF_8,
            '9' to ToneGenerator.TONE_DTMF_9, '*' to ToneGenerator.TONE_DTMF_S, '#' to ToneGenerator.TONE_DTMF_P,
        )
    }
}
