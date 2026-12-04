package com.gitdailer.domain.memory

/** What to keep. Each step down removes more and cannot be undone. */
enum class RetentionMode {
    /** Audio, transcript, summary and actions. */
    KEEP_ALL,
    /** Deletes audio; the transcript can still be searched and read, but not replayed. */
    TRANSCRIPT_ONLY,
    /** Deletes audio and transcript; summary, actions and facts remain, without the words they came from. */
    SUMMARY_ONLY,
    /** Deletes the conversation entirely, including its reminders' links. */
    DELETE_ALL,
}

data class RetentionRule(val mode: RetentionMode, val afterDays: Int)

data class RetentionSubject(
    val createdAt: Long,
    val hasAudio: Boolean,
    val hasTranscript: Boolean,
    val pinned: Boolean,
    val favourite: Boolean,
    /** A per-conversation choice made by the user; overrides the global rule. */
    val override: RetentionMode?,
)

enum class RetentionStep { DELETE_AUDIO, DELETE_TRANSCRIPT, DELETE_ALL }

object RetentionPolicy {
    /** Global presets offered in Settings, in the order shown. */
    val PRESETS = listOf(
        RetentionRule(RetentionMode.KEEP_ALL, 0),
        RetentionRule(RetentionMode.TRANSCRIPT_ONLY, 30),
        RetentionRule(RetentionMode.TRANSCRIPT_ONLY, 90),
        RetentionRule(RetentionMode.SUMMARY_ONLY, 90),
        RetentionRule(RetentionMode.DELETE_ALL, 365),
    )

    /**
     * What must be removed now. Pinned and favourite conversations are kept by the automatic rule
     * (a per-conversation choice still applies to them, because the user made it explicitly).
     */
    fun due(s: RetentionSubject, global: RetentionRule, now: Long): List<RetentionStep> {
        val explicit = s.override
        val mode = explicit ?: global.mode
        if (mode == RetentionMode.KEEP_ALL) return emptyList()
        if (explicit == null) {
            if (s.pinned || s.favourite) return emptyList()
            if (now - s.createdAt < global.afterDays * 86_400_000L) return emptyList()
        }
        return when (mode) {
            RetentionMode.KEEP_ALL -> emptyList()
            RetentionMode.TRANSCRIPT_ONLY -> listOfNotNull(RetentionStep.DELETE_AUDIO.takeIf { s.hasAudio })
            RetentionMode.SUMMARY_ONLY -> listOfNotNull(RetentionStep.DELETE_AUDIO.takeIf { s.hasAudio }, RetentionStep.DELETE_TRANSCRIPT.takeIf { s.hasTranscript })
            RetentionMode.DELETE_ALL -> listOf(RetentionStep.DELETE_ALL)
        }
    }

    /** Plain-language consequences shown before the user picks a mode. */
    fun explain(mode: RetentionMode): String = when (mode) {
        RetentionMode.KEEP_ALL -> "Keeps the recording, transcript, summary and actions. Uses the most storage."
        RetentionMode.TRANSCRIPT_ONLY -> "Deletes the audio. You can still read and search what was said, but you can't listen to it again or re-transcribe it."
        RetentionMode.SUMMARY_ONLY -> "Deletes the audio and the transcript. Summary, actions and remembered facts stay, but you can't check the exact words any more."
        RetentionMode.DELETE_ALL -> "Deletes everything about the conversation. Reminders you already set stay, but lose their link to it."
    }
}
