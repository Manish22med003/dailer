package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/**
 * On-device insights from the call log, written as plain code so they always work. The optional AI only
 * rewords them (see [SmartInsights.headlinePrompt]); nothing here leaves the phone. Pure, so it is tested.
 */
object SmartInsights {
    private const val DAY = 86_400_000L
    private const val WEEK = 7 * DAY

    // ---- Missed-call digest ------------------------------------------------------------------

    /** A missed caller you haven't called back or talked to since. */
    data class Missed(val key: String, val number: String, val name: String?, val times: Int, val lastAt: Long, val priority: Int)

    /**
     * Missed calls in the last [hours] not followed by any conversation with that number, one row per
     * caller, in the order to call back: saved contacts first, then repeat callers, then the most recent.
     */
    fun missedDigest(calls: List<CallLogEntry>, now: Long, hours: Int = 24, isContact: (String) -> Boolean = { false }): List<Missed> {
        val since = now - hours * 3_600_000L
        return calls.filter { it.date in since..now && it.type == CallType.MISSED && !it.isPrivate }
            .groupBy { Relationships.key(it.number) ?: it.number }
            .mapNotNull { (k, missed) ->
                val last = missed.maxBy { it.date }
                val answeredSince = calls.any { (Relationships.key(it.number) ?: it.number) == k && it.date > last.date && it.isTalk() }
                if (answeredSince) return@mapNotNull null
                val contact = isContact(last.number) || missed.any { it.cachedName != null }
                val priority = (if (contact) 100 else 0) + (missed.size - 1) * 20 + if (now - last.date < 3 * 3_600_000L) 10 else 0
                Missed(k, last.number, missed.firstNotNullOfOrNull { it.cachedName }, missed.size, last.date, priority)
            }
            .sortedWith(compareByDescending<Missed> { it.priority }.thenByDescending { it.lastAt })
    }

    // ---- Weekly ------------------------------------------------------------------------------

    data class Weekly(
        val calls: Int, val previousCalls: Int,
        val talkSeconds: Long, val previousTalkSeconds: Long,
        val people: Int, val newPeople: Int,
        val busiestDay: DayOfWeek?, val longest: CallLogEntry?, val missed: Int,
    )

