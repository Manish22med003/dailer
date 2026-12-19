package com.gitdailer.feature.assistant

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * "Follow my calendar": while a busy (not all-day) calendar event is on, the assistant tells callers
 * you're busy and when you're free ("Busy right now, back after 3:30 PM"). Only event times are read, never titles. Pure, so it is tested.
 */
object CalendarStatus {
    /** One busy calendar block. */
    data class Block(val start: Long, val end: Long, val allDay: Boolean = false)

    /**
     * When the meeting you're in now ends, chaining back-to-back meetings (gaps up to 5 minutes);
     * null when you're free. All-day events (holidays, birthdays) don't count.
     */
    fun busyUntil(blocks: List<Block>, now: Long): Long? {
        val timed = blocks.filter { !it.allDay && it.end > it.start }.sortedBy { it.start }
        var end = timed.filter { now in it.start until it.end }.maxOfOrNull { it.end } ?: return null
        var grew = true
        while (grew) {
            grew = false
            timed.filter { it.start in (end - 1)..(end + GAP) && it.end > end }.maxOfOrNull { it.end }?.let { end = it; grew = true }
        }
        return end
    }

    /** "after 3:30 PM" (or "after 3:30 PM tomorrow"), within the 40-letter limit of the back-on field. */
    fun backOnText(end: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val e = Instant.ofEpochMilli(end).atZone(zone)
        val n = Instant.ofEpochMilli(now).atZone(zone)
        val time = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).format(e)
        return if (e.toLocalDate() == n.toLocalDate()) "after $time" else "after $time tomorrow"
    }

    private const val GAP = 5 * 60_000L
}
