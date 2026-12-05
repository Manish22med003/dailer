package com.gitdailer.core.recording

import com.gitdailer.data.memory.AsrEngine
import com.gitdailer.data.memory.MemorySettings
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Chooses the speech-to-text engines for a conversation, in the order to try them. With the default
 * (automatic) setting the phone's own on-device recogniser goes first where it exists, and Git Dailer's
 * offline model takes over when the phone has no recogniser or not the language. Never a cloud engine.
 */
@Singleton
class TranscriptionEngines @Inject constructor(
    private val phone: OnDeviceSpeechEngine,
    private val offline: VoskEngine,
    private val settings: MemorySettings,
) {
    fun candidates(languageTag: String?): List<TranscriptionEngine> {
        val phoneOk = phone.available()
        val offlineOk = offline.modelFor(languageTag) != null
        return when (settings.get().engine) {
            AsrEngine.PHONE -> listOfNotNull(phone.takeIf { phoneOk })
            AsrEngine.OFFLINE -> listOfNotNull(offline.takeIf { offlineOk })
            AsrEngine.AUTO -> listOfNotNull(phone.takeIf { phoneOk }, offline.takeIf { offlineOk })
        }
    }

    /** True if any engine could run on this phone at all (for settings and messages). */
    fun anyAvailable(): Boolean = phone.available() || offline.available()

    fun closeAll() { phone.close(); offline.close() }
}
