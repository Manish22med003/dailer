package com.gitdailer.data.memory

import com.gitdailer.domain.memory.ActionKind
import com.gitdailer.domain.memory.ActionStatus
import com.gitdailer.domain.memory.Party
import com.gitdailer.domain.memory.RetentionMode
import com.gitdailer.domain.memory.Segment
import com.gitdailer.domain.memory.SpeakerMap
import java.time.ZoneId

/** A conversation with its text fields decrypted, for the UI. */
data class Conversation(
    val id: Long,
    val title: String,
    val source: Source,
    val contactKey: String?,
    val contactName: String?,
    val number: String?,
    val startedAt: Long,
    val zone: ZoneId,
    val durationMs: Long,
    val hasAudio: Boolean,
    val audioBytes: Long,
    val waveform: ByteArray?,
    val stage: Stage,
    val stageDetail: String?,
    val favourite: Boolean,
    val pinned: Boolean,
    val archived: Boolean,
    val important: Boolean,
    val retention: RetentionMode?,
    val note: String?,
    val meSpeaker: Int?,
    val speakers: Int,
    val interrupted: Boolean,
    val language: String?,
) {
    val speakerMap: SpeakerMap get() = SpeakerMap(meSpeaker)
    val processing: Boolean get() = stage in setOf(Stage.QUEUED, Stage.DECODING, Stage.TRANSCRIBING, Stage.SUMMARISING)
    override fun equals(other: Any?) = other is Conversation && other.id == id && other.title == title && other.stage == stage &&
        other.favourite == favourite && other.pinned == pinned && other.archived == archived && other.important == important &&
        other.note == note && other.meSpeaker == meSpeaker && other.contactKey == contactKey && other.hasAudio == hasAudio &&
        other.stageDetail == stageDetail && other.retention == retention && other.durationMs == durationMs && other.contactName == contactName &&
        other.language == language && other.speakers == speakers && other.interrupted == interrupted && other.waveform.contentEquals(waveform)
    override fun hashCode() = id.hashCode()
}

data class TranscriptLine(
    val id: Long,
    val idx: Int,
    val startMs: Long,
    val endMs: Long,
    val speaker: Int,
    val speakerConfidence: Float,
    val text: String,
    val confidence: Float?,
    val edited: Boolean,
) {
    fun toSegment() = Segment(idx, startMs, endMs, speaker, text, confidence)
}

data class ActionItem(
    val id: Long,
    val conversationId: Long,
    val kind: ActionKind,
    val owner: Party,
    val responsibleSpeaker: Int?,
    val text: String,
    val dueAt: Long?,
    val dueAmbiguous: Boolean,
    val duePhrase: String?,
    val segmentIdx: Int,
    val startMs: Long,
    val confidence: Float,
    val status: ActionStatus,
    val reminderId: Long?,
    val contactKey: String?,
    val contactName: String?,
    val conversationAt: Long,
)

data class MemoryFact(
    val id: Long,
    val contactKey: String,
    val text: String,
    val conversationId: Long?,
    val segmentIdx: Int?,
    val sourceAt: Long,
    val confirmed: Boolean,
    val pinned: Boolean,
)

data class ContactPolicy(val contactKey: String, val locked: Boolean, val excludeFromAi: Boolean, val neverRecord: Boolean)

/** One key per person: the contact's lookup key, or "tel:" + digits for numbers that aren't contacts. */
object ContactKeys {
    fun of(lookupKey: String?, number: String?): String? =
        lookupKey?.takeIf { it.isNotBlank() } ?: number?.filter(Char::isDigit)?.takeIf { it.length >= 5 }?.let { "tel:" + it.takeLast(10) }
}
