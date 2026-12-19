package com.gitdailer.data.local.replies

import com.gitdailer.core.model.ReplyGender
import com.gitdailer.core.model.ReplyLanguage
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
    /** The user's "Reply language" (never the phone's language). */
    val replyLanguage: ReplyLanguage = ReplyLanguage.ENGLISH,
    /** How the owner (the speaker) sounds in Hindi and Hinglish; English never changes. */
    val replyGender: ReplyGender = ReplyGender.NEUTRAL,
    /** What the owner is doing ("Right now I'm..."); [ReplyStatus.NONE] keeps today's replies. */
    val status: ReplyStatus = ReplyStatus.NONE,
    val moment: ReplyMoment = ReplyMoment.RINGING,
)

/** While the phone rings, or a text after a missed call. */
enum class ReplyMoment(val wire: String) { RINGING("ringing"), AFTER_MISSED("after_missed") }

/** A reply suggestion; [remindAt] is set when the text promises a call-back time, so a reminder can keep the promise. */
data class SmartReply(val text: String, val remindAt: Long? = null, val kind: Kind) {
    enum class Kind { MEETING, SOON_MEETING, LATE, URGENT, LATER_TIME, AI, DRIVING, CLASS, PRAYER, TRAVEL, GENERIC, TEXT_ME, WARM, MISSED_SORRY, MISSED_LATE }
}

/**
 * Context-aware decline messages built from the calendar, the clock, the caller's recent attempts and the
 * owner's status. Fully offline and deterministic; an AI engine may add one more suggestion on top.
 * Hindi and Hinglish texts come from the [ReplyBank]; the app only knows that a time is busy, not why,
 * so no reply claims a meeting.
 */
object SmartReplies {
    private val ORDER = listOf(
        SmartReply.Kind.URGENT, SmartReply.Kind.DRIVING, SmartReply.Kind.CLASS, SmartReply.Kind.PRAYER, SmartReply.Kind.TRAVEL,
        SmartReply.Kind.MEETING, SmartReply.Kind.SOON_MEETING, SmartReply.Kind.LATE, SmartReply.Kind.MISSED_LATE, SmartReply.Kind.MISSED_SORRY,
        SmartReply.Kind.LATER_TIME, SmartReply.Kind.GENERIC, SmartReply.Kind.TEXT_ME, SmartReply.Kind.WARM,
    )

    /** English texts: the bank's `_1` text of each kind (`_2` for TRAVEL; `_1` also claims a weak network). A test keeps them equal. */
    private val ENGLISH = mapOf(
        SmartReply.Kind.MEETING to "I'm busy until {time}. I'll call you back after.",
        SmartReply.Kind.SOON_MEETING to "I'm about to get busy. I'll call you back around {time}.",
        SmartReply.Kind.LATE to "It's late here. I'll call you tomorrow morning.",
        SmartReply.Kind.URGENT to "Saw your calls. Is it urgent? Please text me.",
        SmartReply.Kind.LATER_TIME to "Can't talk right now. I'll call you back at {time}.",
        SmartReply.Kind.DRIVING to "I'm driving right now. I'll call you when I stop.",
        SmartReply.Kind.CLASS to "I'm in class right now. I'll call you after it ends.",
        SmartReply.Kind.PRAYER to "I'm at prayer right now. I'll call you back after.",
        SmartReply.Kind.TRAVEL to "Travelling right now. Will call once I arrive.",
        SmartReply.Kind.GENERIC to "Sorry, I can't talk right now. I'll call you back soon.",
        SmartReply.Kind.TEXT_ME to "Can't take calls right now. Please send me a text.",
        SmartReply.Kind.WARM to "Hey, can't pick up now. Will call you in a bit!",
        SmartReply.Kind.MISSED_SORRY to "Sorry I missed your call. I'll call you back soon.",
        SmartReply.Kind.MISSED_LATE to "Sorry I missed your call. It's late, so I'll call you tomorrow morning.",
    )

