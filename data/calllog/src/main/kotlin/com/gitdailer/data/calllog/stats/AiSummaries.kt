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
        }
        return """
            Write 2 or 3 short sentences that remind the user what matters about $name before calling.
            Mention open promises, follow-ups or dates from the notes first. Use only these facts; do not invent anything.
            ${facts.joinToString("\n")}
        """.trimIndent()
    }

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
