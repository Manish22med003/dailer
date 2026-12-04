package com.gitdailer.domain.memory

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Everything worth knowing before calling someone, each line traceable to its conversation. */
data class PreCallBrief(
    val lastTalkAt: Long?,
    val lastSummary: String?,
    val lastConversationId: Long?,
    val theyOwe: List<OpenItem>,
    val iOwe: List<OpenItem>,
    val facts: List<String>,
    val conversations: Int,
) {
    val isEmpty: Boolean get() = lastTalkAt == null && theyOwe.isEmpty() && iOwe.isEmpty() && facts.isEmpty()
}

object Briefs {
    fun preCall(
        conversations: List<Pair<Long, Long>>, // id to startedAt
        lastSummaryLine: String?,
        open: List<OpenItem>,
        confirmedFacts: List<String>,
    ): PreCallBrief {
        val last = conversations.maxByOrNull { it.second }
        return PreCallBrief(
            lastTalkAt = last?.second,
            lastSummary = lastSummaryLine,
            lastConversationId = last?.first,
            theyOwe = open.filter { it.owner == Party.THEM }.sortedBy { it.dueAt ?: Long.MAX_VALUE },
            iOwe = open.filter { it.owner == Party.ME }.sortedBy { it.dueAt ?: Long.MAX_VALUE },
            facts = confirmedFacts.take(5),
            conversations = conversations.size,
        )
    }

    fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** Plain-text export of one conversation, for the user to share deliberately. */
    fun exportText(
        title: String,
        startedAt: Long,
        zone: ZoneId,
        segments: List<Segment>,
        map: SpeakerMap,
        contactName: String?,
        summary: ConversationSummary?,
        includeTranscript: Boolean,
    ): String = buildString {
        val them = contactName ?: "Other person"
        appendLine(title)
        appendLine(DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", Locale.getDefault()).format(Instant.ofEpochMilli(startedAt).atZone(zone)))
        summary?.let { s ->
            appendLine()
            appendLine(if (s.origin == SummaryOrigin.ON_DEVICE_AI) "Summary (written by on-device AI, check against the transcript)" else "Summary (extracted, no AI)")
            s.executive.forEach { appendLine("• ${it.text}") }
            fun section(name: String, items: List<Cited>) { if (items.isNotEmpty()) { appendLine(); appendLine(name); items.forEach { appendLine("• ${it.text} [${clock(it.startMs)}]") } } }
            section("Decisions", s.decisions)
            section("You promised", s.myCommitments)
            section(if (map.meSpeaker == null) "Commitments" else "$them promised", s.theirCommitments)
            section("Open questions", s.unresolved)
            section("Next steps", s.nextSteps)
        }
        if (includeTranscript && segments.isNotEmpty()) {
            appendLine(); appendLine("Transcript")
            segments.forEach { appendLine("[${clock(it.startMs)}] ${SummaryBuilder.speakerLabel(it.speaker, map, them)}: ${it.text}") }
        }
        appendLine(); append("Exported from Git Dailer. Recorded and processed on this phone.")
    }
}