    /** Hindi / Hinglish times: 12-hour without AM/PM ("4:30"). */
    private val HINDI_TIME = DateTimeFormatter.ofPattern("h:mm", Locale.ENGLISH)

    /** The status's own reply (boarding and overnight travel use the travel reply). */
    private fun ownKind(s: ReplyStatus): SmartReply.Kind? = when (s) {
        ReplyStatus.DRIVING -> SmartReply.Kind.DRIVING
        ReplyStatus.CLASS -> SmartReply.Kind.CLASS
        ReplyStatus.PRAYER -> SmartReply.Kind.PRAYER
        ReplyStatus.TRAVEL, ReplyStatus.BOARDING, ReplyStatus.OVERNIGHT -> SmartReply.Kind.TRAVEL
        else -> null
    }

    /** A fixed call-back time ([SmartReply.Kind.LATER_TIME]) only when nothing (or the gym) is going on. */
    private fun fixedTimeOk(s: ReplyStatus) = s == ReplyStatus.NONE || s == ReplyStatus.GYM

    /** "I'll call you back soon" ([SmartReply.Kind.GENERIC], [SmartReply.Kind.MISSED_SORRY]). */
    private fun soonOk(s: ReplyStatus) = s !in setOf(ReplyStatus.ASLEEP, ReplyStatus.BOARDING, ReplyStatus.OVERNIGHT, ReplyStatus.UNKNOWN)

    private fun warmOk(s: ReplyStatus) = soonOk(s) && s != ReplyStatus.HOSPITAL && s != ReplyStatus.FUNERAL

    private fun textMeOk(s: ReplyStatus) = s != ReplyStatus.DRIVING