    /** The last 7 days against the 7 before. */
    fun weekly(calls: List<CallLogEntry>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Weekly {
        val week = calls.filter { now - it.date in 0 until WEEK }
        val prev = calls.filter { now - it.date in WEEK until 2 * WEEK }
        val talks = week.filter { it.isTalk() }
        val earlier = calls.filter { it.date < now - WEEK }.mapNotNull { Relationships.key(it.number) }.toSet()
        val people = talks.mapNotNull { Relationships.key(it.number) }.toSet()
        return Weekly(
            calls = week.size, previousCalls = prev.size,
            talkSeconds = talks.sumOf { it.durationSeconds }, previousTalkSeconds = prev.filter { it.isTalk() }.sumOf { it.durationSeconds },
            people = people.size, newPeople = (people - earlier).size,
            busiestDay = week.groupingBy { Instant.ofEpochMilli(it.date).atZone(zone).dayOfWeek }.eachCount().maxByOrNull { it.value }?.key,
            longest = talks.maxByOrNull { it.durationSeconds },
            missed = week.count { it.type == CallType.MISSED },
        )
    }

    // ---- Relationship health -----------------------------------------------------------------

    enum class Health { CLOSE, STEADY, DRIFTING }

    data class Person(val key: String, val number: String, val name: String?, val health: Health, val conversations: Int, val daysSince: Int)

    /**
     * Your most-talked-to people (last 6 months) and how each relationship is going: close when you
     * talk often and recently, drifting when the silence is far longer than your usual gap.
     */
    fun health(calls: List<CallLogEntry>, now: Long, limit: Int = 8): List<Person> {
        val since = now - 182 * DAY
        return calls.filter { it.date in since..now && it.isTalk() && it.durationSeconds >= 20 }
            .groupBy { Relationships.key(it.number) }
            .mapNotNull { (k, talks) ->
                if (k == null || talks.size < 3) return@mapNotNull null
                val days = talks.map { it.date / DAY }.distinct().sorted()
                val gap = if (days.size > 1) days.zipWithNext { a, b -> b - a }.sorted()[(days.size - 1) / 2].coerceAtLeast(1) else 30
                val last = talks.maxBy { it.date }
                val since2 = ((now - last.date) / DAY).toInt()
                val h = when {
                    since2 > 2 * gap && since2 >= 14 -> Health.DRIFTING
                    talks.size >= 8 && since2 <= gap + 2 -> Health.CLOSE
                    else -> Health.STEADY
                }
                Person(k, last.number, talks.firstNotNullOfOrNull { it.cachedName }, h, talks.size, since2)
            }
            .sortedByDescending { it.conversations }
            .take(limit)
    }

    // ---- Smart tags --------------------------------------------------------------------------

    enum class Tag { FAMILY, WORK, SERVICE, BUSINESS }

    /**
     * A best-guess label for a number from how you talk: long evening/weekend talks look like family,
     * weekday office-hour calls like work, short daytime calls from strangers like a delivery or service,
     * and Indian service series (140, 1600, 1800) like a business. Null when there isn't enough to say.
     */
    fun tag(history: List<CallLogEntry>, zone: ZoneId = ZoneId.systemDefault()): Tag? {
        val number = history.firstOrNull()?.number ?: return null
        if (purposeOf(number) != null) return Tag.BUSINESS
        val talks = history.filter { it.isTalk() }
        if (talks.size < 3) {
            val short = history.count { it.durationSeconds in 1..90 && it.type == CallType.INCOMING }
            return if (history.all { it.cachedName == null } && short >= 2) Tag.SERVICE else null
        }
        val times = talks.map { Instant.ofEpochMilli(it.date).atZone(zone) }
        val office = times.count { it.dayOfWeek.value <= 5 && it.hour in 9..18 }
        val personal = times.count { it.dayOfWeek.value >= 6 || it.hour !in 9..18 }
        val avg = talks.sumOf { it.durationSeconds } / talks.size
        return when {
            personal * 3 >= talks.size * 2 && avg >= 120 -> Tag.FAMILY
            office * 4 >= talks.size * 3 -> Tag.WORK
            else -> null
        }
    }

    // ---- Purpose of an unknown number ---------------------------------------------------------

    enum class Purpose { TELEMARKETING, BANK_OR_SERVICE, TOLL_FREE_BUSINESS, PREMIUM }

    /** What an unknown Indian number is likely for, from its series alone (TRAI rules). Null when it says nothing. */
    fun purposeOf(number: String): Purpose? {
        val d = number.filter(Char::isDigit).let { if (it.startsWith("91") && it.length > 10) it.drop(2) else it }.trimStart('0')
        return when {
            d.startsWith("140") -> Purpose.TELEMARKETING
            d.startsWith("1600") -> Purpose.BANK_OR_SERVICE
            d.startsWith("1800") || d.startsWith("1860") -> Purpose.TOLL_FREE_BUSINESS
            d.startsWith("1900") -> Purpose.PREMIUM
            else -> null
        }
    }

    // ---- Quiet hours suggestion --------------------------------------------------------------

    data class QuietSuggestion(val startHour: Int, val endHour: Int, val declined: Int)

    /**
     * Learns quiet hours from the calls you decline or miss at night: when at least [min] of the last
     * 60 days' unanswered calls fall between 21:00 and 08:00, suggests the tightest window holding them.
     */
    fun quietHours(calls: List<CallLogEntry>, now: Long, zone: ZoneId = ZoneId.systemDefault(), min: Int = 5): QuietSuggestion? {
        val night = calls.filter { now - it.date in 0 until 60 * DAY && (it.type == CallType.REJECTED || it.type == CallType.MISSED) }
            .map { Instant.ofEpochMilli(it.date).atZone(zone).hour }
            .filter { it >= 21 || it < 8 }
        if (night.size < min) return null
        // Hours as offsets from 21:00 (21 → 0 … 7 → 10) so the window never wraps.
        val offsets = night.map { (it - 21 + 24) % 24 }
        val start = (offsets.min() + 21) % 24
        val end = (offsets.max() + 1 + 21) % 24
        return QuietSuggestion(start, end, night.size)
    }

    // ---- Who to call today -------------------------------------------------------------------

    enum class Reason { MISSED, OVERDUE, BEST_TIME_NOW }

    data class Suggestion(val key: String, val number: String, val name: String?, val reason: Reason, val detail: Int)

    /**
     * A short list for today: unreturned missed calls from people you know, then people you're overdue
     * to talk to, then anyone whose usual time to talk is this hour.
     */
    fun callToday(calls: List<CallLogEntry>, now: Long, zone: ZoneId = ZoneId.systemDefault(), limit: Int = 5, isContact: (String) -> Boolean = { false }): List<Suggestion> {
        val out = LinkedHashMap<String, Suggestion>()
        missedDigest(calls, now, 48, isContact).filter { it.priority >= 100 || it.name != null }
            .forEach { out.putIfAbsent(it.key, Suggestion(it.key, it.number, it.name, Reason.MISSED, it.times)) }
        Relationships.keepInTouch(calls, now, limit = 5).forEach { k ->
            out.putIfAbsent(k.key, Suggestion(k.key, k.number, k.name, Reason.OVERDUE, k.daysSince))
        }
        val hour = Instant.ofEpochMilli(now).atZone(zone).hour
        health(calls, now, 12).forEach { p ->
            val best = Relationships.bestTime(calls.filter { Relationships.key(it.number) == p.key }, zone) ?: return@forEach
            if (hour == best.startHour || hour == (best.startHour + 1) % 24) out.putIfAbsent(p.key, Suggestion(p.key, p.number, p.name, Reason.BEST_TIME_NOW, best.startHour))
        }
        return out.values.take(limit)
    }

    // ---- AI headline -------------------------------------------------------------------------

    /** Plain-code headline for the insights page; the AI may reword it. */
    fun headline(w: Weekly, missed: Int, drifting: Int): String = buildList {
        add(when {
            w.calls == 0 -> "A quiet week: no calls in the last 7 days."
            w.calls > w.previousCalls -> "A busier week: ${w.calls} calls, up from ${w.previousCalls}."
            w.calls < w.previousCalls -> "A calmer week: ${w.calls} calls, down from ${w.previousCalls}."
            else -> "A steady week: ${w.calls} calls, same as before."
        })
        if (missed > 0) add(if (missed == 1) "1 person is waiting for a call back." else "$missed people are waiting for a call back.")
        if (drifting > 0) add(if (drifting == 1) "1 close contact is drifting." else "$drifting close contacts are drifting.")
    }.joinToString(" ")

    fun headlinePrompt(facts: String): String = """
        Rewrite these facts about the user's phone calls as one or two short, friendly sentences (under 40 words).
        Use only these facts; do not invent names or numbers.
        $facts
    """.trimIndent()

    private fun CallLogEntry.isTalk() =
        (type == CallType.INCOMING || type == CallType.OUTGOING || type == CallType.ANSWERED_EXTERNALLY) && durationSeconds > 0
}
