package com.gitdailer.feature.contacts.detail

import java.time.LocalDate
import java.time.MonthDay
import java.time.temporal.ChronoUnit

/** When the next birthday is, from contact event dates ("1990-05-14" or "--05-14"). */
object Birthdays {
    /** Days until the nearest upcoming birthday (0 = today), or null when none can be read. 29 Feb counts as 28 Feb in other years. */
    fun daysUntil(dates: List<String>, today: LocalDate = LocalDate.now()): Int? = dates.mapNotNull { raw ->
        val md = runCatching {
            val t = raw.trim()
            if (t.startsWith("--")) MonthDay.parse(t.take(7)) else MonthDay.from(LocalDate.parse(t.take(10)))
        }.getOrNull() ?: return@mapNotNull null
        var next = md.atYear(today.year)
        if (next.isBefore(today)) next = md.atYear(today.year + 1)
        ChronoUnit.DAYS.between(today, next).toInt()
    }.minOrNull()
}
