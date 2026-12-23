package com.gitdailer.feature.assistant

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.MonthDay
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Where a scheduled assistant call is. SCHEDULED → PLACED → DONE / NO_ANSWER; or FAILED / CANCELLED. */
enum class ScheduledCallStatus {
    SCHEDULED, CALLING, PLACED, DONE, NO_ANSWER, FAILED, CANCELLED;

    val upcoming get() = this == SCHEDULED || this == CALLING
    val finished get() = this == DONE || this == NO_ANSWER || this == FAILED || this == CANCELLED

    companion object { fun of(s: String) = entries.firstOrNull { it.name == s } ?: FAILED }
}

/** Why a call was scheduled. */
enum class ScheduledCallOrigin { MANUAL, BIRTHDAY, ANNIVERSARY;
    companion object { fun of(s: String) = entries.firstOrNull { it.name == s } ?: MANUAL }
}

/** 1.4 scheduled calls and wishes: the pure rules, so they are tested. */
object ScheduleLogic {
    /** People saved together are called one after another, this far apart (the assistant makes one call at a time). */
    const val GAP_MS = 3 * 60_000L
    /** No internet / server busy: tried again this much later, up to [MAX_ATTEMPTS] times in all. */
    const val RETRY_MS = 5 * 60_000L
    const val MAX_ATTEMPTS = 3
    /** A note belongs to a placed call if it started from 2 minutes before to 6 hours after the call was placed. */
    private const val NOTE_BEFORE_MS = 2 * 60_000L
    private const val NOTE_AFTER_MS = 6 * 3_600_000L
    /** Days before a birthday / anniversary the "Schedule a wish?" suggestion comes. */
    const val SUGGEST_DAYS = 3

    fun stagger(start: Long, count: Int): List<Long> = List(count) { start + it * GAP_MS }

    /** The service's 9 am to 9 pm window is India time, wherever the phone is. */
    val ZONE: ZoneId = ZoneId.of("Asia/Kolkata")
    /** A call left "calling" this long (the app was killed mid-request) is tried again. */
    const val STALE_CALLING_MS = 5 * 60_000L

    fun inHours(at: Long, zone: ZoneId = ZONE): Boolean = CallHours.allowed(Instant.ofEpochMilli(at).atZone(zone).hour)

    /** The next 9:00 (India time) after [now]: today's if it is still to come, else tomorrow's. */
    fun nextOpening(now: Long, zone: ZoneId = ZONE): Long {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        val open = t.toLocalDate().atTime(CallHours.START, 0).atZone(zone)
        return (if (open.toInstant().toEpochMilli() > now) open else open.plusDays(1)).toInstant().toEpochMilli()
    }

    /**
     * When the app must wake next: the earliest scheduled call (not before [minAt]), or the moment a call stuck on
     * "calling" turns stale so the next run can try it again. Null when there is nothing to wait for.
     */
    fun nextWake(nextDue: Long?, callingUpdatedAt: List<Long>, minAt: Long = 0): Long? =
        listOfNotNull(nextDue, callingUpdatedAt.minOrNull()?.let { it + STALE_CALLING_MS + 1_000 }).minOrNull()?.coerceAtLeast(minAt)

    sealed interface Outcome {
        data object Placed : Outcome
        data class Retry(val at: Long) : Outcome
        data class Failed(val reason: CallResult) : Outcome
    }

    /** [attempts] = tries made before this one. Outside 9 am to 9 pm the call waits for the next 9:00 (not counted as a try). */
    fun outcome(result: CallResult, attempts: Int, now: Long): Outcome = when (result) {
        CallResult.STARTED -> Outcome.Placed
        CallResult.OUTSIDE_HOURS -> Outcome.Retry(nextOpening(now))
        CallResult.NO_INTERNET, CallResult.TRY_AGAIN, CallResult.NOT_SET_UP ->
            if (attempts + 1 < MAX_ATTEMPTS) Outcome.Retry(now + RETRY_MS) else Outcome.Failed(result)
        else -> Outcome.Failed(result)
    }

    /** Same phone number, however it was written ("098765 43210" and "+919876543210"). */
    fun samePerson(a: String, b: String): Boolean {
        val x = a.filter(Char::isDigit).takeLast(10)
        val y = b.filter(Char::isDigit).takeLast(10)
        return x.length >= 7 && x == y
    }

