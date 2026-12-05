package com.gitdailer.data.memory

import android.content.Context
import com.gitdailer.domain.memory.RetentionPolicy
import com.gitdailer.domain.memory.RetentionStep
import com.gitdailer.domain.memory.RetentionSubject
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Applies retention rules and performs "delete everything". */
@Singleton
class PrivacyAndRetentionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: MemoryDatabase,
    private val repo: ConversationRepository,
    private val audio: AudioStorageManager,
    private val cipher: MemoryCipher,
    private val settings: MemorySettings,
) {
    /** Runs the global and per-conversation rules. Returns how many conversations changed. */
    suspend fun applyRetention(now: Long = System.currentTimeMillis()): Int {
        val rule = settings.get().retention
        var changed = 0
        for (c in db.dao().all()) {
            val steps = RetentionPolicy.due(
                RetentionSubject(c.startedAt, c.audioPath != null, db.dao().segmentCount(c.id) > 0, c.pinned, c.favourite,
                    c.retention?.let { runCatching { com.gitdailer.domain.memory.RetentionMode.valueOf(it) }.getOrNull() }),
                rule, now,
            )
            if (steps.isEmpty() || c.recording) continue
            changed++
            when {
                RetentionStep.DELETE_ALL in steps -> repo.deleteConversation(c.id)
                RetentionStep.DELETE_TRANSCRIPT in steps -> repo.deleteTranscript(c.id)
                RetentionStep.DELETE_AUDIO in steps -> repo.deleteAudio(c.id)
            }
        }
        return changed
    }

    /**
     * Deletes all Conversation Memory: rows, audio files, settings and the Keystore key. With the key gone,
     * nothing that might survive on flash can be decrypted. Reminders already created stay in Reminders.
     */
    suspend fun deleteEverything() {
        db.clearAllTables()
        audio.deleteAll()
        cipher.destroy()
        settings.clear()
    }
}
