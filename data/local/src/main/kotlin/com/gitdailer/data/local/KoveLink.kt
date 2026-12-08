package com.gitdailer.data.local

/**
 * Git Dailer ⇄ Kove "together" link, contract VERSION 2 (agreed with the Kove session on 2026-12-08).
 * Both apps export a read-only `recent_scam_contacts` provider with NO manifest permission and check the caller's
 * signing certificate in code on every call (see [TrustedSigners]). Rows only: no text, no names; nothing leaves the phone.
 */
object KoveContract {
    const val VERSION = 2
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
}

/**
 * Who may read our provider: pinned SHA-256 signing-certificate fingerprints (public values, not secrets).
 * Kept in ONE editable list: the Play app-signing keys sit in the suspended Play account and may change.
 */
object TrustedSigners {
    /** Kove's Play app-signing certificate. */
    const val KOVE_PLAY = "F0:46:FC:01:71:46:0F:1A:38:B4:FC:1A:6D:A4:7C:7E:8B:24:5C:8A:D1:B1:4B:0E:A9:AC:C7:BD:E1:88:D7:C5"
    /** The shared GIANT ROCK upload key (the PC-signed installs everyone has today; checked against the signed 1.2.1 APK). */
    const val SHARED_UPLOAD = "3D:EA:A3:46:9E:B1:8A:3E:4C:B1:1A:6B:FD:AF:A9:E1:4F:5B:03:10:58:DA:CF:D0:E0:E6:AE:78:73:E7:0B:73"
    /** Git Dailer's own Play app-signing certificate (for completeness). */
    const val DAILER_PLAY = "C6:33:91:14:18:E1:A1:FB:EE:41:92:B9:AE:E0:04:C6:73:12:58:BD:79:07:BF:71:4F:15:42:FE:5F:68:54:A3"

    /** Certificates Kove may be signed with. Never the upload key alone without Kove's own Play key. */
    val KOVE_PINS = listOf(KOVE_PLAY, SHARED_UPLOAD)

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
