package com.gitdailer.domain.memory

import kotlin.math.ln

/** A searchable piece of the archive. Every answer the app gives points back to one of these. */
data class Doc(
    val conversationId: Long,
    val kind: Kind,
    val text: String,
    val segmentIdx: Int?,
    val startMs: Long?,
    val at: Long,
    val contactKey: String?,
    val contactName: String?,
    val speakerLabel: String? = null,
    val actionKind: ActionKind? = null,
) {
    enum class Kind { SEGMENT, SUMMARY, ACTION, NOTE, FACT }
}

data class Hit(val doc: Doc, val score: Double)

/** A pending obligation as the search engine sees it. */
data class OpenItem(
    val actionId: Long,
    val conversationId: Long,
    val text: String,
    val owner: Party,
    val contactKey: String?,
    val contactName: String?,
    val dueAt: Long?,
    val segmentIdx: Int,
    val startMs: Long,
    val at: Long,
    val kind: ActionKind,
)

/**
 * Answers questions about past conversations without inventing anything. Structured questions
 * ("what's pending", "what did Rahul promise", "decisions last month") are answered from stored action
 * items; free questions use BM25 retrieval over transcript segments, summaries, notes and facts. Every
 * answer is a list of cited snippets; if nothing matches, it says so.
 */
class ConversationSearch(private val docs: List<Doc>) {
    private val k1 = 1.4
    private val b = 0.75
    private val tokens = docs.map { Text.stems(it.text) }
    private val avgLen = tokens.map { it.size }.average().takeIf { !it.isNaN() && it > 0 } ?: 1.0
    private val df: Map<String, Int> = HashMap<String, Int>().also { m -> tokens.forEach { t -> t.toSet().forEach { m[it] = (m[it] ?: 0) + 1 } } }

    fun search(query: String, filter: (Doc) -> Boolean = { true }, limit: Int = 20): List<Hit> {
        val q = Text.stems(query).distinct()
        if (q.isEmpty()) return emptyList()
        val n = docs.size.toDouble()
        return docs.indices.asSequence().filter { filter(docs[it]) }.mapNotNull { i ->
            val tf = tokens[i].groupingBy { it }.eachCount()
            var score = 0.0
            for (t in q) {
                val f = tf[t] ?: continue
                val d = df[t] ?: continue
                val idf = ln(1 + (n - d + 0.5) / (d + 0.5))
                score += idf * f * (k1 + 1) / (f + k1 * (1 - b + b * tokens[i].size / avgLen))
            }
            // Exact phrase bonus, so names and numbers rank first.
            if (Text.normalize(docs[i].text).contains(Text.normalize(query).trim())) score += 2.0
            if (score > 0) Hit(docs[i], score) else null
        }.sortedByDescending { it.score }.take(limit).toList()
    }

    companion object {
        enum class Intent { PENDING, OVERDUE, THEY_PROMISED, I_PROMISED, DECISIONS, QUESTIONS, LAST_TALK, FREE }

        data class Parsed(val intent: Intent, val contactHint: String?, val sinceMs: Long?, val terms: String)

        /** Reads what kind of question this is, which contact it names, and the time window. */
        fun parse(question: String, contactNames: List<String>, now: Long): Parsed {
            val q = Text.normalize(question)
            val contact = contactNames.filter { it.isNotBlank() }.sortedByDescending { it.length }.firstOrNull { name ->
                val n = Text.normalize(name)
                q.contains(n) || n.split(' ').firstOrNull()?.let { first -> first.length >= 3 && Regex("""\b${Regex.escape(first)}\b""").containsMatchIn(q) } == true
            }
            val day = 86_400_000L
            val since = when {
                Regex("""\b(today|aaj)\b""").containsMatchIn(q) -> now - day
                Regex("""\b(this week|last week|past week|is hafte|pichle hafte)\b""").containsMatchIn(q) -> now - 7 * day
                Regex("""\b(this month|last month|past month|is mahine|pichle mahine)\b""").containsMatchIn(q) -> now - 31 * day
                Regex("""\b(this year|last year)\b""").containsMatchIn(q) -> now - 366 * day
                else -> null
            }
            val intent = when {
                Regex("""\b(overdue|late|missed deadline|past due)\b""").containsMatchIn(q) -> Intent.OVERDUE
                Regex("""\b(what did i promise|my promises|i promised|i owe|maine kya|my commitments|what do i need to do|my tasks)\b""").containsMatchIn(q) -> Intent.I_PROMISED
                Regex("""\b(promise|promised|commit|committed|owe|owes|said (he|she|they) would|wada|vaada)\b""").containsMatchIn(q) -> Intent.THEY_PROMISED
                Regex("""\b(pending|open|outstanding|to do|todo|follow ?up|baaki|remaining)\b""").containsMatchIn(q) -> Intent.PENDING
                Regex("""\b(decide|decided|decision|decisions|agreed|final)\b""").containsMatchIn(q) -> Intent.DECISIONS
                Regex("""\b(unanswered|unresolved|questions)\b""").containsMatchIn(q) -> Intent.QUESTIONS
                Regex("""\b(last (talk|spoke|call|conversation)|when did i (last )?(talk|speak)|last time)\b""").containsMatchIn(q) -> Intent.LAST_TALK
                else -> Intent.FREE
            }
            val cleaned = Text.contentTokens(q).filterNot { t ->
                contact?.let { Text.normalize(it).split(' ').contains(t) } == true ||
                    t in setOf("did", "promise", "promised", "pending", "decided", "decision", "decisions", "talk", "say", "said", "conversation", "call", "week", "month", "today", "last")
            }.joinToString(" ")
            return Parsed(intent, contact, since, cleaned)
        }
    }
}
