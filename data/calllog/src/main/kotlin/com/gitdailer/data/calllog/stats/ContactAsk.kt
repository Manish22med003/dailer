package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.data.local.KoveContract
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * "Ask about this contact": answers questions about one person's calls with plain code (how many,
 * how long, when last, longest, missed) and hands questions about notes ("what did we agree?") to the
 * on-device AI with the notes as its only source. Nothing leaves the phone.
 */
object ContactAsk {
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

    private fun aboutNotes(lower: String) =
        listOf("note", "discuss", "agree", "promise", "said", "talk about", "talked about", "remember", "owe").any { it in lower }

    /** "When did X last contact me?" is the last-call question too (the parser only knows "last call / last time"). */
    private fun parse(question: String): HistoryQuery {
        val q = HistoryQueryParser.parse(question)
        val lower = question.lowercase()
        return if (q.intent != QueryIntent.LAST_CALL && listOf("last contact", "last in touch", "last hear").any { it in lower }) {
            q.copy(intent = QueryIntent.LAST_CALL, confident = true)
        } else q
    }

    /**
     * True for "when did X last contact me?" / "last call" with no period and no call type: the one question where
     * Kove's last SMS is merged in (Kove contract v3, K2 "one ask"). Pass Kove's rows to [answer] as `kove`.
     */
    fun asksLastContact(question: String): Boolean {
        if (aboutNotes(question.lowercase())) return false
        val q = parse(question)
        return q.confident && q.intent == QueryIntent.LAST_CALL && q.period == null && q.type == null
    }

    /**
     * Plain answer, or null when the question is about notes or isn't understood (try [prompt]).
     * [kove]: Kove's `ask` rows for this contact's numbers; used only when [asksLastContact], where the newest of
     * our last call and Kove's last SMS wins.
     */
    fun answer(
        question: String,
        name: String,
        calls: List<CallLogEntry>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        kove: List<KoveContract.AskRow> = emptyList(),
    ): String? {
        val lower = question.lowercase()
        if (aboutNotes(lower)) return null
        val q = parse(question)
        if (!q.confident && q.period == null && q.type == null) return null
        val stat = calls.map { StatCall(it.date, "c", name, it.number, it.type, it.durationSeconds) }
        val a = HistoryQueryRunner.run(q, stat, now, zone)
        val scope = periodWords(q)
        fun day(t: Long) = dayFmt.format(Instant.ofEpochMilli(t).atZone(zone))
        if (kove.isNotEmpty() && asksLastContact(question)) {
            val newest = KoveContract.newestContact(a.last?.date, kove)
            if (newest != null && newest.message) return "Your last contact with $name was a message on ${day(newest.atMs)}."
        }
        return when (q.intent) {
            QueryIntent.LAST_CALL -> a.last?.let { "Your last call with $name was on ${day(it.date)}" + (if (it.durationSeconds > 0) ", ${mins(it.durationSeconds)}." else " (${it.type.name.lowercase()}).") }
                ?: "No calls with $name$scope."
            QueryIntent.LONGEST -> a.longest?.let { "Your longest call with $name$scope was ${mins(it.durationSeconds)}, on ${day(it.date)}." }
                ?: "No conversations with $name$scope."
            QueryIntent.TALK_TIME, QueryIntent.TOP_BY_TIME -> "You talked to $name for ${mins(a.talkSeconds)}$scope, over ${a.talkCalls} ${plural(a.talkCalls, "call")}."
            else -> {
                val kind = q.type?.let { it.name.lowercase() + " " } ?: ""
                "${a.count} ${kind}${plural(a.count, "call")} with $name$scope" + if (q.type == null && a.talkCalls > 0) ", ${mins(a.talkSeconds)} of talking." else "."
            }
        }
    }

    /** AI prompt for questions the plain answer can't take; null when there is nothing to answer from. */
    fun prompt(question: String, name: String, calls: List<CallLogEntry>, notes: List<String>, now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (notes.isEmpty() && calls.isEmpty()) return null
        val facts = buildList {
            AiSummaries.basicContactSummary(calls, emptyList(), now, zone)?.let { add("Call patterns: $it") }
            notes.take(10).forEachIndexed { i, n -> add("Note ${i + 1}: ${n.take(500)}") }
        }
        return """
            Answer the user's question about their contact $name in one or two short sentences.
            Use only the facts below. If they don't answer it, say you couldn't find that in the notes.
            ${facts.joinToString("\n")}
            Question: $question
        """.trimIndent()
    }

    private fun periodWords(q: HistoryQuery): String = when (q.period) {
        null -> ""
        StatsPeriod.DAY -> if (q.offset == 0) " today" else " yesterday"
        StatsPeriod.WEEK -> if (q.offset == 0) " this week" else " last week"
        StatsPeriod.MONTH -> if (q.offset == 0) " this month" else " last month"
        StatsPeriod.YEAR -> if (q.offset == 0) " this year" else " last year"
    }

    private fun mins(s: Long) = when {
        s < 60 -> "$s sec"
        s < 3600 -> "${s / 60} min"
        else -> "${s / 3600} h ${(s % 3600) / 60} min"
    }

    private fun plural(n: Int, w: String) = if (n == 1) w else w + "s"
}
