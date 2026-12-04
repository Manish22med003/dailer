package com.gitdailer.data.local.notes

import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * A follow-up found in a call note: why to call again and when. [timeGiven] is false when the note
 * named no time and the suggestion falls back to tomorrow 10 AM, so the UI leaves it off until tapped.
 */
data class FollowUp(val reason: String, val dueAt: Long, val timeGiven: Boolean, val fromAi: Boolean = false)

object FollowUps {
    private val task = Regex(
        """\b(follow(?:\s|-)?up(?: on| about| with)?|get back to (?:him|her|them|me)?(?: (?:on|about|with))?|remind me to|need to|have to|must|promised to|will|i'll|to do:?|send|share|confirm|check|ask (?:him|her|them)? ?(?:about)?)\b""",
    )
    private val callWords = Regex("""\b(call(?:ing)?|ring)(?: (?:him|her|them|back|again))*\b""")

    /** Rule-based, offline: the explicit call-back time from [NoteExtractor], or a task phrase with no time. */
    fun fromRules(note: String, now: ZonedDateTime): FollowUp? {
        NoteExtractor.extract(note, now)?.let { r -> return FollowUp(reasonOf(r.phrase), r.dueAt, timeGiven = true) }
        val t = note.lowercase().replace(Regex("\\s+"), " ")
        val m = task.find(t) ?: return null
        val start = t.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), m.range.first).let { if (it < 0) 0 else it + 1 }
        val end = t.indexOfAny(charArrayOf('.', '!', '?', '\n'), m.range.last).let { if (it < 0) t.length else it }
        val sentence = t.substring(start, end).trim()
        if (sentence.split(' ').size < 3) return null
        return FollowUp(reasonOf(sentence), defaultTime(now), timeGiven = false)
    }

    /** Tomorrow at 10 AM. */
    fun defaultTime(now: ZonedDateTime): Long =
        now.toLocalDate().plusDays(1).atTime(LocalTime.of(10, 0)).atZone(now.zone).toInstant().toEpochMilli()

    /** "call her back friday at 5 to send the quote" → "Send the quote" when possible, otherwise the sentence. */
    fun reasonOf(sentence: String): String {
        val s = sentence.trim().trimEnd('.', '!', '?')
        val about = Regex("""\b(?:to|about|regarding|re|for|so (?:she|he|they) can|and)\b\s+(.{4,})$""").find(callWords.replace(s, "").trim())
        val core = about?.groupValues?.get(1)?.takeIf { !callWords.containsMatchIn(it) && it.split(' ').size >= 2 } ?: s
        return core.trim().replaceFirstChar { it.uppercase() }.take(90)
    }

    fun aiPrompt(name: String, note: String): String = """
        From this note about a phone call with $name, list the things the user must follow up on.
        Answer only with lines in the form: reason | when
        "reason" is a short task (under 8 words, e.g. "Send the quote"). "when" is the time from the note, or "none".
        If there is nothing to follow up, answer: none
        Note: ${note.take(1500)}
    """.trimIndent()

    /** Parses "reason | when" lines; unknown or missing times fall back to tomorrow 10 AM (not given). */
    fun parseAi(raw: String?, now: ZonedDateTime, max: Int = 3): List<FollowUp> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim().trimStart('-', '*', '•', ' ').removeSurrounding("\"") }
            .filter { it.contains('|') }
            .mapNotNull { line ->
                val (reason, whenText) = line.split('|', limit = 2).map { it.trim() }
                if (reason.length !in 3..90 || reason.equals("none", true) || reason.contains("http", true) || reason.contains('{')) return@mapNotNull null
                val due = whenText.takeUnless { it.isBlank() || it.equals("none", true) }
                    ?.let { NoteExtractor.extract("call back $it", now)?.dueAt }
                FollowUp(reason.replaceFirstChar { it.uppercase() }, due ?: defaultTime(now), timeGiven = due != null, fromAi = true)
            }
            .distinctBy { it.reason.lowercase() }
            .take(max)
            .toList()
    }
}
