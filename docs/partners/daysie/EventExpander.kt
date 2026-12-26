package com.pocketcal.app.domain

import com.pocketcal.app.data.db.CategoryEntity
import com.pocketcal.app.data.db.EventEntity
import com.pocketcal.app.data.db.isGenerated
import com.pocketcal.app.data.db.lastDate
import com.pocketcal.app.data.model.BuiltInCategory
import java.time.LocalDate
import java.time.Year
import java.time.temporal.ChronoUnit

/**
 * One appearance of an event on the calendar. A yearly birthday stored once in the
 * database produces one [Occurrence] per year.
 *
 * @property start first day of this appearance.
 * @property end last day of this appearance (same as [start] for single-day events).
 * @property yearCount age or anniversary count in this year, when a year was entered.
 */
data class Occurrence(
    val item: CalEvent,
    val start: LocalDate,
    val end: LocalDate,
    val yearCount: Int?,
) {
    val event: EventEntity get() = item.event
    val category: CategoryEntity get() = item.category
    val isMultiDay: Boolean get() = end.isAfter(start)
    val isGenerated: Boolean get() = event.isGenerated

    /** Festival emoji for India's holidays, otherwise the category's emoji. */
    val emoji: String
        get() = (if (category.builtIn == BuiltInCategory.PUBLIC_HOLIDAY) IndianHolidays.emojiFor(event.title) else null)
            ?: category.emoji

    /** "Rahul turns 30", "Mom & Dad · 25th anniversary", "Gym · 3 years", or simply the title. */
    val displayTitle: String
        get() = when {
            category.builtIn == BuiltInCategory.DOCUMENT -> "${event.title} expires"
            yearCount == null || yearCount <= 0 -> event.title
            category.builtIn == BuiltInCategory.BIRTHDAY -> "${event.title} turns $yearCount"
            category.builtIn == BuiltInCategory.ANNIVERSARY -> "${event.title} · ${ordinal(yearCount)} anniversary"
            else -> "${event.title} · $yearCount ${if (yearCount == 1) "year" else "years"}"
        }
}

/** Turns events into dated occurrences. Recurring events are expanded here, never stored twice. */
object EventExpander {

    /**
     * Moves [date] into [year]. A Feb 29 date lands on Feb 28 in non-leap years, so a
     * leap-day birthday still shows every year.
     */
    fun shiftToYear(date: LocalDate, year: Int): LocalDate =
        if (date.monthValue == 2 && date.dayOfMonth == 29 && !Year.isLeap(year.toLong())) {
            LocalDate.of(year, 2, 28)
        } else {
            date.withYear(year)
        }

    /** Every occurrence that touches the inclusive range [from]..[to], sorted by date then category. */
    fun occurrences(items: List<CalEvent>, from: LocalDate, to: LocalDate): List<Occurrence> {
        val result = ArrayList<Occurrence>()
        for (item in items) {
            val event = item.event
            val spanDays = ChronoUnit.DAYS.between(event.startDate, event.lastDate).coerceAtLeast(0)
            if (!event.repeatYearly) {
                val end = event.startDate.plusDays(spanDays)
                if (overlaps(event.startDate, end, from, to)) {
                    result += Occurrence(item, event.startDate, end, yearCount = null)
                }
                continue
            }

            // With a known start year, show from that year on; otherwise from the stored year.
            val knownYear = event.birthYear?.takeIf { item.category.countsYears }
            val firstYear = knownYear ?: event.startDate.year
            // Start one year early so a range that crosses New Year is caught.
            for (year in maxOf(firstYear, from.year - 1)..to.year) {
                val start = shiftToYear(event.startDate, year)
                val end = start.plusDays(spanDays)
                if (overlaps(start, end, from, to)) {
                    result += Occurrence(item, start, end, yearCount = knownYear?.let { year - it })
                }
            }
        }
        result.sortWith(
            compareBy<Occurrence>({ it.start }, { it.category.sortOrder }, { it.event.title.lowercase() }),
        )
        return result
    }

    /** Occurrences grouped by each day they cover, limited to [from]..[to]. */
    fun byDay(items: List<CalEvent>, from: LocalDate, to: LocalDate): Map<LocalDate, List<Occurrence>> {
        val map = HashMap<LocalDate, MutableList<Occurrence>>()
        for (occurrence in occurrences(items, from, to)) {
            var day = maxOf(occurrence.start, from)
            val last = minOf(occurrence.end, to)
            while (!day.isAfter(last)) {
                map.getOrPut(day) { ArrayList() }.add(occurrence)
                day = day.plusDays(1)
            }
        }
        return map
    }

    private fun overlaps(start: LocalDate, end: LocalDate, from: LocalDate, to: LocalDate) =
        !start.isAfter(to) && !end.isBefore(from)
}

/** 1st, 2nd, 3rd, 4th … 11th, 12th, 13th … 21st. */
fun ordinal(n: Int): String {
    val suffix = if (n % 100 in 11..13) {
        "th"
    } else {
        when (n % 10) {
            1 -> "st"
            2 -> "nd"
            3 -> "rd"
            else -> "th"
        }
    }
    return "$n$suffix"
}
