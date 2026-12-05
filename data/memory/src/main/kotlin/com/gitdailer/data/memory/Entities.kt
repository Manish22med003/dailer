package com.gitdailer.data.memory

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Where a conversation's audio came from. */
enum class Source { VOICE_NOTE, CALL_MIC, IMPORT, SHARE, RECORDER_FOLDER }

enum class Stage { NONE, QUEUED, DECODING, TRANSCRIBING, SUMMARISING, DONE, FAILED, UNSUPPORTED, NO_SPEECH }

@Entity(tableName = "conversation", indices = [Index("contactKey"), Index("startedAt")])
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val titleEnc: String?,
    val source: Source,
    val contactKey: String?,
    val contactNameEnc: String?,
    val numberEnc: String?,
    val startedAt: Long,
    val zoneId: String,
    val durationMs: Long,
    /** Relative to the app's private audio folder. Null once audio is deleted. */
    val audioPath: String?,
    val audioMime: String?,
    val audioBytes: Long,
    /** Per-file AES key, wrapped by the Keystore key. Deleting it crypto-shreds the file. */
    val audioKey: String?,
    /** 120 peak values (0–255) for the waveform; not sensitive on its own. */
    val waveform: ByteArray?,
    val stage: Stage,
    val stageDetail: String?,
    val favourite: Boolean = false,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val important: Boolean = false,
    /** Per-conversation retention override (RetentionMode name). */
    val retention: String? = null,
    val noteEnc: String? = null,
    /** Speaker cluster the user said is their own voice. */
    val meSpeaker: Int? = null,
    val speakers: Int = 0,
    val interrupted: Boolean = false,
    /** True while the recorder is still writing; used for crash recovery. */
    val recording: Boolean = false,
    val language: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "segment",
    foreignKeys = [ForeignKey(ConversationEntity::class, ["id"], ["conversationId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["conversationId", "idx"], unique = true)],
)
data class SegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val idx: Int,
    val startMs: Long,
    val endMs: Long,
    val speaker: Int,
    val speakerConfidence: Float,
    val textEnc: String,
    val confidence: Float?,
    val edited: Boolean = false,
)

@Entity(
    tableName = "summary",
    foreignKeys = [ForeignKey(ConversationEntity::class, ["id"], ["conversationId"], onDelete = ForeignKey.CASCADE)],
)
data class SummaryEntity(
    @PrimaryKey val conversationId: Long,
    val jsonEnc: String,
    val origin: String,
    val detailed: Boolean,
    val generatedAt: Long,
)

@Entity(
    tableName = "action_item",
    foreignKeys = [ForeignKey(ConversationEntity::class, ["id"], ["conversationId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("conversationId"), Index("contactKey"), Index("status")],
)
data class ActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val kind: String,
    /** ME, THEM or UNKNOWN at the time of extraction; recomputed when speakers are reassigned. */
    val owner: String,
    val responsibleSpeaker: Int?,
    val textEnc: String,
    val dueAt: Long?,
    val dueAmbiguous: Boolean,
    val duePhraseEnc: String?,
    val segmentIdx: Int,
    val startMs: Long,
    val confidence: Float,
    val status: String,
    val reminderId: Long?,
    val contactKey: String?,
    val dedupeKey: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "memory_fact", indices = [Index("contactKey")])
data class FactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactKey: String,
    val textEnc: String,
    /** Null for facts the user typed. Kept (not cascaded) so a fact survives "summary only" retention. */
    val conversationId: Long?,
    val segmentIdx: Int?,
    val sourceAt: Long,
    /** SUGGESTED until the user confirms; only CONFIRMED facts appear in briefs and answers. */
    val state: String,
    val pinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "contact_policy")
data class ContactPolicyEntity(
    @PrimaryKey val contactKey: String,
    /** Opening this contact's conversations needs biometric unlock every time. */
    val locked: Boolean = false,
    /** Excluded from search, Ask and AI processing. */
    val excludeFromAi: Boolean = false,
    /** The record button is never offered for this contact. */
    val neverRecord: Boolean = false,
)

@Entity(tableName = "processing_job")
data class JobEntity(
    @PrimaryKey val conversationId: Long,
    val stage: Stage,
    /** Next utterance to recognise: work resumes here after a crash or reboot. */
    val nextUtterance: Int,
    /** Utterance plan as "start,end,speaker,confidence;…" (timings only, no words). */
    val plan: String?,
    val attempts: Int,
    val error: String?,
    val updatedAt: Long,
)
