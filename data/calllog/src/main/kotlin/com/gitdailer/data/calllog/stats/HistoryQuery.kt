package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallType
import java.time.ZoneId

enum class QueryIntent { TOP_BY_CALLS, TOP_BY_TIME, COUNT, TALK_TIME, LONGEST, LAST_CALL, LIST }

/** A structured question about call history. Null fields mean "no filter". */
data class HistoryQuery(
    val intent: QueryIntent,
    val period: StatsPeriod? = null,
    val offset: Int = 0,
    val person: String? = null,
    val type: CallType? = null,
    val minSeconds: Long? = null,
    val maxSeconds: Long? = null,
    /** False when the parser found no intent keyword and only guessed; an AI engine may refine it. */
    val confident: Boolean = true,
)

data class HistoryAnswer(
    val query: HistoryQuery,
    val calls: List<StatCall>,
    val count: Int,
    val talkSeconds: Long,
    val people: List<TopCaller>,
    val longest: StatCall?,
    val last: StatCall?,
    /** Calls with talk time, counted over every matching call (not just the [calls] page). */
    val talkCalls: Int = 0,
)

/**
 * Understands everyday English questions about calls without any model, e.g.
 * "who did I talk to most last month", "missed calls yesterday", "how long did I talk to Mom this year",
 * "Rahul calls longer than 10 minutes". Person names are matched against the caller labels in the data.
 */
object HistoryQueryParser {
    private val number = Regex("""(\d+(?:\.\d+)?)\s*(h|hr|hrs|hour|hours|m|min|mins|minute|minutes|s|sec|secs|second|seconds)\b""")

    /** Question words that must not pick a contact by first name alone ("The Plumber" for "the most"). */
    private val stopWords = setOf(
        "the", "my", "call", "calls", "who", "did", "most", "last", "this", "week", "month", "year", "today",
        "missed", "incoming", "outgoing",
    )

    fun parse(question: String, knownNames: Collection<String> = emptyList()): HistoryQuery {
        val q = " " + question.lowercase().replace(Regex("[?!,]|\\.(?!\\d)"), " ").replace(Regex("\\s+"), " ").trim() + " "
        val (period, offset) = period(q)
        val type = when {
            has(q, "missed", "didn't answer", "did not answer", "unanswered") -> CallType.MISSED
            has(q, "rejected", "declined") -> CallType.REJECTED
            has(q, "incoming", "received", "called me", "who called") -> CallType.INCOMING
            has(q, "outgoing", "dialed", "dialled", "i called", "i made", "made") -> CallType.OUTGOING
            else -> null
        }
        var min: Long? = null; var max: Long? = null
        number.find(q)?.let { m ->
            val secs = seconds(m.groupValues[1].toDouble(), m.groupValues[2])
            val before = q.substring(0, m.range.first)
            when {
                Regex("""(longer than|more than|over|above|at least|>)\s*$""").containsMatchIn(before) -> min = secs
                Regex("""(shorter than|less than|under|below|at most|<)\s*$""").containsMatchIn(before) -> max = secs
            }
        }
        val talkWords = has(q, "talk", "talked", "spoke", "speak", "minutes", "time", "duration", "how long")
        val intent: QueryIntent? = when {
            has(q, "longest") -> QueryIntent.LONGEST
            has(q, "last call", "last time", "when did i last", "last spoke", "last talked") -> QueryIntent.LAST_CALL
            has(q, "most", "top", "frequent", "favourite", "favorite") && talkWords && !has(q, "most calls") -> QueryIntent.TOP_BY_TIME
            has(q, "most", "top", "frequent", "who called", "who did i call") -> QueryIntent.TOP_BY_CALLS
            // "minutes" in "longer than 30 minutes" is a filter, not a question about talk time.
            has(q, "how long", "how much time", "how many minutes", "how many hours", "talk time", "total time") || (min == null && max == null && has(q, "minutes")) -> QueryIntent.TALK_TIME
            has(q, "how many", "count", "number of", "how often") -> QueryIntent.COUNT
            has(q, "show", "list", "calls", "call") -> QueryIntent.LIST
            else -> null
        }
        val person = knownNames.filter { it.isNotBlank() }.sortedByDescending { it.length }.firstOrNull { name ->
            val n = name.lowercase()
            q.contains(" $n ") || n.split(' ').firstOrNull()?.takeIf { it.length >= 3 && it !in stopWords }?.let { q.contains(" $it ") } == true
        }
        return HistoryQuery(intent ?: QueryIntent.LIST, period, offset, person, type, min, max, confident = intent != null || person != null)
    }

    private fun has(q: String, vararg words: String) = words.any { q.contains(" $it ") || q.contains(" $it") && it.contains(' ') }

