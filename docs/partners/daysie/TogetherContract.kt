package com.pocketcal.app.domain

import com.pocketcal.app.data.model.BuiltInCategory
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Daysie ⇄ Git Dailer / Kove "together" link, contract VERSION 1.
 *
 * Same rules as the Dailer ⇄ Kove contract: a read-only provider, exported with no manifest
 * permission, that checks the caller's signing certificate in code on every call and fails
 * closed. Nothing leaves the phone; the other app computes nothing from it that it stores.
 *
 * Paths on [AUTHORITY]:
 *  - `version`: one row, column `version`.
 *  - `status`: one row about today: am I working, on leave, travelling or on a holiday, and
 *    when am I back. Lets the dialer assistant say "on leave, back on Monday".
 *  - `occasions?days=n`: birthdays and anniversaries in the next n days (default 7, max 31),
 *    so the dialer can offer "Call Rahul, he turns 30 today" and Kove can offer a wish.
 */
object TogetherContract {
    const val VERSION = 1
    const val AUTHORITY = "com.pocketcal.app.together"
    const val PATH_VERSION = "version"
    const val PATH_STATUS = "status"
    const val PATH_OCCASIONS = "occasions"

    const val COL_VERSION = "version"

    // status
    const val COL_STATE = "state"
    const val COL_LABEL = "label"
    const val COL_UNTIL = "until_date"
    const val COL_BACK_ON = "back_on_date"
    const val COL_SOURCE = "source"
    val STATUS_COLUMNS = arrayOf(COL_STATE, COL_LABEL, COL_UNTIL, COL_BACK_ON, COL_SOURCE)

    const val WORKING = "working"
    const val WEEKEND = "weekend"
    const val HOLIDAY = "holiday"
    const val LEAVE = "leave"
    const val TRAVEL = "travel"

    // occasions
    const val COL_NAME = "name"
    const val COL_DATE = "date"
    const val COL_KIND = "kind"
    const val COL_YEARS = "years"
    val OCCASION_COLUMNS = arrayOf(COL_NAME, COL_DATE, COL_KIND, COL_YEARS, COL_SOURCE)
    const val BIRTHDAY = "birthday"
    const val ANNIVERSARY = "anniversary"

    const val DEFAULT_DAYS = 7
    const val MAX_DAYS = 31

    data class Status(val state: String, val label: String?, val until: LocalDate?, val backOn: LocalDate?)
    data class Occasion(val name: String, val date: LocalDate, val kind: String, val years: Int?)

    /**
     * Today's state. Leave and travel come from the Off / Leave and Business Travel
     * categories; holidays are any other day-off category (the label is the holiday name,
     * never a personal event title). [until] is the last day of the stretch, [backOn] the
     * first working day after it.
     */
    fun status(items: List<CalEvent>, today: LocalDate, weekend: Set<DayOfWeek>): Status {
        val window = today.plusDays(60)
        val todays = EventExpander.byDay(items, today, today)[today].orEmpty()
        val leave = todays.any { it.category.builtIn == BuiltInCategory.OFF }
        val travel = todays.any { it.category.builtIn == BuiltInCategory.TRAVEL }
        val holiday = todays.firstOrNull { it.category.blocksWorkingDay && it.category.builtIn != BuiltInCategory.OFF }
        val blocked = WorkingDays.blockedDates(items, today, window)
        val state = when {
            leave -> LEAVE
            travel -> TRAVEL
            holiday != null -> HOLIDAY
            today.dayOfWeek in weekend -> WEEKEND
            else -> WORKING
        }
        if (state == WORKING) return Status(WORKING, null, null, null)

        val travelDays = if (state == TRAVEL) {
            EventExpander.byDay(items.filter { it.category.builtIn == BuiltInCategory.TRAVEL }, today, window).keys
        } else emptySet()
        fun away(day: LocalDate) =
            if (state == TRAVEL) day in travelDays else !WorkingDays.isWorkingDay(day, weekend, blocked)

        var until = today
        while (until.isBefore(window) && away(until.plusDays(1))) until = until.plusDays(1)
        var backOn = until.plusDays(1)
        while (backOn.isBefore(window) && !WorkingDays.isWorkingDay(backOn, weekend, blocked)) backOn = backOn.plusDays(1)
        val label = if (state == HOLIDAY) holiday?.event?.title else null
        return Status(state, label, until, backOn)
    }

    /** Yearly birthdays and anniversaries from today through today + days - 1. */
    fun occasions(items: List<CalEvent>, today: LocalDate, days: Int): List<Occasion> {
        val span = days.coerceIn(1, MAX_DAYS)
        val kinds = mapOf(BuiltInCategory.BIRTHDAY to BIRTHDAY, BuiltInCategory.ANNIVERSARY to ANNIVERSARY)
        return EventExpander.occurrences(items.filter { it.category.builtIn in kinds }, today, today.plusDays(span - 1L))
            .map { Occasion(it.event.title, it.start, kinds.getValue(it.category.builtIn!!), it.yearCount) }
    }

    /** Parses the `days` query parameter, falling back to the default on anything odd. */
    fun daysParam(raw: String?): Int = raw?.toIntOrNull()?.coerceIn(1, MAX_DAYS) ?: DEFAULT_DAYS
}

/**
 * Who may read the provider: pinned SHA-256 signing-certificate fingerprints (public values).
 * Kept in one list so a key change is one edit.
 */
object TogetherSigners {
    const val DAILER_PACKAGE = "com.gitdailer.phone"
    const val KOVE_PACKAGE = "org.giantrock.kove"

    /** Git Dailer's Play app-signing certificate. */
    const val DAILER_PLAY = "C6:33:91:14:18:E1:A1:FB:EE:41:92:B9:AE:E0:04:C6:73:12:58:BD:79:07:BF:71:4F:15:42:FE:5F:68:54:A3"
    /** Kove's Play app-signing certificate. */
    const val KOVE_PLAY = "F0:46:FC:01:71:46:0F:1A:38:B4:FC:1A:6D:A4:7C:7E:8B:24:5C:8A:D1:B1:4B:0E:A9:AC:C7:BD:E1:88:D7:C5"
    /** The shared GIANT ROCK upload key that sideloaded builds of both apps carry. */
    const val SHARED_UPLOAD = "3D:EA:A3:46:9E:B1:8A:3E:4C:B1:1A:6B:FD:AF:A9:E1:4F:5B:03:10:58:DA:CF:D0:E0:E6:AE:78:73:E7:0B:73"

    val PINS: Map<String, List<String>> = mapOf(
        DAILER_PACKAGE to listOf(DAILER_PLAY, SHARED_UPLOAD),
        KOVE_PACKAGE to listOf(KOVE_PLAY, SHARED_UPLOAD),
    )

    fun bytes(fingerprint: String): ByteArray {
        val hex = fingerprint.replace(":", "").trim()
        require(hex.length == 64 && hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) { "not a SHA-256 fingerprint" }
        return ByteArray(32) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    /** Allowed if the caller is us, or one of its packages is a partner signed with a pinned key. */
    fun allowed(callingUid: Int, myUid: Int, packages: List<String>, hasCert: (pkg: String, sha256: ByteArray) -> Boolean): Boolean {
        if (callingUid == myUid) return true
        return packages.any { pkg ->
            PINS[pkg].orEmpty().any { pin -> runCatching { hasCert(pkg, bytes(pin)) }.getOrDefault(false) }
        }
    }
}
