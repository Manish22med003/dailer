package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallType
import java.time.ZoneId

/**
 * Everyday-language search for the Recents list, with no model: "missed calls yesterday",
 * "calls from the bank last week", "unknown numbers today", "calls longer than 10 min".
 * Words it understands become filters; any other word must appear in the caller's name.
 * Plain names and digits keep working as before ([parse] returns null for them).
 */
object RecentsSearch {
    data class Filter(
        val from: Long? = null,
        val until: Long? = null,
        val type: CallType? = null,
        val minSeconds: Long? = null,
        val maxSeconds: Long? = null,
        val unknownOnly: Boolean = false,
        val bank: Boolean = false,
        val words: List<String> = emptyList(),
    ) {
        fun matches(title: String, number: String, type: CallType, date: Long, talkSeconds: Long, isContact: Boolean): Boolean {
            if (from != null && date < from) return false
            if (until != null && date >= until) return false
            if (this.type != null && type != this.type) return false
            if (minSeconds != null && talkSeconds < minSeconds) return false
            if (maxSeconds != null && (talkSeconds > maxSeconds || talkSeconds == 0L)) return false
            if (unknownOnly && isContact) return false
            if (bank && !title.contains("bank", true) && SmartInsights.purposeOf(number) != SmartInsights.Purpose.BANK_OR_SERVICE) return false
            return words.all { title.contains(it, ignoreCase = true) }
        }
    }

    private val filler = setOf(
        "call", "calls", "called", "calling", "from", "the", "a", "an", "to", "with", "by", "of", "on", "in", "me", "my",
        "i", "show", "all", "list", "find", "who", "that", "were", "was", "and", "any", "numbers", "number", "people",
        "than", "longer", "shorter", "more", "less", "over", "under", "above", "below", "at", "least", "most",
        "today", "yesterday", "last", "this", "previous", "week", "month", "year", "missed", "rejected", "declined",
        "incoming", "received", "outgoing", "dialed", "dialled", "made", "answer", "didn't", "did", "not", "unanswered",
        "unknown", "unsaved", "strangers", "bank", "banks", "min", "mins", "minute", "minutes", "h", "hr", "hrs",
        "hour", "hours", "s", "sec", "secs", "second", "seconds",
    )

    /** Null when [query] is a plain name or number search (no smart words found). */
    fun parse(query: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): Filter? {
        val q = query.trim()
        if (q.isEmpty() || q.none(Char::isLetter)) return null
        val parsed = HistoryQueryParser.parse(q)
        val tokens = q.lowercase().replace(Regex("[?!,.]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        val unknown = tokens.any { it in setOf("unknown", "unsaved", "strangers") }
        val bank = tokens.any { it == "bank" || it == "banks" }
        val smart = parsed.period != null || parsed.type != null || parsed.minSeconds != null || parsed.maxSeconds != null || unknown || bank
        if (!smart) return null
        val range = parsed.period?.let { CallStatsCalculator.range(it, parsed.offset, now, zone) }
        return Filter(
            from = range?.first?.toInstant()?.toEpochMilli(),
            until = range?.second?.toInstant()?.toEpochMilli(),
            type = parsed.type,
            minSeconds = parsed.minSeconds,
            maxSeconds = parsed.maxSeconds,
            unknownOnly = unknown,
            bank = bank,
            words = tokens.filter { it !in filler && it.none(Char::isDigit) },
        )
    }
}
