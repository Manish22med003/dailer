package com.gitdailer.domain.memory

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Resolves spoken due dates in English, Hindi (Devanagari) and Hinglish against the moment the
 * conversation happened, in its time zone — not against "now", so a recording imported a week later still
 * resolves "tomorrow" correctly. When a phrase has two readings ("kal" is both yesterday and tomorrow;
 * "next Friday" on a Monday) the result is flagged [ResolvedDate.ambiguous] and the app asks.
 * Past references ("yesterday", "last week") are not due dates and return null.
 */
object DateResolver {
    private val WEEKDAYS: Map<String, DayOfWeek> = buildMap {
        fun put(d: DayOfWeek, vararg names: String) = names.forEach { put(it, d) }
        put(DayOfWeek.MONDAY, "monday", "mon", "somvaar", "somvar", "somwar", "सोमवार")
        put(DayOfWeek.TUESDAY, "tuesday", "tue", "tues", "mangalvaar", "mangalvar", "mangalwar", "मंगलवार")
        put(DayOfWeek.WEDNESDAY, "wednesday", "wed", "budhvaar", "budhvar", "budhwar", "बुधवार")
        put(DayOfWeek.THURSDAY, "thursday", "thu", "thurs", "guruvaar", "guruvar", "guruwar", "veervaar", "brihaspativar", "गुरुवार")
        put(DayOfWeek.FRIDAY, "friday", "fri", "shukravaar", "shukravar", "shukrawar", "शुक्रवार")
        put(DayOfWeek.SATURDAY, "saturday", "sat", "shanivaar", "shanivar", "shaniwar", "शनिवार")
        put(DayOfWeek.SUNDAY, "sunday", "sun", "ravivaar", "ravivar", "raviwar", "itwaar", "itvaar", "रविवार")
    }
    private val MONTHS = listOf(
        listOf("january", "jan"), listOf("february", "feb"), listOf("march", "mar"), listOf("april", "apr"),
        listOf("may"), listOf("june", "jun"), listOf("july", "jul"), listOf("august", "aug"),
        listOf("september", "sept", "sep"), listOf("october", "oct"), listOf("november", "nov"), listOf("december", "dec"),
    )
    private val MONTH_RX = MONTHS.flatten().sortedByDescending { it.length }.joinToString("|")
    private val DAY_RX = WEEKDAYS.keys.sortedByDescending { it.length }.joinToString("|")
    private val NUMBER_WORDS = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "ten" to 10,
        "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "das" to 10, "a" to 1, "an" to 1,
    )
    private val FUTURE_HINT = Regex(
        """\b(will|shall|going to|i'll|we'll|you'll|he'll|she'll|they'll|gonna|by|till|until|before|dunga|dungi|denge|dena|dijiye|do|karunga|karungi|karenge|karna|karo|kardo|kar dena|bhejunga|bhejungi|bhejenge|bhejna|bhej dena|bhejo|aaunga|aaungi|aayenge|aana|milenge|milte|hoga|hogi|honge|lunga|lungi|lenge|bataunga|bataungi|batana|bata dena|call karna|phone karna|tak)\b|गा\b|गी\b|गे\b"""
    )
    private val PAST_HINT = Regex("""\b(was|were|did|had|went|sent|called|came|tha|thi|kiya|kiye|gaya|gayi|gaye|diya|diye|bheja|bheji|aaya|aayi|hua|hui|mila|mili|ago)\b|था\b|थी\b""")

    fun resolve(text: String, anchor: ZonedDateTime): ResolvedDate? {
        val s = Text.normalize(text)
        val date = findDate(s, anchor) ?: return findTimeOnly(s, anchor)
        if (date.past) return null
        val time = findTime(s)
        val at = combine(date.date, time?.time, anchor)
        return ResolvedDate(at?.toInstant()?.toEpochMilli(), (date.phrase + (time?.let { " " + it.phrase } ?: "")).trim(), date.ambiguous, time != null)
    }

    private data class DateHit(val date: LocalDate, val phrase: String, val ambiguous: Boolean = false, val past: Boolean = false)
    private data class TimeHit(val time: LocalTime, val phrase: String)

    private fun findDate(s: String, anchor: ZonedDateTime): DateHit? {
        val today = anchor.toLocalDate()
        Regex("""\bday after tomorrow\b""").find(s)?.let { return DateHit(today.plusDays(2), it.value) }
        Regex("""\b(tomorrow|tmrw|tmr)\b""").find(s)?.let { return DateHit(today.plusDays(1), it.value) }
        Regex("""\b(today|tonight|this evening|this afternoon|aaj|aj)\b|आज""").find(s)?.let { return DateHit(today, it.value) }
        Regex("""\b(yesterday|day before yesterday|last (week|month|year|$DAY_RX))\b""").find(s)?.let { return DateHit(today.minusDays(1), it.value, past = true) }
        Regex("""\b(kal|parso|parson|parsoon)\b|कल|परसों""").find(s)?.let { m ->
            val days = if (m.value.startsWith("par") || m.value == "परसों") 2L else 1L
            val future = FUTURE_HINT.containsMatchIn(s); val past = PAST_HINT.containsMatchIn(s)
            return when {
                future && !past -> DateHit(today.plusDays(days), m.value)
                past && !future -> DateHit(today.minusDays(days), m.value, past = true)
                else -> DateHit(today.plusDays(days), m.value, ambiguous = true)
            }
        }
        Regex("""\b(?:in|within|after)\s+(\d+|${NUMBER_WORDS.keys.joinToString("|")})\s+(day|days|week|weeks|month|months)\b""").find(s)?.let { m ->
            val n = m.groupValues[1].toLongOrNull() ?: NUMBER_WORDS[m.groupValues[1]]!!.toLong()
            return DateHit(plus(today, n, m.groupValues[2]), m.value)
        }
        Regex("""\b(\d+|${NUMBER_WORDS.keys.joinToString("|")})\s+(din|hafte|hafton|mahine)\s+(mein|me|baad|tak)\b""").find(s)?.let { m ->
            val n = m.groupValues[1].toLongOrNull() ?: NUMBER_WORDS[m.groupValues[1]]!!.toLong()
            val unit = when (m.groupValues[2]) { "din" -> "days"; "mahine" -> "months"; else -> "weeks" }
            return DateHit(plus(today, n, unit), m.value)
        }
        Regex("""\b(next week|agle hafte|agle week|next hafte)\b""").find(s)?.let {
            return DateHit(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)), it.value)
        }
        Regex("""\b(end of (the )?week|this weekend|weekend tak|hafte ke end)\b""").find(s)?.let {
            return DateHit(today.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)), it.value)
        }
        Regex("""\b(end of (the )?month|month end|mahine ke end|mahine ke aakhir)\b""").find(s)?.let {
            return DateHit(today.with(TemporalAdjusters.lastDayOfMonth()), it.value)
        }
        Regex("""\b(next month|agle mahine)\b""").find(s)?.let { return DateHit(today.plusMonths(1).withDayOfMonth(1), it.value) }
        Regex("""\b(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?($MONTH_RX)\b(?:\s+(\d{4}))?""").find(s)?.let { m ->
            return dayMonth(m.groupValues[1].toInt(), monthOf(m.groupValues[2]), m.groupValues[3].toIntOrNull(), today, m.value)
        }
        Regex("""\b($MONTH_RX)\s+(\d{1,2})(?:st|nd|rd|th)?\b(?:,?\s+(\d{4}))?""").find(s)?.let { m ->
            return dayMonth(m.groupValues[2].toInt(), monthOf(m.groupValues[1]), m.groupValues[3].toIntOrNull(), today, m.value)
        }
        // Indian order: 15/12 or 15-12-2026.
        Regex("""\b(\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?\b|\b(\d{1,2})-(\d{1,2})-(\d{2,4})\b""").find(s)?.let { r ->
            val g = r.groupValues
            val m = object { val groupValues = if (g[1].isNotEmpty()) listOf(g[0], g[1], g[2], g[3]) else listOf(g[0], g[4], g[5], g[6]); val value = r.value }
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it }
            if (mo in 1..12 && d in 1..31) return dayMonth(d, mo, y, today, m.value, ambiguous = d <= 12 && mo != d)
        }
        Regex("""\b(next|coming|agle|this|is)?\s*($DAY_RX)\b(\s+(?:ko|tak))?""").find(s)?.let { m ->
            val dow = WEEKDAYS[m.groupValues[2]]!!
            if (m.groupValues[2] in setOf("sun", "sat", "mar", "may", "wed") && m.groupValues[1].isEmpty() && m.groupValues[3].isEmpty()) return@let
            val nearest = today.with(TemporalAdjusters.next(dow))
            return when (m.groupValues[1]) {
                "next", "agle" -> {
                    // "next Friday" on a Monday may mean this Friday or the one after.
                    val sameWeek = nearest.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR) ==
                        today.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
                    if (sameWeek) DateHit(nearest.plusWeeks(1), m.value.trim(), ambiguous = true) else DateHit(nearest, m.value.trim())
                }
                else -> DateHit(nearest, m.value.trim())
            }
        }
        return null
    }

    private fun dayMonth(d: Int, mo: Int, y: Int?, today: LocalDate, phrase: String, ambiguous: Boolean = false): DateHit? {
        val year = y ?: today.year
        val date = runCatching { LocalDate.of(year, mo, d) }.getOrNull() ?: return null
        val adjusted = if (y == null && date.isBefore(today.minusDays(1))) date.plusYears(1) else date
        return DateHit(adjusted, phrase, ambiguous = ambiguous, past = y != null && adjusted.isBefore(today))
    }

    private fun monthOf(name: String) = MONTHS.indexOfFirst { name in it } + 1

    private fun plus(d: LocalDate, n: Long, unit: String): LocalDate = when {
        unit.startsWith("day") -> d.plusDays(n)
        unit.startsWith("week") -> d.plusWeeks(n)
        else -> d.plusMonths(n)
    }

    private fun findTime(s: String): TimeHit? {
        Regex("""\b(\d{1,2})(?::|\.)(\d{2})\s*(am|pm|a\.m\.|p\.m\.)?""").find(s)?.let { m ->
            val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toInt()
            if (h <= 23 && min <= 59) return TimeHit(LocalTime.of(meridiem(h, m.groupValues[3], s), min), m.value.trim())
        }
        Regex("""\b(\d{1,2})\s*(am|pm|a\.m\.|p\.m\.|baje|o'clock|bje)\b""").find(s)?.let { m ->
            val h = m.groupValues[1].toInt()
            if (h in 1..23) return TimeHit(LocalTime.of(meridiem(h, m.groupValues[2], s), 0), m.value.trim())
        }
        Regex("""\bat\s+(\d{1,2})\b(?!\s*(?:%|days?|weeks?|months?|rupees|rs|lakh|crore|k\b))""").find(s)?.let { m ->
            val h = m.groupValues[1].toInt()
            if (h in 1..12) return TimeHit(LocalTime.of(meridiem(h, "", s), 0), m.value.trim())
        }
        Regex("""\b(morning|subah|subha)\b""").find(s)?.let { return TimeHit(LocalTime.of(10, 0), it.value) }
        Regex("""\b(afternoon|dopahar|dopehar|lunch)\b""").find(s)?.let { return TimeHit(LocalTime.of(14, 0), it.value) }
        Regex("""\b(evening|shaam|sham)\b""").find(s)?.let { return TimeHit(LocalTime.of(18, 0), it.value) }
        Regex("""\b(tonight|night|raat)\b""").find(s)?.let { return TimeHit(LocalTime.of(20, 0), it.value) }
        Regex("""\b(eod|end of (the )?day|din khatam)\b""").find(s)?.let { return TimeHit(LocalTime.of(18, 0), it.value) }
        return null
    }

    /** Clock hours without am/pm follow working hours: 1–7 are afternoon, 8–11 morning. */
    private fun meridiem(h: Int, marker: String, s: String): Int {
        val m = marker.replace(".", "")
        return when {
            m == "pm" && h < 12 -> h + 12
            m == "am" && h == 12 -> 0
            m == "am" || m == "pm" -> h
            h > 12 -> h
            Regex("""\b(shaam|sham|evening|raat|night|dopahar|afternoon)\b""").containsMatchIn(s) && h < 12 -> h + 12
            Regex("""\b(subah|subha|morning)\b""").containsMatchIn(s) -> h
            h in 1..7 -> h + 12
            else -> h
        }
    }

    private fun findTimeOnly(s: String, anchor: ZonedDateTime): ResolvedDate? {
        Regex("""\b(?:in|within|after)\s+(\d+|${NUMBER_WORDS.keys.joinToString("|")})\s+(minutes?|mins?|hours?|hrs?)\b|\b(\d+|ek|do|teen)\s+(ghante|ghanta|minute)\s+(mein|me|baad)\b""").find(s)?.let { m ->
            val raw = m.groupValues[1].ifEmpty { m.groupValues[3] }
            val n = raw.toLongOrNull() ?: NUMBER_WORDS[raw]?.toLong() ?: return null
            val unit = m.groupValues[2].ifEmpty { m.groupValues[4] }
            val at = if (unit.startsWith("h") || unit.startsWith("ghant")) anchor.plusHours(n) else anchor.plusMinutes(n)
            return ResolvedDate(at.toInstant().toEpochMilli(), m.value, ambiguous = false, timeGiven = true)
        }
        val t = findTime(s) ?: return null
        // A bare time with a commitment ("I'll call at 5") means the next time that clock time comes round.
        if (!FUTURE_HINT.containsMatchIn(s)) return null
        var at = anchor.with(t.time).truncatedTo(ChronoUnit.MINUTES)
        if (!at.isAfter(anchor)) at = at.plusDays(1)
        return ResolvedDate(at.toInstant().toEpochMilli(), t.phrase, ambiguous = false, timeGiven = true)
    }

    private fun combine(date: LocalDate, time: LocalTime?, anchor: ZonedDateTime): ZonedDateTime? {
        val t = time ?: if (date == anchor.toLocalDate()) {
            if (anchor.hour < 17) LocalTime.of(18, 0) else anchor.toLocalTime().plusHours(1).truncatedTo(ChronoUnit.HOURS)
        } else LocalTime.of(10, 0)
        return date.atTime(t).atZone(anchor.zone)
    }
}
