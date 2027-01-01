package com.gitdailer.data.local

import java.time.LocalDate

/**
 * Git Dailer ← Daysie "together" link, contract VERSION 1 (Daysie's `TogetherContract`, 2026-12-21). Daysie is the
 * GIANT ROCK calendar, called PocketCal until December 2026: its package and authority keep the old name on purpose,
 * and its rows still say `source = "pocketcal"`.
 * Read-only and one way: Daysie exports `content://com.pocketcal.app.together/…` with NO manifest permission and
 * checks OUR signing certificate on every call; we read it only when Daysie itself is signed with one of the pinned
 * certificates in [DaysieSigners]. Fail closed: no match means Daysie is treated as not installed.
 *
 * PRIVACY: nothing read from Daysie is stored, logged or sent anywhere. Rows live in memory only for as long as the
 * screen or the status check that asked for them. The one thing that leaves this reader is the assistant's away
 * status (state and back-on day, e.g. "Out of office, back on Monday"), which is the status the user already
 * publishes under "Follow my calendar"; never a holiday name, an event title, or a birthday / anniversary name.
 *
 * Paths: `version` (one row, `version`), `status` (one row about today), `occasions?days=n` (birthdays and
 * anniversaries in the next n days, default 7, max 31). Parsing is tolerant: a missing column is null, an unknown
 * state or kind drops the row, never throws.
 */
object DaysieContract {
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

    /**
     * Today in Daysie. [label] is a public holiday's name (only for [HOLIDAY]) and is NOT for callers: the
     * assistant uses [state] and the dates only. [until] is the last away day, [backOn] the first working day after.
     */
    data class Status(val state: String, val label: String?, val until: LocalDate?, val backOn: LocalDate?, val source: String) {
        val away: Boolean get() = state in AWAY_STATES
    }

    data class Occasion(val name: String, val date: LocalDate, val kind: String, val years: Int?, val source: String)

    fun days(n: Int): Int = n.coerceIn(1, MAX_DAYS)

    /**
     * Insights → Relationships: the next birthday or anniversary Daysie knows for each of [names].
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
     * Fail closed: trust Daysie only if it is installed AND signed with one of [pins] ([hasCert] wraps
     * PackageManager.hasSigningCertificate(PACKAGE, sha256, CERT_INPUT_SHA256)). Any exception means no.
     */
    fun trusted(installed: Boolean, pins: List<String> = DaysieSigners.PINS, hasCert: (sha256: ByteArray) -> Boolean): Boolean =
        installed && DaysieSigners.matches(pins, hasCert)

    /**
     * "Call Rahul, he turns 30 today": the one occasion worth a row on Recents. [Suggestion.name] is the phone
     * contact's own display name, [inDays] 0 = today, 1 = tomorrow.
     */
    data class Suggestion(val name: String, val number: String, val lookupKey: String, val kind: String, val years: Int?, val inDays: Int)

    /** A phone contact that can be called, for [suggestion]. */
    data class Callable(val name: String, val number: String, val lookupKey: String)

    /**
     * The first of [occasions] that is today (else tomorrow) and whose name is exactly one phone contact's name
     * (letter case and extra spaces aside). No guessing: a name no contact has, or one that two contacts share,
     * gives no suggestion, so there is never a row that cannot call or that calls the wrong person. Today wins over
     * tomorrow, a birthday over an anniversary. [skipLookupKeys]: contacts already shown (the phone-contact birthday
     * card), so one person is not listed twice.
     */
    fun suggestion(occasions: List<Occasion>, contacts: List<Callable>, today: LocalDate, skipLookupKeys: Set<String> = emptySet()): Suggestion? {
        fun norm(s: String) = s.trim().split(Regex("\\s+")).joinToString(" ").lowercase()
        val byName = contacts.filter { it.number.isNotBlank() }.groupBy { norm(it.name) }
        return occasions
            .mapNotNull { o ->
                val gap = java.time.temporal.ChronoUnit.DAYS.between(today, o.date)
                if (gap < 0 || gap > 1) return@mapNotNull null
                val c = byName[norm(o.name)]?.distinctBy { it.lookupKey }?.singleOrNull() ?: return@mapNotNull null
                if (c.lookupKey in skipLookupKeys && o.kind == BIRTHDAY) return@mapNotNull null
                Suggestion(c.name, c.number, c.lookupKey, o.kind, o.years?.takeIf { it > 0 }, gap.toInt())
            }
            .minWithOrNull(compareBy<Suggestion> { it.inDays }.thenBy { if (it.kind == BIRTHDAY) 0 else 1 })
    }

    private fun text(v: Any?): String? = (v as? String)?.trim()?.takeIf { it.isNotEmpty() }
    private fun int(v: Any?): Int? = when (v) {
        is Number -> v.toInt()
        is String -> v.trim().toIntOrNull()
        else -> null
    }
    private fun date(v: Any?): LocalDate? = text(v)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}

/**
 * Who Daysie may be signed with: pinned SHA-256 signing-certificate fingerprints (public values, not secrets), in the
 * same style as [TrustedSigners]. One editable list.
 */
object DaysieSigners {
    /** The release key Daysie was first signed with (as PocketCal). */
    const val RELEASE = "E1:8E:33:4F:47:F1:5E:A6:5D:3E:45:A7:59:13:1D:AA:31:57:98:9A:22:10:01:2E:43:90:D7:53:0E:3A:64:7B"

    /**
     * Daysie's Google Play app-signing certificate (com.pocketcal.app, production; read by the PC through the Play
     * API on 27 Dec 2026). With it a Daysie installed from Google Play is trusted.
     */
    const val PLAY = "D6:85:39:96:76:29:FF:B9:E8:FC:53:66:52:00:E7:45:D3:81:89:7E:4D:EA:28:68:EA:FE:53:06:CD:69:D0:61"

    /** Daysie's Google Play app-signing certificate, V3.2 signer (what Android 17+ sees; [PLAY] is the V3.0 one). Read by the PC, 1 Jan 2027. */
    const val PLAY_V32 = "C7:53:ED:1A:E6:FE:09:D1:FB:CF:06:CD:02:AF:27:94:4D:E4:F9:0F:3E:67:5A:AF:42:18:BE:51:B6:E4:AA:86"

    /** [RELEASE], the shared GIANT ROCK upload key that test builds carry ([TrustedSigners.SHARED_UPLOAD]), and both Play keys. */
    val PINS = listOf(RELEASE, TrustedSigners.SHARED_UPLOAD, PLAY, PLAY_V32)

    /** [pin] as 32 bytes, or null when it is blank (the empty placeholder) or not a SHA-256 fingerprint. Colons and letter case don't matter. */
    fun bytesOrNull(pin: String): ByteArray? = pin.trim().takeIf { it.isNotEmpty() }?.let { runCatching { TrustedSigners.bytes(it) }.getOrNull() }

    /**
     * Fail closed: true only when [hasCert] says yes for a usable pin. A blank or malformed pin is skipped (never
     * asked about, never a match), an exception from [hasCert] is a no, and an empty list trusts nobody.
     */
    fun matches(pins: List<String>, hasCert: (sha256: ByteArray) -> Boolean): Boolean =
        pins.any { pin -> bytesOrNull(pin)?.let { sha -> runCatching { hasCert(sha) }.getOrDefault(false) } ?: false }
}
