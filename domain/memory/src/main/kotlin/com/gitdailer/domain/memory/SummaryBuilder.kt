package com.gitdailer.domain.memory

import java.time.ZonedDateTime
import kotlin.math.ln

/**
 * Builds the A–K conversation summary without any AI model: every line is a sentence that was actually
 * said (or a list of those), so it can be shown as "Extracted (no AI)" with its timestamp. This always
 * runs; an on-device model may later rewrite the executive summary through [AiSummary], grounded on the
 * same segments.
 */
object SummaryBuilder {
    fun build(
        segments: List<Segment>,
        actions: List<ExtractedAction>,
        map: SpeakerMap,
        contactName: String?,
        anchor: ZonedDateTime,
        detailed: Boolean = false,
    ): ConversationSummary {
        val them = contactName?.takeIf { it.isNotBlank() } ?: "them"
        val ranked = rankSentences(segments)
        val execCount = if (detailed) 6 else 3
        val executive = ranked.take(execCount).sortedBy { it.startMs }
        val topics = topics(segments, if (detailed) 8 else 5)
        val obligations = actions.filter { it.isObligation }
        fun label(a: ExtractedAction): String {
            val due = a.due?.takeIf { !it.ambiguous && it.atMillis != null }?.let { " (${it.phrase})" } ?: ""
            return a.text + due
        }
        val mine = obligations.filter { map.meSpeaker != null && map.partyOf(a(it)) == Party.ME }
        val theirs = obligations.filter { it !in mine }
        val decisions = actions.filter { it.kind == ActionKind.DECISION }
        val questions = actions.filter { it.kind == ActionKind.QUESTION }
        val unresolved = questions.filter { q -> !answered(q, segments) }
        val important = (decisions.map { Cited(it.text, it.segmentIdx, it.startMs) } +
            ranked.filter { r -> Regex("""\d|₹|lakh|crore|important|zaroori|urgent|deadline|must""", RegexOption.IGNORE_CASE).containsMatchIn(r.text) })
            .distinctBy { it.segmentIdx }.take(if (detailed) 8 else 4)
        val next = obligations.sortedWith(compareBy({ it.due?.atMillis ?: Long.MAX_VALUE }, { it.startMs }))
            .map { Cited(whoPrefix(it, map, them) + label(it), it.segmentIdx, it.startMs) }
        val followUp = when {
            theirs.isNotEmpty() && map.meSpeaker != null -> "Check with $them about: ${Text.clip(theirs.first().text, 80)}"
            unresolved.isNotEmpty() -> "Get an answer to: ${Text.clip(unresolved.first().text, 80)}"
            mine.isNotEmpty() -> "Do what you promised: ${Text.clip(mine.first().text, 80)}"
            else -> null
        }
        return ConversationSummary(
            executive = executive,
            topics = topics,
            important = important,
            decisions = decisions.map { Cited(it.text, it.segmentIdx, it.startMs) },
            myCommitments = mine.map { Cited(label(it), it.segmentIdx, it.startMs) },
            theirCommitments = theirs.map { Cited((if (map.meSpeaker == null) whoPrefix(it, map, them) else "") + label(it), it.segmentIdx, it.startMs) },
            questions = questions.map { Cited(it.text, it.segmentIdx, it.startMs) },
            unresolved = unresolved.map { Cited(it.text, it.segmentIdx, it.startMs) },
            datesAndNumbers = ActionExtractor.numbersAndDates(segments, anchor).take(if (detailed) 12 else 6),
            nextSteps = next,
            followUp = followUp,
            origin = SummaryOrigin.EXTRACTED,
            detailed = detailed,
        )
    }

    private fun a(x: ExtractedAction) = x.responsibleSpeaker ?: x.speaker

    fun speakerLabel(speaker: Int, map: SpeakerMap, them: String): String = when (map.partyOf(speaker)) {
        Party.ME -> "You"
        Party.THEM -> them
        Party.UNKNOWN -> "Speaker ${speaker + 1}"
    }

    private fun whoPrefix(x: ExtractedAction, map: SpeakerMap, them: String): String =
        x.responsibleSpeaker?.let { speakerLabel(it, map, them) + ": " } ?: ""

    /** A question counts as answered when the other speaker replies with substance within two turns. */
    private fun answered(q: ExtractedAction, segments: List<Segment>): Boolean {
        val pos = segments.indexOfFirst { it.idx == q.segmentIdx }
        if (pos < 0) return false
        return segments.drop(pos + 1).take(2).any { r ->
            r.speaker != q.speaker && Text.contentTokens(r.text).size >= 2 &&
                !Regex("""\b(don't know|not sure|will check|i'll check|pata nahi|dekh ke batata|confirm karke)\b""").containsMatchIn(Text.normalize(r.text))
        }
    }

    /** Sentences scored by how many of the conversation's frequent content words they carry (TF-IDF-lite). */
    fun rankSentences(segments: List<Segment>): List<Cited> {
        val sentences = segments.flatMap { s -> Text.sentences(s.text).map { Cited(it, s.idx, s.startMs) } }
            .filter { Text.contentTokens(it.text).size >= 3 }
        if (sentences.isEmpty()) return emptyList()
        val df = HashMap<String, Int>()
        sentences.forEach { c -> Text.stems(c.text).toSet().forEach { df[it] = (df[it] ?: 0) + 1 } }
        val n = sentences.size.toDouble()
        fun score(c: Cited): Double {
            val st = Text.stems(c.text)
            if (st.isEmpty()) return 0.0
            val tf = st.groupingBy { it }.eachCount()
            val sum = tf.entries.sumOf { (t, f) -> f * (df[t]!! - 1).coerceAtLeast(0) * ln(1 + n / df[t]!!) }
            return sum / (3 + st.size) + if (ActionExtractor.classify(c.text) in setOf(ActionKind.DECISION, ActionKind.COMMITMENT)) 0.5 else 0.0
        }
        return sentences.map { it to score(it) }.sortedByDescending { it.second }.map { it.first }.distinctBy { Text.dedupeKey(it.text, null) }
    }

    fun topics(segments: List<Segment>, max: Int): List<String> {
        val counts = HashMap<String, Int>(); val surface = HashMap<String, MutableMap<String, Int>>(); val spread = HashMap<String, MutableSet<Int>>()
        for (s in segments) for (t in Text.contentTokens(s.text)) {
            if (t.length < 4 || t.all { it.isDigit() }) continue
            val st = Text.stem(t)
            counts[st] = (counts[st] ?: 0) + 1
            surface.getOrPut(st) { HashMap() }.merge(t, 1, Int::plus)
            spread.getOrPut(st) { HashSet() } += s.idx
        }
        return counts.entries.filter { (spread[it.key]?.size ?: 0) >= 2 }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(max).map { e -> surface[e.key]!!.maxBy { it.value }.key }
    }
}
