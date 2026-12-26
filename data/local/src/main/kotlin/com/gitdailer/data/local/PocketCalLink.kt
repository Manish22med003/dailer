package com.gitdailer.data.local

import java.time.LocalDate

/**
 * Git Dailer ← PocketCal "together" link, contract VERSION 1 (PocketCal's `TogetherContract`, 2026-12-21).
 * Read-only and one way: PocketCal exports `content://com.pocketcal.app.together/…` with NO manifest permission and
 * checks OUR signing certificate on every call; we read it only when PocketCal itself is signed with its pinned
 * release certificate ([RELEASE_CERT]). Dates and states only; nothing is stored or leaves the phone.
 *
 * Paths: `version` (one row, `version`), `status` (one row about today), `occasions?days=n` (birthdays and
 * anniversaries in the next n days, default 7, max 31). Parsing is tolerant: a missing column is null, an unknown
 * state or kind drops the row, never throws.
 */
object PocketCalContract {
    const val VERSION = 1
    const val PACKAGE = "com.pocketcal.app"
    const val AUTHORITY = "com.pocketcal.app.together"
    const val PATH_VERSION = "version"
    const val PATH_STATUS = "status"
    const val PATH_OCCASIONS = "occasions"
    const val PARAM_DAYS = "days"

    const val COL_VERSION = "version"
    const val COL_STATE = "state"
    const val COL_LABEL = "label"
    const val COL_UNTIL = "until_date"
    const val COL_BACK_ON = "back_on_date"
    const val COL_SOURCE = "source"
    const val COL_NAME = "name"
    const val COL_DATE = "date"
    const val COL_KIND = "kind"
    const val COL_YEARS = "years"

    const val WORKING = "working"
    const val WEEKEND = "weekend"
    const val HOLIDAY = "holiday"
    const val LEAVE = "leave"
    const val TRAVEL = "travel"
    val STATES = setOf(WORKING, WEEKEND, HOLIDAY, LEAVE, TRAVEL)
    /** States the assistant may turn into an away status ("on leave, back on Monday"). */
    val AWAY_STATES = setOf(LEAVE, HOLIDAY, TRAVEL)

    const val BIRTHDAY = "birthday"
    const val ANNIVERSARY = "anniversary"
    val KINDS = setOf(BIRTHDAY, ANNIVERSARY)

    const val DEFAULT_DAYS = 7
    const val MAX_DAYS = 31

    /** PocketCal's release signing certificate (public value). The only key we trust PocketCal to be signed with. */
    const val RELEASE_CERT = "E1:8E:33:4F:47:F1:5E:A6:5D:3E:45:A7:59:13:1D:AA:31:57:98:9A:22:10:01:2E:43:90:D7:53:0E:3A:64:7B"

    /**
     * Today in PocketCal. [label] is a public holiday's name (only for [HOLIDAY]) and is NOT for callers: the
     * assistant uses [state] and the dates only. [until] is the last away day, [backOn] the first working day after.
     */
    data class Status(val state: String, val label: String?, val until: LocalDate?, val backOn: LocalDate?, val source: String) {
        val away: Boolean get() = state in AWAY_STATES
    }

    data class Occasion(val name: String, val date: LocalDate, val kind: String, val years: Int?, val source: String)

    fun days(n: Int): Int = n.coerceIn(1, MAX_DAYS)

    /**
     * Insights → Relationships: the next birthday or anniversary PocketCal / Daysie knows for each of [names].
     * A match is the same name, ignoring case and extra spaces; nothing is guessed from a first name alone.
     */
    fun matchOccasions(names: Collection<String>, occasions: List<Occasion>): Map<String, Occasion> {
        fun norm(s: String) = s.trim().lowercase().split(Regex("\\s+")).joinToString(" ")
        val soonest = occasions.sortedBy { it.date }.groupBy { norm(it.name) }.mapValues { it.value.first() }
        return names.mapNotNull { n -> soonest[norm(n)]?.let { n to it } }.toMap()
    }

    fun version(values: Map<String, Any?>): Int? = int(values[COL_VERSION])

    /** The `status` row; null when the state is missing or unknown to this contract version. */
    fun status(values: Map<String, Any?>): Status? {
        val state = text(values[COL_STATE])?.lowercase() ?: return null
        if (state !in STATES) return null
        return Status(
            state = state,
            label = if (state == HOLIDAY) text(values[COL_LABEL]) else null,
            until = date(values[COL_UNTIL]),
            backOn = date(values[COL_BACK_ON]),
            source = text(values[COL_SOURCE]) ?: "pocketcal",
        )
    }

    /** One `occasions` row; null without a name or a valid date, or with an unknown kind. */
    fun occasion(values: Map<String, Any?>): Occasion? {
        val name = text(values[COL_NAME]) ?: return null
        val date = date(values[COL_DATE]) ?: return null
        val kind = text(values[COL_KIND])?.lowercase()?.takeIf { it in KINDS } ?: return null
        return Occasion(name, date, kind, int(values[COL_YEARS])?.takeIf { it >= 0 }, text(values[COL_SOURCE]) ?: "pocketcal")
    }

    /**
     * Fail closed: trust PocketCal only if it is installed AND signed with [RELEASE_CERT] ([hasCert] wraps
     * PackageManager.hasSigningCertificate(PACKAGE, sha256, CERT_INPUT_SHA256)). Any exception means no.
     */
    fun trusted(installed: Boolean, hasCert: (sha256: ByteArray) -> Boolean): Boolean =
        installed && runCatching { hasCert(TrustedSigners.bytes(RELEASE_CERT)) }.getOrDefault(false)

    private fun text(v: Any?): String? = (v as? String)?.trim()?.takeIf { it.isNotEmpty() }
    private fun int(v: Any?): Int? = when (v) {
        is Number -> v.toInt()
        is String -> v.trim().toIntOrNull()
        else -> null
    }
    private fun date(v: Any?): LocalDate? = text(v)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}
