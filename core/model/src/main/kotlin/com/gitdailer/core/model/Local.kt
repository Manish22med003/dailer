package com.gitdailer.core.model

enum class RuleMatch { EXACT, PREFIX, COUNTRY_CODE, HIDDEN, UNKNOWN_CALLERS }
enum class RuleAction { ALLOW, WARN, SILENCE, BLOCK }

/** A user-defined call rule evaluated by the protection engine. */
data class BlockRule(
    val id: Long = 0,
    val match: RuleMatch,
    /** Number (EXACT), digits prefix incl. optional '+' (PREFIX), country code digits (COUNTRY_CODE). */
    val pattern: String = "",
    val action: RuleAction,
    val enabled: Boolean = true,
    /** Optional schedule in minutes after midnight; null = always. */
    val startMinute: Int? = null,
    val endMinute: Int? = null,
    val label: String? = null,
    val createdAt: Long = 0,
)

enum class ReminderKind { CALLBACK, FOLLOW_UP }

data class Reminder(
    val id: Long = 0,
    val kind: ReminderKind,
    val number: String?,
    val lookupKey: String?,
    val displayName: String?,
    val note: String?,
    val dueAt: Long,
    val done: Boolean = false,
    val createdAt: Long = 0,
)

data class ContactNote(
    val id: Long = 0,
    val lookupKey: String,
    val text: String,
    val createdAt: Long,
    val updatedAt: Long,
)

data class SpamReport(val number: String, val reportedAt: Long)

enum class SimPreferenceScope { CONTACT, NUMBER, GROUP }

data class SimPreference(val scope: SimPreferenceScope, val target: String, val simKey: String)

/** A WhatsApp / Teams / Meet / Signal / Telegram call seen in that app's notification (kept on the phone only). */
data class AppCall(val id: Long, val app: String, val title: String, val at: Long, val missed: Boolean, val notificationKey: String?, val outgoing: Boolean = false)
