package com.gitdailer.core.recording

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What this phone allows, learned from a real attempt, never from a device list. */
enum class InCallCapability {
    /** Not tried yet on this phone and Android build. */
    UNKNOWN,
    /** Android let Git Dailer hear the microphone during a call (usually your side only). */
    MIC_ALLOWED,
    /** Android silenced the microphone for Git Dailer during the call. Normal on stock Android 10+. */
    SILENCED,
}

/**
 * Detects honestly whether recording during a call works. The only test is a user-started recording
 * during a call: the platform reports silencing through `AudioRecordingConfiguration.isClientSilenced()`
 * and a silenced capture is digital silence. The result is kept per Android build (an update can change
 * it). Two-sided call audio (`VOICE_CALL`) needs a system permission and is never attempted.
 */
@Singleton
class RecordingCapabilityDetector @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("memory_capability", Context.MODE_PRIVATE)
    private val key get() = "incall:" + Build.FINGERPRINT
    private val _state = MutableStateFlow(read())
    val state: StateFlow<InCallCapability> = _state.asStateFlow()

    private fun read() = runCatching { InCallCapability.valueOf(prefs.getString(key, null) ?: "") }.getOrDefault(InCallCapability.UNKNOWN)

    fun record(result: InCallCapability) {
        prefs.edit().putString(key, result.name).putLong("$key:at", System.currentTimeMillis()).apply()
        _state.value = result
    }

    fun reset() = record(InCallCapability.UNKNOWN)

    /** Voice notes, imports and the phone maker's recorder folder work everywhere. */
    val voiceNotesSupported: Boolean get() = true

    companion object {
        /** Below this level a capture is treated as platform-silenced (real rooms are never this quiet). */
        const val SILENCE_DB = -85.0
        const val CHECK_AFTER_MS = 3_000L
    }
}
