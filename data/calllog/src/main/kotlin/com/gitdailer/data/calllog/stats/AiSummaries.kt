package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Prompts for the optional on-device model. They hold only facts already on the screen (times,
 * durations, the user's own notes) and ask for a short plain answer; [clean] rejects anything odd.
 */
object AiSummaries {
    private val day = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    /** "Summarise with AI" on a contact: relationship rhythm plus what the notes say. */
    fun contactPrompt(name: String, calls: List<CallLogEntry>, notes: List<String>, now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (calls.isEmpty() && notes.isEmpty()) return null
        val talked = calls.filter { (it.type == CallType.INCOMING || it.type == CallType.OUTGOING) && it.durationSeconds > 0 }
        val missed = calls.count { it.type == CallType.MISSED }
        val last = talked.maxByOrNull { it.date }
        val facts = buildList {
            add("Calls in history: ${calls.size} (${talked.size} conversations, $missed missed).")
            if (talked.isNotEmpty()) add("Total talk time: ${talked.sumOf { it.durationSeconds } / 60} minutes.")
            if (last != null) {
                val days = ((now - last.date) / 86_400_000L).coerceAtLeast(0)
                add("Last conversation: ${day.format(Instant.ofEpochMilli(last.date).atZone(zone))} ($days days ago), ${last.durationSeconds / 60} min.")
            }
            notes.take(8).forEachIndexed { i, n -> add("Note ${i + 1}: ${n.take(400)}") }
            basicContactSummary(calls, emptyList(), now, zone)?.let { add("Patterns: $it") }
        }
        return """
            Write 2 or 3 short sentences that remind the user what matters about $name before calling.
            Mention open promises, follow-ups or dates from the notes first. Use only these facts; do not invent anything.
            ${facts.joinToString("\n")}
        """.trimIndent()
    }

    /**
     * The summary built without AI, so the card always has an answer: talk time, when you last spoke, how
     * often and when you usually talk, calls that didn't connect, and the latest note. Null with no data.
     */
    fun basicContactSummary(calls: List<CallLogEntry>, notes: List<String>, now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (calls.isEmpty() && notes.isEmpty()) return null
        val talked = calls.filter { (it.type == CallType.INCOMING || it.type == CallType.OUTGOING) && it.durationSeconds > 0 }
        val lines = mutableListOf<String>()
        if (talked.isNotEmpty()) {
            val total = talked.sumOf { it.durationSeconds }
            val last = talked.maxBy { it.date }
            val days = ((now - last.date) / 86_400_000L).coerceAtLeast(0)
            val ago = when (days) { 0L -> "today"; 1L -> "yesterday"; else -> "$days days ago" }
            lines += "${plural(talked.size, "conversation")}, ${minutes(total)} in total. Last talked $ago (${day.format(Instant.ofEpochMilli(last.date).atZone(zone))}) for ${minutes(last.durationSeconds)}."
            if (talked.size >= 3) {
                val avg = total / talked.size
                val part = talked.groupingBy { partOfDay(Instant.ofEpochMilli(it.date).atZone(zone).hour) }.eachCount().maxBy { it.value }.key
                val weekday = talked.groupingBy { Instant.ofEpochMilli(it.date).atZone(zone).dayOfWeek }.eachCount()
                    .maxBy { it.value }.key.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
                lines += "You usually talk in the $part, most often on ${weekday}s; a call lasts about ${minutes(avg)}."
            }
            val month = 30 * 86_400_000L
            val thisMonth = talked.count { now - it.date < month }
            val lastMonth = talked.count { now - it.date in month until 2 * month }
            if (thisMonth + lastMonth >= 2) lines += when {
                thisMonth > lastMonth -> "You're talking more than last month ($thisMonth vs $lastMonth)."
                thisMonth < lastMonth -> "You're talking less than last month ($thisMonth vs $lastMonth)."
                else -> "Same as last month: $thisMonth conversations."
            }
        } else if (calls.isNotEmpty()) {
            lines += "${plural(calls.size, "call")} in your history, but no conversation yet."
        }
        val unanswered = calls.count { now - it.date < 7 * 86_400_000L && (it.type == CallType.MISSED || (it.type == CallType.OUTGOING && it.durationSeconds == 0L)) }
        if (unanswered > 0) lines += "${plural(unanswered, "call")} didn't connect this week."
        notes.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { n ->
            lines += "Latest note: “${if (n.length > 140) n.take(139).trimEnd() + "…" else n}”"
        }
        return lines.joinToString(" ").takeIf { it.isNotBlank() }
    }

    private fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"
    private fun minutes(seconds: Long): String {
        val m = (seconds + 30) / 60
        return when { seconds < 60 -> "$seconds sec"; m < 60 -> "$m min"; else -> "${m / 60} h ${m % 60} min" }
    }
    private fun partOfDay(hour: Int) = when (hour) { in 5..11 -> "morning"; in 12..16 -> "afternoon"; in 17..21 -> "evening"; else -> "night" }

    /** One warm sentence for the Calls Wrapped card. */
    fun wrappedPrompt(w: Wrapped): String = """
        Write one short, warm sentence (under 25 words) about this person's year of phone calls. Use only these facts.
        Year ${w.year}: ${w.calls} calls with ${w.people} people, ${w.talkSeconds / 3600} hours talking, ${w.missed} missed.
        ${w.topPerson?.let { "Most time with ${it.label}, ${it.seconds / 60} minutes." } ?: ""}
        ${w.favouriteWeekday?.let { "Favourite day: ${it.name.lowercase().replaceFirstChar(Char::uppercase)}." } ?: ""}
        ${if (w.newPeople > 0) "${w.newPeople} new people." else ""}
    """.trimIndent()

    /** Plain text only, sensible length; null when the model returned nothing usable. */
    fun clean(raw: String?, max: Int = 420): String? {
        val t = raw?.trim()?.removeSurrounding("\"")?.trim()?.replace(Regex("\\s*\\n+\\s*"), " ") ?: return null
        return t.takeIf { it.length in 12..max && !it.contains("http", true) && !it.contains('{') && !it.contains("<") }
    }
}
