package com.gitdailer.data.local.notes

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/** A follow-up the user mentioned in a call note, e.g. "call her back tomorrow at 5". */
data class ExtractedReminder(val dueAt: Long, val phrase: String)

/**
 * Finds a call-back request and its time in a spoken or typed note, fully offline. Recognises
 * relative times ("in 2 hours", "in half an hour"), day words ("tonight", "tomorrow morning",
 * "day after tomorrow", "Friday", "next week") and clock times ("at 5", "at 5:30 pm", "at 17:00").
 * Returns null unless the note asks for a follow-up AND names a time, so ordinary notes never
 * create surprise reminders.
 */
object NoteExtractor {
    private val trigger = Regex(
        """\b(call(?:ing)?(?: (?:him|her|them|back|again|me))*|ring(?: (?:him|her|them|back))?|follow(?:\s|-)?up|remind me|get back to|talk again|speak again|check in|catch up|reconnect)\b""",
    )
    private val relative = Regex("""\bin (an?|half an?|a couple of|a few|\d+(?:\.\d+)?|one|two|three|four|five|six|ten|fifteen|twenty|thirty|forty five)\s*(minutes?|mins?|hours?|hrs?|days?|weeks?)\b""")
    private val clock = Regex("""\b(?:at|by|around|@)\s*(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?""")
    /** A time said without "at": "tomorrow 5 pm", "friday 10:30". */
    private val bareClock = Regex("""\b(\d{1,2})(?=:\d{2}|\s*(?:am|pm)\b)(?::(\d{2}))?\s*(am|pm)?""")
    private val noon = Regex("""\b(at|by|around) (noon|midday|midnight)\b""")
    private val weekday = Regex("""\b(?:on |next |this )?(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b""")
    private val words = mapOf("a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0, "six" to 6.0,
        "ten" to 10.0, "fifteen" to 15.0, "twenty" to 20.0, "thirty" to 30.0, "forty five" to 45.0, "half a" to 0.5, "half an" to 0.5,
        "a couple of" to 2.0, "a few" to 3.0)

    fun extract(note: String, now: ZonedDateTime): ExtractedReminder? {
        val t = normalize(note)
        val trig = trigger.find(t) ?: return null
        // Look at the sentence containing the trigger so times elsewhere in a long note don't attach to it.
        val start = t.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), trig.range.first).let { if (it < 0) 0 else it + 1 }
        val end = t.indexOfAny(charArrayOf('.', '!', '?', '\n'), trig.range.last).let { if (it < 0) t.length else it }
        val s = t.substring(start, end)
        val due = time(s, now) ?: return null
        return ExtractedReminder(due.toInstant().toEpochMilli(), s.trim())
    }

    /** "5.30 p.m." → "5:30 pm" so dots inside times don't end the sentence early. */
    internal fun normalize(note: String): String = note.lowercase().replace(Regex("\\s+"), " ")
        .replace(Regex("""\b([ap])\.\s?m\.?"""), "$1m")
        .replace(Regex("""\b(\d{1,2})\.(\d{2})\b"""), "$1:$2")
        .replace(Regex("""\b(\d{1,2}) ?o'? ?clock\b"""), "$1")

    private fun time(s: String, now: ZonedDateTime): ZonedDateTime? {
        relative.find(s)?.let { m ->
            val n = words[m.groupValues[1]] ?: m.groupValues[1].toDoubleOrNull() ?: return@let
            val unit = m.groupValues[2]
            val minutes = when {
                unit.startsWith("min") -> n
                unit.startsWith("h") -> n * 60
                unit.startsWith("d") -> n * 1440
                else -> n * 10080
            }
            return now.plusMinutes(minutes.toLong()).withSecond(0).withNano(0)
        }
        val zone: ZoneId = now.zone
        val today = now.toLocalDate()
        var day: LocalDate? = null
        var defaultTime = LocalTime.of(10, 0)
        when {
            Regex("""\bday after tomorrow\b""").containsMatchIn(s) -> day = today.plusDays(2)
            Regex("""\b(tomorrow|tmrw|tmr)\b""").containsMatchIn(s) -> day = today.plusDays(1)
            Regex("""\b(tonight|this evening|later tonight)\b""").containsMatchIn(s) -> { day = today; defaultTime = LocalTime.of(if (s.contains("evening")) 18 else 20, 0) }
            Regex("""\bthis afternoon\b""").containsMatchIn(s) -> { day = today; defaultTime = LocalTime.of(15, 0) }
            Regex("""\b(end of (the )?day|eod)\b""").containsMatchIn(s) -> { day = today; defaultTime = LocalTime.of(17, 0) }
            Regex("""\bnext week\b""").containsMatchIn(s) -> day = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
            Regex("""\b(this )?weekend\b""").containsMatchIn(s) -> day = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)).let { if (it == today && now.hour >= 18) it.plusWeeks(1) else it }
            Regex("""\bnext month\b""").containsMatchIn(s) -> day = today.plusMonths(1).withDayOfMonth(1)
        }
        weekday.find(s)?.let { m -> if (day == null) day = today.with(TemporalAdjusters.next(DayOfWeek.valueOf(m.groupValues[1].uppercase()))) }
        if (day != null) {
            when {
                Regex("""\bmorning\b""").containsMatchIn(s) -> defaultTime = LocalTime.of(9, 0)
                Regex("""\bafternoon\b""").containsMatchIn(s) -> defaultTime = LocalTime.of(15, 0)
                Regex("""\bevening\b""").containsMatchIn(s) -> defaultTime = LocalTime.of(18, 0)
                Regex("""\bnight\b""").containsMatchIn(s) -> defaultTime = LocalTime.of(20, 0)
            }
        }
        val clockTime: LocalTime? = noon.find(s)?.let { if (it.groupValues[2] == "midnight") LocalTime.MIDNIGHT else LocalTime.NOON }
            ?: (clock.find(s) ?: bareClock.find(s))?.let { m ->
                var h = m.groupValues[1].toInt()
                val min = m.groupValues[2].toIntOrNull() ?: 0
                val ap = m.groupValues[3]
                if (h > 23 || min > 59) return@let null
                when {
                    ap.startsWith("p") && h < 12 -> h += 12
                    ap.startsWith("a") && h == 12 -> h = 0
                    ap.isEmpty() && h in 1..7 -> h += 12 // "at 5" in a call note means the afternoon
                    ap.isEmpty() && day != null && defaultTime.hour >= 15 && h < 12 -> h += 12 // "tomorrow evening at 7"
                }
                LocalTime.of(h, min)
            }
        if (day == null && clockTime == null) {
            return if (Regex("""\b(later|in a bit|in a while|after some time)\b""").containsMatchIn(s)) now.plusHours(2).withSecond(0).withNano(0) else null
        }
        var result = ZonedDateTime.of(day ?: today, clockTime ?: defaultTime, zone)
        if (!result.isAfter(now)) result = if (day == null) result.plusDays(1) else now.plusHours(1).withSecond(0).withNano(0)
        return result
    }
}