    private fun period(q: String): Pair<StatsPeriod?, Int> = when {
        has(q, "today") -> StatsPeriod.DAY to 0
        has(q, "yesterday") -> StatsPeriod.DAY to -1
        has(q, "last week", "previous week") -> StatsPeriod.WEEK to -1
        has(q, "this week", "week") -> StatsPeriod.WEEK to 0
        has(q, "last month", "previous month") -> StatsPeriod.MONTH to -1
        has(q, "this month", "month") -> StatsPeriod.MONTH to 0
        has(q, "last year", "previous year") -> StatsPeriod.YEAR to -1
        has(q, "this year", "year") -> StatsPeriod.YEAR to 0
        else -> null to 0
    }

    private fun seconds(v: Double, unit: String): Long = when {
        unit.startsWith("h") -> (v * 3600).toLong()
        unit.startsWith("s") -> v.toLong()
        else -> (v * 60).toLong()
    }

    /** Parses the JSON an AI engine is asked to emit (see [aiPrompt]); returns null if malformed. */
    fun fromAiJson(json: String, knownNames: Collection<String>): HistoryQuery? = runCatching {
        fun field(name: String): String? = Regex(""""$name"\s*:\s*"?([^",}]*)"?""").find(json)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
        val intent = field("intent")?.uppercase()?.let { runCatching { QueryIntent.valueOf(it) }.getOrNull() } ?: return null
        val period = field("period")?.uppercase()?.let { runCatching { StatsPeriod.valueOf(it) }.getOrNull() }
        val person = field("person")?.let { p -> knownNames.firstOrNull { it.equals(p, true) } ?: knownNames.firstOrNull { it.contains(p, true) } }
        HistoryQuery(
            intent = intent, period = period, offset = field("offset")?.toIntOrNull()?.coerceAtMost(0) ?: 0, person = person,
            type = field("type")?.uppercase()?.let { runCatching { CallType.valueOf(it) }.getOrNull() },
            minSeconds = field("min_minutes")?.toDoubleOrNull()?.let { (it * 60).toLong() },
            maxSeconds = field("max_minutes")?.toDoubleOrNull()?.let { (it * 60).toLong() },
        )
    }.getOrNull()

    fun aiPrompt(question: String): String = """
        Convert the user's question about their phone call history into JSON with keys:
        intent (one of TOP_BY_CALLS, TOP_BY_TIME, COUNT, TALK_TIME, LONGEST, LAST_CALL, LIST),
        period (DAY, WEEK, MONTH, YEAR or null), offset (0 = current period, -1 = previous),
        person (name or null), type (INCOMING, OUTGOING, MISSED, REJECTED or null),
        min_minutes (number or null), max_minutes (number or null).
        Reply with the JSON object only.
        Question: $question
    """.trimIndent()
}

object HistoryQueryRunner {
    fun run(q: HistoryQuery, calls: List<StatCall>, now: Long, zone: ZoneId, topCount: Int = 5): HistoryAnswer {
        var list = calls
        if (q.period != null) {
            val (start, end) = CallStatsCalculator.range(q.period, q.offset, now, zone)
            val from = start.toInstant().toEpochMilli(); val to = end.toInstant().toEpochMilli()
            list = list.filter { it.date in from until to }
        }
        q.person?.let { p -> list = list.filter { it.label.equals(p, true) || it.label.contains(p, true) } }
        q.type?.let { t -> list = list.filter { it.type == t || (t == CallType.INCOMING && it.type == CallType.ANSWERED_EXTERNALLY) } }
        q.minSeconds?.let { m -> list = list.filter { it.durationSeconds >= m } }
        q.maxSeconds?.let { m -> list = list.filter { it.durationSeconds <= m } }
        list = list.sortedByDescending { it.date }
        val stats = list.filter { it.key.isNotEmpty() }.groupBy { it.key }.map { (key, l) ->
            TopCaller(key, l.first().label, l.first().number, l.size, l.sumOf { c -> talk(c) })
        }
        val people = when (q.intent) {
            QueryIntent.TOP_BY_TIME -> stats.filter { it.seconds > 0 }.sortedByDescending { it.seconds }
            else -> stats.sortedWith(compareByDescending<TopCaller> { it.calls }.thenByDescending { it.seconds })
        }.take(topCount)
        return HistoryAnswer(
            query = q, calls = list.take(50), count = list.size, talkSeconds = list.sumOf { talk(it) }, people = people,
            longest = list.maxByOrNull { talk(it) }?.takeIf { talk(it) > 0 }, last = list.firstOrNull(),
            talkCalls = list.count { talk(it) > 0 },
        )
    }

    private fun talk(c: StatCall) = if (c.type == CallType.INCOMING || c.type == CallType.OUTGOING || c.type == CallType.ANSWERED_EXTERNALLY) c.durationSeconds else 0
}
