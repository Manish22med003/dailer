package com.gitdailer.domain.memory

import kotlinx.serialization.Serializable

/** One transcribed utterance. [speaker] is a cluster index (0, 1, …) until the user names it. */
data class Segment(
    val idx: Int,
    val startMs: Long,
    val endMs: Long,
    val speaker: Int,
    val text: String,
    /** Recogniser confidence 0..1, or null when the engine gave none. */
    val confidence: Float? = null,
)

/** Who a speaker cluster is, from the user's point of view. */
enum class Party { ME, THEM, UNKNOWN }

/** Maps cluster indexes to parties. [meSpeaker] null means the user hasn't said which voice is theirs. */
data class SpeakerMap(val meSpeaker: Int?) {
    fun partyOf(speaker: Int): Party = when (meSpeaker) {
        null -> Party.UNKNOWN
        speaker -> Party.ME
        else -> Party.THEM
    }
}

enum class ActionKind {
    /** "I will send it" — the speaker took on an obligation. */
    COMMITMENT,
    /** "Please send it" — the speaker asked the other person; becomes the other person's obligation if accepted. */
    REQUEST,
    /** "Maybe we should…" — never an obligation on its own. */
    SUGGESTION,
    DECISION,
    QUESTION,
}

/** Confidence below this is shown as "uncertain" and never becomes a permanent fact or automatic reminder. */
const val UNCERTAIN_BELOW = 0.6f

data class ResolvedDate(
    /** Epoch millis of the resolved moment, or null when the phrase was ambiguous. */
    val atMillis: Long?,
    /** The words the date came from, e.g. "next Friday", "kal". */
    val phrase: String,
    /** True when the phrase has more than one reasonable reading; the UI must ask. */
    val ambiguous: Boolean,
    /** True when a clock time was stated; otherwise a default time of day was used. */
    val timeGiven: Boolean,
)

data class ExtractedAction(
    val kind: ActionKind,
    val text: String,
    /** Speaker cluster who said it. */
    val speaker: Int,
    /** Who is responsible: the speaker for commitments, the listener for accepted requests. */
    val responsibleSpeaker: Int?,
    val due: ResolvedDate?,
    val segmentIdx: Int,
    val startMs: Long,
    val confidence: Float,
) {
    /** Only commitments and requests can become obligations; suggestions, decisions and questions never do. */
    val isObligation: Boolean get() = kind == ActionKind.COMMITMENT || kind == ActionKind.REQUEST

    /** Stable key used to avoid proposing the same reminder twice. */
    val dedupeKey: String get() = Text.dedupeKey(text, responsibleSpeaker)
}

/** A cited fact in a summary: the text and the segment index it came from. */
@Serializable
data class Cited(val text: String, val segmentIdx: Int, val startMs: Long)

@Serializable
enum class SummaryOrigin { EXTRACTED, ON_DEVICE_AI }

/** Sections A–K of the brief. Every item carries its source segment. */
@Serializable
data class ConversationSummary(
    val executive: List<Cited>,
    val topics: List<String>,
    val important: List<Cited>,
    val decisions: List<Cited>,
    val myCommitments: List<Cited>,
    val theirCommitments: List<Cited>,
    val questions: List<Cited>,
    val unresolved: List<Cited>,
    val datesAndNumbers: List<Cited>,
    val nextSteps: List<Cited>,
    val followUp: String?,
    val origin: SummaryOrigin,
    val detailed: Boolean,
) {
    fun toJson(): String = JSON.encodeToString(serializer(), this)

    val isEmpty: Boolean get() = executive.isEmpty() && important.isEmpty() && decisions.isEmpty() &&
        myCommitments.isEmpty() && theirCommitments.isEmpty() && questions.isEmpty()
}

internal val JSON = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }

fun summaryFromJson(json: String): ConversationSummary? =
    runCatching { JSON.decodeFromString(ConversationSummary.serializer(), json) }.getOrNull()
