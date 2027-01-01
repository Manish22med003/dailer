package com.gitdailer.data.local

import com.gitdailer.core.model.CallType

/**
 * Git Dailer ⇄ Kove "together" link, contract VERSION 3 (v2 agreed with the Kove session on 2026-12-08; v3 adds the
 * `version`, `ask` and `family` paths, the v2 `recent` path and its columns are unchanged).
 * Both apps export a read-only `recent_scam_contacts` provider with NO manifest permission and check the caller's
 * signing certificate in code on every call (see [TrustedSigners]). Rows only: no text, no names; nothing leaves the phone.
 */
object KoveContract {
    const val VERSION = 3
    const val KOVE_PACKAGE = "org.giantrock.kove"
    const val OUR_AUTHORITY = "com.gitdailer.phone.recent_scam_contacts"
    const val KOVE_AUTHORITY = "org.giantrock.kove.recent_scam_contacts"
    const val PATH = "recent"

    const val COL_NUMBER = "number"
    const val COL_VERDICT = "verdict"
    const val COL_REASON = "reason_code"
    const val COL_AT = "at_ms"
    const val COL_SOURCE = "source"
    val COLUMNS = arrayOf(COL_NUMBER, COL_VERDICT, COL_REASON, COL_AT, COL_SOURCE)

    const val SCAM = "scam"
    const val SPAM = "spam"
    const val BLOCKED = "blocked"
    const val OTP_RECENT = "otp_recent"
    const val BANK_RECENT = "bank_recent"
    val VERDICTS = setOf(SCAM, SPAM, BLOCKED, OTP_RECENT, BANK_RECENT)

    // Our reason codes.
    const val R_SPAM_MARKED = "spam_marked"
    const val R_SPAM_SERIES = "spam_series"
    const val R_SCAM_PATTERN = "scam_pattern"
    const val R_ASSISTANT_FLAGGED = "assistant_flagged"
    const val R_USER_BLOCKED = "user_blocked"

    /** Ours: suspicious/spam calls for 30 minutes, blocked numbers for 180 days. */
    const val SUSPICIOUS_WINDOW_MS = 30 * 60_000L
    const val BLOCKED_WINDOW_MS = 180L * 86_400_000L
    /** Kove's otp/bank "recent" window: `?minutes=` default 10, max 60. */
    const val OTP_MINUTES = 10

    data class Row(val number: String, val verdict: String, val reasonCode: String, val atMs: Long, val source: String)

    /**
     * The rows our provider serves: scam/spam call signals of the last 30 minutes, blocked ones (signals, numbers the
     * user marked spam, exact-number block rules) of the last 180 days. Newest first, one row per number and verdict.
     */
    fun ourRows(
        signals: List<ScamSignalEntity>,
        spamReports: List<SpamReportEntity>,
        blockRules: List<BlockRuleEntity>,
        now: Long,
    ): List<Row> {
        val rows = ArrayList<Row>()
        signals.forEach { s ->
            val window = if (s.verdict == BLOCKED) BLOCKED_WINDOW_MS else SUSPICIOUS_WINDOW_MS
            if (s.verdict in setOf(SCAM, SPAM, BLOCKED) && now - s.at in 0..window) rows += Row(s.number, s.verdict, s.reasonCode, s.at, "dailer")
        }
        spamReports.forEach { r -> if (now - r.reportedAt in 0..BLOCKED_WINDOW_MS) rows += Row(r.number, BLOCKED, R_SPAM_MARKED, r.reportedAt, "dailer") }
        blockRules.forEach { b ->
            if (b.enabled && b.match == "EXACT" && b.action == "BLOCK" && now - b.createdAt in 0..BLOCKED_WINDOW_MS) {
                rows += Row(b.pattern, BLOCKED, R_USER_BLOCKED, b.createdAt, "dailer")
            }
        }
        return rows.sortedByDescending { it.atMs }.distinctBy { it.number.filter(Char::isDigit) + "|" + it.verdict }
    }

