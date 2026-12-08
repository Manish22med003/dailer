package com.gitdailer.core.model

/**
 * A machine-readable explanation attached to any automated decision (spam verdict, suggestion,
 * priority). The UI renders it; it is never free-form generated text.
 */
data class Reason(val code: ReasonCode, val detail: String? = null)

enum class ReasonCode {
    // protection
    IN_CONTACTS, EMERGENCY_NUMBER, RECENT_OUTGOING, USER_BLOCK_RULE, USER_ALLOW_RULE, HIDDEN_NUMBER,
    UNKNOWN_NUMBER, NETWORK_VERIFIED, NETWORK_VERIFICATION_FAILED, REPORTED_BY_YOU, PREFIX_RULE,
    COUNTRY_RULE, QUIET_HOURS, REPEATED_SHORT_CALLS, FIRST_TIME_CALLER, SYSTEM_BLOCKED, LIKELY_SPAM, REPEAT_CALL_BREAKTHROUGH, SHARED_SPAM_LIST, FAMILY_MODE,
    // intelligence
    FAVOURITE, FREQUENT, REPEATED_ATTEMPTS, NOT_RETURNED, USUAL_TIME, RECENT, MATCHED_NOTE,
    MATCHED_NAME, MATCHED_NUMBER, MATCHED_ORGANIZATION, SAME_COUNTRY_SIM, LAST_USED_SIM,
}
