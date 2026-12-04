package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType

/** What to remember before picking up: last real conversation, unanswered tries since, latest note. */
data class CallBrief(
    val lastTalkedAt: Long?,
    val lastTalkSeconds: Long,
    /** Their calls you didn't answer since the last conversation. */
    val missedSince: Int,
    val note: String?,
) {
    val isEmpty: Boolean get() = lastTalkedAt == null && missedSince == 0 && note == null
}

object CallBriefBuilder {
    /** [history] must contain only this person's calls (any order); [note] is the newest note text, if any. */
    fun build(history: List<CallLogEntry>, note: String?): CallBrief {
        val sorted = history.sortedByDescending { it.date }
        val lastTalk = sorted.firstOrNull { it.durationSeconds > 0 && (it.type == CallType.INCOMING || it.type == CallType.OUTGOING || it.type == CallType.ANSWERED_EXTERNALLY) }
        val missed = sorted.takeWhile { it !== lastTalk }.count { it.type == CallType.MISSED || it.type == CallType.REJECTED }
        val cleanNote = note?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()?.let { if (it.length > 90) it.take(87).trimEnd() + "…" else it }
        return CallBrief(lastTalk?.date, lastTalk?.durationSeconds ?: 0, missed, cleanNote)
    }
}