    /**
     * One row from Kove's provider. VERSION 2 has [COLUMNS]; VERSION 1 had `_id|number|display|reason|blocked_at`
     * (reason "blocked_in_kove"), read as verdict=blocked. Unknown verdicts or rows without a number are dropped.
     */
    fun fromKove(values: Map<String, Any?>): Row? {
        val number = (values[COL_NUMBER] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val verdict = values[COL_VERDICT] as? String
        if (verdict != null) {
            if (verdict !in VERDICTS) return null
            val at = (values[COL_AT] as? Number)?.toLong() ?: return null
            return Row(number, verdict, (values[COL_REASON] as? String) ?: "none", at, (values[COL_SOURCE] as? String) ?: "kove")
        }
        if (values.containsKey("blocked_at") || values["reason"] == "blocked_in_kove") {
            val at = (values["blocked_at"] as? Number)?.toLong() ?: 0L
            return Row(number, BLOCKED, R_USER_BLOCKED, at, "kove")
        }
        return null
    }

    // ---- Contract v3: three more paths on the same authority. ----
    /** One row, column `version`. A v2 app has no such path and throws IllegalArgumentException: read as [VERSION_V2]. */
    const val PATH_VERSION = "version"
    /** K2 "one ask": `ask?numbers=<E164>[,<E164>…]&days=<n>`, one row per number the app has anything for. */
    const val PATH_ASK = "ask"
    /** K5 "family mode across both apps": exactly one row. */
    const val PATH_FAMILY = "family"
    const val VERSION_V2 = 2
    const val PARAM_NUMBERS = "numbers"
    const val PARAM_DAYS = "days"
    const val ASK_MAX_NUMBERS = 10
    const val ASK_DAYS_DEFAULT = 30
    const val ASK_DAYS_MAX = 365
    /** Reader rule: give up after 1 s. */
    const val READ_TIMEOUT_MS = 1_000L

    const val COL_VERSION = "version"
    val VERSION_COLUMNS = arrayOf(COL_VERSION)

    const val COL_LAST_AT = "last_at_ms"
    const val COL_LAST_DIRECTION = "last_direction"
    const val COL_COUNT_IN = "count_in"
    const val COL_COUNT_OUT = "count_out"
    const val COL_COUNT_MISSED = "count_missed"
    const val COL_TALK_S = "talk_s"
    val ASK_COLUMNS = arrayOf(COL_NUMBER, COL_LAST_AT, COL_LAST_DIRECTION, COL_COUNT_IN, COL_COUNT_OUT, COL_COUNT_MISSED, COL_TALK_S, COL_VERDICT, COL_REASON, COL_SOURCE)

    const val COL_ENABLED = "enabled"
    const val COL_FAMILY_NUMBER = "family_number"
    const val COL_UNKNOWN_CALLERS = "unknown_callers"
    const val COL_SCAM_ALERT = "scam_alert"
    const val COL_UPDATED_AT = "updated_at_ms"
    val FAMILY_COLUMNS = arrayOf(COL_ENABLED, COL_FAMILY_NUMBER, COL_UNKNOWN_CALLERS, COL_SCAM_ALERT, COL_UPDATED_AT, COL_SOURCE)

    const val DIR_IN = "in"
    const val DIR_OUT = "out"
    /** Our `unknown_callers` values (Kove's are `filter` | `none`; each app's value applies only to itself). */
    const val UNKNOWN_ASSISTANT = "assistant"
    const val UNKNOWN_SILENCE = "silence"
    const val SOURCE_DAILER = "dailer"
    const val SOURCE_KOVE = "kove"

    data class AskQuery(val numbers: List<String>, val days: Int)

    /**
     * The `ask` query parameters: at most [ASK_MAX_NUMBERS] E.164 numbers (anything else is dropped, repeats once),
     * `days` default [ASK_DAYS_DEFAULT], maximum [ASK_DAYS_MAX].
     */
    fun parseAsk(numbers: String?, days: String?): AskQuery {
        val list = numbers.orEmpty().split(',').mapNotNull { raw ->
            // An unescaped "+" in a URI arrives as a space, so the "+" is optional here.
            val t = raw.filterNot { it == ' ' || it == '-' }.removePrefix("+")
            if (t.length in 6..15 && t.all { it in '0'..'9' }) "+$t" else null
        }.distinct().take(ASK_MAX_NUMBERS)
        val d = days?.trim()?.toIntOrNull()?.takeIf { it > 0 }?.coerceAtMost(ASK_DAYS_MAX) ?: ASK_DAYS_DEFAULT
        return AskQuery(list, d)
    }

    /** One call from the call log, for [askRows]: no name, no note. */
    data class AskCall(val number: String, val atMs: Long, val type: CallType, val durationS: Long)

    data class AskRow(
        val number: String,
        val lastAtMs: Long?,
        val lastDirection: String?,
        val countIn: Int,
        val countOut: Int,
        val countMissed: Int,
        val talkS: Long,
        val verdict: String?,
        val reasonCode: String?,
        val source: String,
    )

    private fun key(number: String): String = number.filter(Char::isDigit).takeLast(10)

    /**
     * The rows our provider serves for `ask`: counts and times of the calls with each asked number in the last
     * [AskQuery.days], plus our newest v2 verdict for it ([verdicts] are [ourRows]). No row for a number we have
     * nothing for. Numbers are matched on their last 10 digits.
     */
    fun askRows(query: AskQuery, calls: List<AskCall>, verdicts: List<Row>, now: Long): List<AskRow> {
        val since = now - query.days * 86_400_000L
        val inWindow = calls.filter { it.atMs in since..now }.groupBy { key(it.number) }
        return query.numbers.mapNotNull { number ->
            val k = key(number)
            val mine = inWindow[k].orEmpty().filter { it.type != CallType.UNKNOWN }
            val verdict = verdicts.filter { key(it.number) == k }.maxByOrNull { it.atMs }
            if (mine.isEmpty() && verdict == null) return@mapNotNull null
            val last = mine.maxByOrNull { it.atMs }
            AskRow(
                number = number,
                lastAtMs = last?.atMs,
                lastDirection = last?.let { if (it.type == CallType.OUTGOING) DIR_OUT else DIR_IN },
                countIn = mine.count { it.type == CallType.INCOMING || it.type == CallType.ANSWERED_EXTERNALLY },
                countOut = mine.count { it.type == CallType.OUTGOING },
                countMissed = mine.count { it.type == CallType.MISSED || it.type == CallType.REJECTED },
                talkS = mine.sumOf { it.durationS.coerceAtLeast(0) },
                verdict = verdict?.verdict,
                reasonCode = verdict?.reasonCode,
                source = SOURCE_DAILER,
            )
        }
    }

    /** One `ask` row from Kove. Rows without a number are dropped; unknown verdicts and directions read as none. */
    fun askFromKove(values: Map<String, Any?>): AskRow? {
        val number = (values[COL_NUMBER] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        fun int(col: String) = (values[col] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        val verdict = (values[COL_VERDICT] as? String)?.takeIf { it in VERDICTS }
        return AskRow(
            number = number,
            lastAtMs = (values[COL_LAST_AT] as? Number)?.toLong()?.takeIf { it > 0 },
            lastDirection = (values[COL_LAST_DIRECTION] as? String)?.takeIf { it == DIR_IN || it == DIR_OUT },
            countIn = int(COL_COUNT_IN),
            countOut = int(COL_COUNT_OUT),
            countMissed = int(COL_COUNT_MISSED),
            talkS = (values[COL_TALK_S] as? Number)?.toLong()?.coerceAtLeast(0) ?: 0L,
            verdict = verdict,
            reasonCode = if (verdict != null) values[COL_REASON] as? String else null,
            source = (values[COL_SOURCE] as? String) ?: SOURCE_KOVE,
        )
    }

    /** The newest contact with one person: our last call or Kove's last SMS ([message]). */
    data class LastContact(val atMs: Long, val message: Boolean)

    /**
     * K2 merge for "when did X last contact me?": our last call with the contact and Kove's `ask` rows for the
     * contact's numbers. The newest wins; at the same moment the call does.
     */
    fun newestContact(ourLastCallAt: Long?, kove: List<AskRow>): LastContact? {
        val sms = kove.mapNotNull { it.lastAtMs }.maxOrNull()
        return when {
            sms != null && (ourLastCallAt == null || sms > ourLastCallAt) -> LastContact(sms, message = true)
            ourLastCallAt != null -> LastContact(ourLastCallAt, message = false)
            else -> null
        }
    }

    data class FamilyRow(
        val enabled: Boolean,
        val familyNumber: String?,
        val unknownCallers: String,
        val scamAlert: Boolean,
        val updatedAtMs: Long,
        val source: String,
    )

    /** The one `family` row our provider serves ([familyE164] blank: NULL). */
    fun ourFamilyRow(enabled: Boolean, familyE164: String?, toAssistant: Boolean, scamAlert: Boolean, updatedAtMs: Long): FamilyRow =
        FamilyRow(enabled, familyE164?.trim()?.takeIf { it.isNotEmpty() }, if (toAssistant) UNKNOWN_ASSISTANT else UNKNOWN_SILENCE, scamAlert, updatedAtMs, SOURCE_DAILER)

    /** Kove's `family` row; null when it has no `updated_at_ms` (it could not be compared with ours). */
    fun familyFromKove(values: Map<String, Any?>): FamilyRow? {
        val at = (values[COL_UPDATED_AT] as? Number)?.toLong() ?: return null
        return FamilyRow(
            enabled = (values[COL_ENABLED] as? Number)?.toInt() == 1,
            familyNumber = (values[COL_FAMILY_NUMBER] as? String)?.trim()?.takeIf { it.isNotEmpty() },
            unknownCallers = (values[COL_UNKNOWN_CALLERS] as? String).orEmpty(),
            scamAlert = (values[COL_SCAM_ALERT] as? Number)?.toInt() == 1,
            updatedAtMs = at,
            source = (values[COL_SOURCE] as? String) ?: SOURCE_KOVE,
        )
    }

    /** K5: Kove's row replaces our copy only when its `updated_at_ms` is newer (also when it says `enabled=0`). */
    fun koveFamilyWins(ourUpdatedAtMs: Long, kove: FamilyRow?): Boolean = kove != null && kove.updatedAtMs > ourUpdatedAtMs

    /**
     * The other app's contract version from [read] (the value of its `version` row). A v2 app has no `version` path
     * and throws IllegalArgumentException, and that (or no row, or a lower number) is [VERSION_V2]. Other failures
     * (SecurityException…) are thrown on: the reader turns them into "no data".
     */
    inline fun versionOrV2(read: () -> Int?): Int =
        try { (read() ?: VERSION_V2).coerceAtLeast(VERSION_V2) } catch (_: IllegalArgumentException) { VERSION_V2 }
}

/**
 * Who may read our provider: pinned SHA-256 signing-certificate fingerprints (public values, not secrets).
 * Kept in ONE editable list: the Play app-signing keys sit in the suspended Play account and may change.
 */
object TrustedSigners {
    /** Kove's Play app-signing certificate, V3.2 signer (what Android 17+ sees). */
    const val KOVE_PLAY = "F0:46:FC:01:71:46:0F:1A:38:B4:FC:1A:6D:A4:7C:7E:8B:24:5C:8A:D1:B1:4B:0E:A9:AC:C7:BD:E1:88:D7:C5"
    /** Kove's Play app-signing certificate, V3.0 signer (what Android 16 and older see; read by the PC, 1 Jan 2027). */
    const val KOVE_PLAY_LEGACY = "36:7A:A9:BD:C5:C6:D3:E5:09:AD:FE:D3:33:1B:1F:B2:52:81:70:30:72:AB:AD:2E:C0:2C:4F:04:E1:65:26:F3"
    /** The shared GIANT ROCK upload key (the PC-signed installs everyone has today; checked against the signed 1.2.1 APK). */
    const val SHARED_UPLOAD = "3D:EA:A3:46:9E:B1:8A:3E:4C:B1:1A:6B:FD:AF:A9:E1:4F:5B:03:10:58:DA:CF:D0:E0:E6:AE:78:73:E7:0B:73"
    /** Git Dailer's own Play app-signing certificate, V3.0 signer (Android 16 and older; for partners, for completeness). */
    const val DAILER_PLAY = "C6:33:91:14:18:E1:A1:FB:EE:41:92:B9:AE:E0:04:C6:73:12:58:BD:79:07:BF:71:4F:15:42:FE:5F:68:54:A3"
    /** Git Dailer's own Play app-signing certificate, V3.2 signer (Android 17+; partners must pin both). */
    const val DAILER_PLAY_V32 = "0F:AF:AB:69:08:8F:08:31:8D:F9:93:78:EF:7D:89:3A:21:74:59:53:83:A1:6D:4F:A0:5B:C2:10:0C:76:3E:3A"

    /** Certificates Kove may be signed with. Never the upload key alone without Kove's own Play key. */
    val KOVE_PINS = listOf(KOVE_PLAY_LEGACY, KOVE_PLAY, SHARED_UPLOAD)

    fun bytes(fingerprint: String): ByteArray {
        val hex = fingerprint.replace(":", "").trim()
        require(hex.length == 64 && hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) { "not a SHA-256 fingerprint" }
        return ByteArray(32) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    /**
     * Fail closed: allowed only if the calling uid is ourselves, or one of its packages is Kove AND is signed with a
     * pinned certificate ([hasCert] wraps PackageManager.hasSigningCertificate(pkg, sha256, CERT_INPUT_SHA256)).
     */
    fun allowed(callingUid: Int, myUid: Int, packages: List<String>, hasCert: (pkg: String, sha256: ByteArray) -> Boolean): Boolean {
        if (callingUid == myUid) return true
        return packages.any { pkg ->
            pkg == KoveContract.KOVE_PACKAGE && KOVE_PINS.any { pin -> runCatching { hasCert(pkg, bytes(pin)) }.getOrDefault(false) }
        }
    }
}
