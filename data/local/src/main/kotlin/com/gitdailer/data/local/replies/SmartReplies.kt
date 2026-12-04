package com.gitdailer.data.local.replies

import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** A calendar event overlapping now or starting soon (title is never put in a message). */
data class BusyEvent(val startsAt: ZonedDateTime, val endsAt: ZonedDateTime, val allDay: Boolean = false)

data class ReplyContext(
    val now: ZonedDateTime,
    val events: List<BusyEvent> = emptyList(),
    /** Calls from this number in the last 15 minutes that were not answered (including this one). */
    val recentAttempts: Int = 1,
    val isContact: Boolean = false,
    val locale: Locale = Locale.getDefault(),
)

/** A reply suggestion; [remindAt] is set when the text promises a call-back time, so a reminder can keep the promise. */
data class SmartReply(val text: String, val remindAt: Long? = null, val kind: Kind) {
    enum class Kind { MEETING, SOON_MEETING, LATE, URGENT, LATER_TIME, AI }
}

/**
 * Context-aware decline messages built from the calendar, the clock and the caller's recent
 * attempts. Fully offline and deterministic; an AI engine may add one more suggestion on top.
 */
object SmartReplies {
    fun suggest(ctx: ReplyContext): List<SmartReply> {
        val out = ArrayList<SmartReply>()
        val now = ctx.now
        val formatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(ctx.locale)
        // JDK/ICU put a narrow no-break space before AM/PM; plain spaces keep the SMS in the cheap GSM-7 encoding.
        val fmt = object { fun format(t: ZonedDateTime) = formatter.format(t).replace('\u202F', ' ').replace('\u00A0', ' ') }
        val current = ctx.events.filter { !it.allDay && !it.startsAt.isAfter(now) && it.endsAt.isAfter(now) }.maxByOrNull { it.endsAt }
        val upcoming = ctx.events.filter { !it.allDay && it.startsAt.isAfter(now) && Duration.between(now, it.startsAt).toMinutes() <= 10 }.minByOrNull { it.startsAt }

        if (ctx.recentAttempts >= 2) {
            out += SmartReply("Saw your calls. Is it urgent? Text me and I'll step out.", null, SmartReply.Kind.URGENT)
        }
        if (current != null) {
            // Chain back-to-back meetings so "until" is when the person is actually free.
            var free = current.endsAt
            ctx.events.sortedBy { it.startsAt }.forEach { e -> if (!e.allDay && !e.startsAt.isAfter(free.plusMinutes(5)) && e.endsAt.isAfter(free)) free = e.endsAt }
            val after = free.plusMinutes(5)
            out += SmartReply("I'm in a meeting until ${fmt.format(free)}. I'll call you back after.", after.toInstant().toEpochMilli(), SmartReply.Kind.MEETING)
        } else if (upcoming != null) {
            val after = upcoming.endsAt.plusMinutes(5)
            out += SmartReply("About to go into a meeting. I'll call you back around ${fmt.format(upcoming.endsAt)}.", after.toInstant().toEpochMilli(), SmartReply.Kind.SOON_MEETING)
        }
        val hour = now.hour
        if (hour >= 22 || hour < 6) {
            val morning = (if (hour >= 22) now.toLocalDate().plusDays(1) else now.toLocalDate()).atTime(9, 0).atZone(now.zone)
            out += SmartReply("It's late here. I'll call you tomorrow morning.", morning.toInstant().toEpochMilli(), SmartReply.Kind.LATE)
        }
        if (current == null && hour in 6..21) {
            val at = roundUp(now.plusMinutes(30))
            out += SmartReply("Can't talk right now. I'll call you back at ${fmt.format(at)}.", at.toInstant().toEpochMilli(), SmartReply.Kind.LATER_TIME)
        }
        return out.distinctBy { it.text }.take(3)
    }

    /** Next quarter hour, so promised times look natural ("4:15", not "4:07"). */
    fun roundUp(t: ZonedDateTime): ZonedDateTime {
        val base = t.withSecond(0).withNano(0)
        val extra = (15 - base.minute % 15) % 15
        return base.plusMinutes(extra.toLong())
    }

    /** Prompt for an optional extra AI suggestion. The model sees only times, never names or event titles. */
    fun aiPrompt(ctx: ReplyContext, existing: List<SmartReply>): String {
        val busy = ctx.events.joinToString { "busy ${it.startsAt.toLocalTime()}–${it.endsAt.toLocalTime()}" }.ifEmpty { "no calendar events" }
        return """
            Write one short, polite SMS (under 100 characters) declining a phone call for now.
            Context: local time ${ctx.now.toLocalTime().withSecond(0).withNano(0)}, $busy, the caller tried ${ctx.recentAttempts} time(s).
            It must differ from: ${existing.joinToString(" | ") { it.text }}.
            Reply with the message text only.
        """.trimIndent()
    }

    /** Accepts a model answer only if it looks like a plausible short SMS. */
    fun cleanAi(raw: String?): String? {
        val t = raw?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }?.removeSurrounding("\"")?.trim() ?: return null
        return t.takeIf { it.length in 8..160 && !it.contains("http", ignoreCase = true) && !it.contains('{') }
    }
}