    /** The server's note times: "2026-12-14T10:01:00+05:30"; without a zone they are India time. */
    fun parseTime(s: String?): Long? {
        val t = s?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        runCatching { return OffsetDateTime.parse(t).toInstant().toEpochMilli() }
        return runCatching { LocalDateTime.parse(t.replace(' ', 'T').take(19)).atZone(ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli() }.getOrNull()
    }

    data class PlacedCall(val id: Long, val number: String, val placedAt: Long)
    data class NoteRef(val id: String, val number: String, val startedAt: Long)

    /** Which note answers which placed call (call id → note id). Each note and each call is used once; earliest first. */
    fun match(calls: List<PlacedCall>, notes: List<NoteRef>, usedNoteIds: Set<String>): Map<Long, String> {
        val out = LinkedHashMap<Long, String>()
        notes.filter { it.id !in usedNoteIds }.sortedBy { it.startedAt }.forEach { n ->
            val call = calls.filter { it.id !in out && samePerson(it.number, n.number) &&
                n.startedAt >= it.placedAt - NOTE_BEFORE_MS && n.startedAt <= it.placedAt + NOTE_AFTER_MS }
                .minByOrNull { it.placedAt } ?: return@forEach
            out[call.id] = n.id
        }
        return out
    }

    private val DAY_FORMATS = listOf("yyyy-MM-dd", "yyyyMMdd", "dd/MM/yyyy", "d/M/yyyy", "dd.MM.yyyy").map { DateTimeFormatter.ofPattern(it) }

    /** A contact event's date ("1990-12-14", "--12-14" without a year, …) → month and day. */
    fun monthDay(startDate: String?): MonthDay? {
        val s = startDate?.trim()?.take(10)?.takeIf { it.isNotEmpty() } ?: return null
        if (s.startsWith("--")) return runCatching { MonthDay.parse(s) }.getOrNull()
        DAY_FORMATS.forEach { f -> runCatching { return MonthDay.from(LocalDate.parse(s, f)) } }
        return null
    }

    /** The next date (today included) of a yearly event; 29 Feb falls on 28 Feb in other years. */
    fun next(md: MonthDay, today: LocalDate): LocalDate {
        val thisYear = md.atYear(today.year)
        return if (!thisYear.isBefore(today)) thisYear else md.atYear(today.year + 1)
    }

    fun wishKey(lookupKey: String, origin: ScheduledCallOrigin, date: LocalDate) = "$lookupKey|${origin.name}|$date"

    /** The wish text: {name} and {owner} filled in; an empty one leaves no stray spaces. */
    fun fill(template: String, name: String, owner: String): String =
        template.replace("{name}", name.trim()).replace("{owner}", owner.trim())
            .replace(Regex("\\s+([!.,?])"), "$1").replace(Regex("\\s{2,}"), " ").trim()

    /** The name the assistant says for the person: what the user typed, else the saved name. */
    fun spokenName(typed: String?, saved: String?): String? = typed?.trim()?.takeIf { it.isNotEmpty() } ?: saved?.trim()?.takeIf { it.isNotEmpty() }
}

/** 1.4: `GET /api/assistant/scheduled` (calls scheduled on the web page). Unknown fields are ignored; bad rows skipped. */
object WebScheduledJson {
    fun parse(body: String?): List<ScheduledCall> {
        val arr = runCatching { org.json.JSONObject(body ?: return emptyList()).optJSONArray("items") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val to = o.optString("to").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            fun s(k: String) = if (o.isNull(k)) null else o.optString(k).takeIf { it.isNotEmpty() }
            val status = when (o.optString("status")) {
                "scheduled" -> ScheduledCallStatus.SCHEDULED; "placed" -> ScheduledCallStatus.PLACED; "done" -> ScheduledCallStatus.DONE
                "no_answer" -> ScheduledCallStatus.NO_ANSWER; "cancelled" -> ScheduledCallStatus.CANCELLED; else -> ScheduledCallStatus.FAILED
            }
            val failure = when (s("failure")) {
                "outside_hours" -> CallResult.OUTSIDE_HOURS; "invalid_number" -> CallResult.INVALID_NUMBER; "spam_number" -> CallResult.SPAM_NUMBER
                "not_active" -> CallResult.NOT_ACTIVE; "paused_no_minutes" -> CallResult.NO_MINUTES; "no_number" -> CallResult.NO_NUMBER
                null -> null; else -> CallResult.TRY_AGAIN
            }
            ScheduledCall(
                id = -(i + 1).toLong(), batchId = "web", number = to, name = s("contact_name"), purpose = purposeOf(o.optString("purpose")),
                message = o.optString("message"), details = emptyMap(), replyNeeded = o.optBoolean("reply_needed"), hindi = o.optString("language") != "en",
                dueAt = o.optLong("due_at"), status = status, failure = failure, attempts = o.optInt("attempts"),
                placedAt = if (o.isNull("placed_at")) null else o.optLong("placed_at"), noteId = s("note_id"), reply = s("reply"), summary = s("summary"),
                reached = if (o.has("reached") && !o.isNull("reached")) o.optBoolean("reached") else null, origin = ScheduledCallOrigin.MANUAL, webId = id,
            )
        }
    }
}
