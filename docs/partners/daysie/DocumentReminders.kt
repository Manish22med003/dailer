package com.pocketcal.app.domain

import com.pocketcal.app.data.model.BuiltInCategory
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Expiry reminders for the Documents category: a passport or licence is flagged 90, 30,
 * 7 and 1 days before its expiry date and on the day itself, early enough to renew.
 */
object DocumentReminders {
    val LEAD_DAYS = listOf(90, 30, 7, 1, 0)

    data class Due(val occurrence: Occurrence, val daysLeft: Int) {
        /** "Expires in 30 days · 20 Jan 2027", "Expires tomorrow", "Expires today. Renew now." */
        val message: String
            get() = when (daysLeft) {
                0 -> "Expires today. Renew now."
                1 -> "Expires tomorrow · ${occurrence.start.format(DATE)}"
                else -> "Expires in $daysLeft days · ${occurrence.start.format(DATE)}"
            }
    }

    /** Documents whose expiry is exactly one of [LEAD_DAYS] away from [today]. */
    fun due(items: List<CalEvent>, today: LocalDate): List<Due> {
        val documents = items.filter { it.category.builtIn == BuiltInCategory.DOCUMENT }
        return EventExpander.occurrences(documents, today, today.plusDays(LEAD_DAYS.max().toLong()))
            .map { Due(it, ChronoUnit.DAYS.between(today, it.start).toInt()) }
            .filter { it.daysLeft in LEAD_DAYS }
    }

    private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy")
}