    fun suggest(ctx: ReplyContext, bank: ReplyBank = ReplyBank.EMPTY): List<SmartReply> {
        val now = ctx.now
        val formatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(ctx.locale)
        val current = ctx.events.filter { !it.allDay && !it.startsAt.isAfter(now) && it.endsAt.isAfter(now) }.maxByOrNull { it.endsAt }
        val upcoming = ctx.events.filter { !it.allDay && it.startsAt.isAfter(now) && Duration.between(now, it.startsAt).toMinutes() <= 10 }.minByOrNull { it.startsAt }
        val s = ctx.status
        val empty = s == ReplyStatus.NONE
        val driving = s == ReplyStatus.DRIVING
        val hour = now.hour
        val night = hour >= 22 || hour < 4
        val early = hour in 4..5
        val day = hour in 6..21

        // Kind -> (time put in the text, reminder).
        val picked = LinkedHashMap<SmartReply.Kind, Pair<ZonedDateTime?, Long?>>()
        fun add(kind: SmartReply.Kind, time: ZonedDateTime? = null, remindAt: Long? = null) { picked.putIfAbsent(kind, time to remindAt) }

        if (ctx.recentAttempts >= 2 && !driving) add(SmartReply.Kind.URGENT)
        if (ctx.moment == ReplyMoment.AFTER_MISSED) {
            if (s == ReplyStatus.DRIVING || s == ReplyStatus.CLASS) ownKind(s)?.let { add(it) }
            var missed = false
            if (day && soonOk(s)) { add(SmartReply.Kind.MISSED_SORRY); missed = true }
            if (night && !driving) { add(SmartReply.Kind.MISSED_LATE); missed = true }
            if (!missed && textMeOk(s)) add(SmartReply.Kind.TEXT_ME)
        } else {
            ownKind(s)?.let { add(it) }
            if (current != null) {
                // Chain back-to-back events so "until" is when the person is actually free.
                var free = current.endsAt
                ctx.events.sortedBy { it.startsAt }.forEach { e -> if (!e.allDay && !e.startsAt.isAfter(free.plusMinutes(5)) && e.endsAt.isAfter(free)) free = e.endsAt }
                add(SmartReply.Kind.MEETING, free, free.plusMinutes(5).toInstant().toEpochMilli())
            } else if (upcoming != null) {
                add(SmartReply.Kind.SOON_MEETING, upcoming.endsAt, upcoming.endsAt.plusMinutes(5).toInstant().toEpochMilli())
            }
            if (night && !driving) {
                val morning = (if (hour >= 22) now.toLocalDate().plusDays(1) else now.toLocalDate()).atTime(9, 0).atZone(now.zone)
                add(SmartReply.Kind.LATE, null, morning.toInstant().toEpochMilli())
            }
            // No fixed time when an event starts within 10 minutes: it could fall inside the event.
            if (day && current == null && upcoming == null && fixedTimeOk(s)) {
                val at = roundUp(now.plusMinutes(30))
                add(SmartReply.Kind.LATER_TIME, at, at.toInstant().toEpochMilli())
            }
            // With no status, today's list stays: no "soon", "text me" or cheerful reply (except "text me" at 4-5:59 am).
            if (!empty && day && soonOk(s)) add(SmartReply.Kind.GENERIC)
            if (textMeOk(s) && (!empty || early)) add(SmartReply.Kind.TEXT_ME)
            if (!empty && day && warmOk(s) && ctx.isContact && current == null) add(SmartReply.Kind.WARM)
        }

        return picked.entries.sortedBy { ORDER.indexOf(it.key) }.map { (kind, v) ->
            val (time, remindAt) = v
            val fromBank = if (ctx.replyLanguage == ReplyLanguage.ENGLISH) null
                else bank.text(kind, if (kind == SmartReply.Kind.TRAVEL) 2 else 1, ctx.replyLanguage, ctx.replyGender)
            val template = fromBank ?: ENGLISH.getValue(kind)
            // JDK/ICU put a narrow no-break space before AM/PM; plain spaces keep the SMS in the cheap GSM-7 encoding.
            val timeText = time?.let { if (fromBank != null) HINDI_TIME.format(it) else formatter.format(it).replace('\u202F', ' ').replace('\u00A0', ' ') }
            SmartReply(if (timeText != null) template.replace("{time}", timeText) else template, remindAt, kind)
        }.distinctBy { it.text }.take(3)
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
        // The model is told only that a time is busy, never why (it may be a hospital visit, not a meeting).
        return listOfNotNull(
            "Write one short, polite SMS (under 100 characters) declining a phone call for now.",
            "Context: local time ${ctx.now.toLocalTime().withSecond(0).withNano(0)}, $busy, the caller tried ${ctx.recentAttempts} time(s).",
            languageHint(ctx.replyLanguage, ctx.replyGender),
            "It must differ from: ${existing.joinToString(" | ") { it.text }}.",
            "Reply with the message text only.",
        ).joinToString("\n")
    }

    /**
     * For Hindi and Hinglish: which language and which form the speaker (the phone owner) uses. Null for English,
     * so English prompts do not change.
     */
    fun languageHint(lang: ReplyLanguage, gender: ReplyGender): String? {
        val language = when (lang) {
            ReplyLanguage.ENGLISH -> return null
            ReplyLanguage.HINGLISH -> "Write it in Hinglish (Hindi in Latin letters)."
            ReplyLanguage.HINDI -> "Write it in Hindi (Devanagari script)."
        }
        val form = when (gender) {
            ReplyGender.NEUTRAL -> "The sender's gender is not known: use the polite plural form that does not show it (\"baat karte hain\")."
            ReplyGender.MALE -> "The sender is male: use male verb forms (\"baat karta hoon\")."
            ReplyGender.FEMALE -> "The sender is female: use female verb forms (\"baat karti hoon\")."
        }
        return "$language $form"
    }

    /** Accepts a model answer only if it looks like a plausible short SMS. */
    fun cleanAi(raw: String?): String? {
        val t = raw?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }?.removeSurrounding("\"")?.trim() ?: return null
        return t.takeIf { it.length in 8..160 && !it.contains("http", ignoreCase = true) && !it.contains('{') }
    }
}
