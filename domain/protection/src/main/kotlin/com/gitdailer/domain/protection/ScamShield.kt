package com.gitdailer.domain.protection

import com.gitdailer.core.model.ReasonCode

/** What the live warning says. One kind at a time, the most specific first. */
enum class ScamKind { DIGITAL_ARREST, POLICE_CBI, COURIER_CUSTOMS, ACCOUNT_BLOCKED, KYC, OTP, SMS_SCAM, BLOCKED_IN_KOVE, SHARED_SPAM, SPAM_CALLER }

/**
 * A recent signal about the caller from either app. [verdict] and [reasonCode] use the shared
 * Kove contract words (scam, spam, blocked, otp_recent, bank_recent / fake_kyc, account_block, …).
 */
data class ScamClue(val verdict: String, val reasonCode: String, val at: Long, val fromKove: Boolean)

data class ScamWarning(val kind: ScamKind, val minutesAgo: Long? = null, val fromKove: Boolean = false)

/**
 * The scam shield: a live warning on the calling screen, worked out on the phone only (no recording,
 * no microphone). Pure, so the rules are tested. It only warns; it never blocks or hangs up.
 */
object ScamShield {
    private const val MIN = 60_000L
    const val SMS_WINDOW_MS = 24 * 60 * MIN
    const val OTP_WINDOW_MS = 10 * MIN
    const val BLOCKED_WINDOW_MS = 180L * 24 * 60 * MIN

    private val words: List<Pair<ScamKind, List<String>>> = listOf(
        ScamKind.DIGITAL_ARREST to listOf("digital arrest", "video call arrest", "stay on video", "don't tell anyone", "do not tell anyone"),
        ScamKind.POLICE_CBI to listOf("cbi", "police", "cyber cell", "crime branch", "narcotics", "enforcement directorate", "customs officer", "trai", "arrest warrant", "fir "),
        ScamKind.COURIER_CUSTOMS to listOf("courier", "parcel", "fedex", "customs", "drugs in your", "package seized"),
        ScamKind.ACCOUNT_BLOCKED to listOf("account blocked", "account will be blocked", "account suspended", "sim will be blocked", "number will be blocked", "card blocked", "band ho jayega"),
        ScamKind.KYC to listOf("kyc", "update your pan", "aadhaar update", "re-verify", "verification pending"),
        ScamKind.OTP to listOf("otp", "one time password", "verification code", "share the code", "6 digit code", "6-digit code"),
    )

    /** The strongest scam pattern in what the caller said to the assistant, if any. */
    fun fromText(text: String?): ScamKind? {
        val t = " " + (text ?: return null).lowercase().replace(Regex("\\s+"), " ") + " "
        if (t.isBlank()) return null
        return words.firstOrNull { (_, list) -> list.any { w -> if (w.length <= 4) Regex("\\b${Regex.escape(w.trim())}\\b").containsMatchIn(t) else t.contains(w) } }?.first
    }

    private fun kindFor(reasonCode: String): ScamKind = when (reasonCode) {
        "fake_kyc" -> ScamKind.KYC
        "account_block" -> ScamKind.ACCOUNT_BLOCKED
        "otp_request" -> ScamKind.OTP
        else -> ScamKind.SMS_SCAM
    }

    fun assess(
        now: Long,
        inContacts: Boolean,
        reasons: List<ReasonCode>,
        clues: List<ScamClue>,
        transcript: String?,
        sharedSpam: Boolean,
    ): ScamWarning? {
        fromText(transcript)?.let { return ScamWarning(it) }
        // The same caller sent a scam text in the last day (Kove's SMS shield).
        clues.filter { it.verdict == "scam" && now - it.at in 0..SMS_WINDOW_MS }.maxByOrNull { it.at }?.let {
            return ScamWarning(kindFor(it.reasonCode), (now - it.at) / MIN, it.fromKove)
        }
        if (inContacts) return null
        // A bank OTP arrived minutes ago and now a stranger is calling: the classic "read me the code" call.
        clues.filter { (it.verdict == "otp_recent" || it.verdict == "bank_recent") && now - it.at in 0..OTP_WINDOW_MS }.maxByOrNull { it.at }?.let {
            return ScamWarning(ScamKind.OTP, (now - it.at) / MIN, it.fromKove)
        }
        // One block list across both apps: blocked in Kove (its own block, or a text it blocked) within 180 days.
        clues.filter { it.fromKove && it.verdict == "blocked" && now - it.at in 0..BLOCKED_WINDOW_MS }.maxByOrNull { it.at }?.let {
            return ScamWarning(ScamKind.BLOCKED_IN_KOVE, fromKove = true)
        }
        if (sharedSpam) return ScamWarning(ScamKind.SHARED_SPAM)
        if (ReasonCode.LIKELY_SPAM in reasons || clues.any { it.verdict == "spam" && now - it.at in 0..SMS_WINDOW_MS }) return ScamWarning(ScamKind.SPAM_CALLER)
        return null
    }
}

/** Family / elderly mode: only saved contacts ring. Emergency numbers and repeat calls always ring. */
object FamilyGate {
    enum class Route { RING, SILENCE, ASSISTANT }

    fun route(enabled: Boolean, inContacts: Boolean, emergency: Boolean, repeatCall: Boolean, toAssistant: Boolean): Route = when {
        !enabled || inContacts || emergency || repeatCall -> Route.RING
        toAssistant -> Route.ASSISTANT
        else -> Route.SILENCE
    }
}
