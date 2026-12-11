package com.gitdailer.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "sim_preference")
data class SimPreferenceEntity(
    /** "contact:<lookupKey>" or "number:<normalized>". */
    @PrimaryKey val key: String,
    val simKey: String,
    val updatedAt: Long,
)

@Entity(tableName = "favorite_order")
data class FavoriteOrderEntity(@PrimaryKey val lookupKey: String, val position: Int)

/** Private notes: [cipherText] is AES-GCM encrypted with a hardware-backed Keystore key. */
@Entity(tableName = "contact_note", indices = [Index("lookupKey")])
data class ContactNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lookupKey: String,
    val cipherText: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "block_rule")
data class BlockRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val match: String,
    val pattern: String,
    val action: String,
    val enabled: Boolean,
    val startMinute: Int?,
    val endMinute: Int?,
    val label: String?,
    val createdAt: Long,
)

@Entity(tableName = "spam_report")
data class SpamReportEntity(@PrimaryKey val number: String, val reportedAt: Long)

@Entity(tableName = "reminder", indices = [Index("dueAt")])
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val number: String?,
    val lookupKey: String?,
    val displayName: String?,
    val note: String?,
    val dueAt: Long,
    val done: Boolean,
    val createdAt: Long,
)

@Entity(tableName = "quick_response")
data class QuickResponseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val position: Int,
)

/** "Don't warn me again" acknowledgements for roaming / international prompts. */
@Entity(tableName = "dismissed_warning", primaryKeys = ["number", "kind"])
data class DismissedWarningEntity(val number: String, val kind: String, val at: Long)

/**
 * Private, on-device copy of call history used only for statistics. Android keeps roughly the
 * 500 most recent calls; this archive lets weekly / monthly / yearly totals grow beyond that.
 * Never uploaded; the user can delete it from the statistics screen.
 */
@Entity(tableName = "call_archive", primaryKeys = ["date", "number", "type"])
data class CallArchiveEntity(
    val date: Long,
    val number: String,
    val type: String,
    val normalizedNumber: String?,
    val durationSeconds: Long,
    val phoneAccountComponent: String?,
    val phoneAccountId: String?,
    val cachedName: String?,
    val presentation: String,
)

/** Video, animated image or photo shown full-screen when this contact calls. [path] is a private copy in app storage. */
@Entity(tableName = "caller_media")
data class CallerMediaEntity(
    @PrimaryKey val lookupKey: String,
    val path: String,
    /** VIDEO, ANIMATED (GIF / animated WebP) or IMAGE. */
    val kind: String,
    val updatedAt: Long,
)

/** Per-contact calling card style: how the name looks over the calling screen and whether the number shows. */
@Entity(tableName = "caller_poster")
data class CallerPosterEntity(
    @PrimaryKey val lookupKey: String,
    val font: String,
    /** ARGB colour of the name. */
    val color: Long,
    /** Null follows the global setting. */
    val showNumber: Boolean?,
    val updatedAt: Long,
)

/** A call from another app (WhatsApp, Teams…), saved from its notification. Nothing leaves the phone. */
@Entity(tableName = "app_calls", indices = [androidx.room.Index(value = ["app", "at"])])
data class AppCallEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Package name of the app. */
    val app: String,
    /** Caller or group name as the notification showed it. */
    val title: String,
    val at: Long,
    val missed: Boolean,
    val notificationKey: String?,
    /** A call you made from that app. Added in v6 (ALTER TABLE … DEFAULT 0). */
    @androidx.room.ColumnInfo(defaultValue = "0")
    val outgoing: Boolean = false,
)

/**
 * One suspicious, spam or blocked call seen by this phone (1.3). Feeds the scam shield and the read-only
 * `recent_scam_contacts` provider Kove reads. Numbers are E.164; never names or text.
 */
@Entity(tableName = "scam_signal", indices = [Index("number"), Index("at")])
data class ScamSignalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val number: String,
    /** `scam` | `spam` | `blocked` (Kove contract v2). */
    val verdict: String,
    /** Contract reason code, e.g. `spam_marked`, `spam_series`, `scam_pattern`, `assistant_flagged`, `user_blocked`. */
    val reasonCode: String,
    val at: Long,
)

/** The community spam list downloaded from the GIANT ROCK server (warn-only; the user can always override). */
@Entity(tableName = "shared_spam")
data class SharedSpamEntity(
    @PrimaryKey val number: String,
    val score: Double,
    val reason: String,
    val count: Int,
    val updatedAt: Long,
)

/**
 * 1.4: a call the call assistant will make (or made) at a set time: "Ask my assistant to call", scheduled.
 * One row per person; rows saved together share [batchId]. [status] is a ScheduledCallStatus name.
 */
@Entity(tableName = "assistant_job", indices = [Index("dueAt"), Index("status"), Index("originKey")])
data class AssistantJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: String,
    val number: String,
    val name: String?,
    val purpose: String,
    val message: String,
    /** The purpose's own fields as JSON (so the form can be edited later). */
    val detailsJson: String,
    val replyNeeded: Boolean,
    val hindi: Boolean,
    val dueAt: Long,
    val status: String,
    /** Why it failed (a CallResult name), when it did. */
    val failure: String?,
    val attempts: Int,
    val placedAt: Long?,
    /** The assistant's note for this call, once it came back. */
    val noteId: String?,
    val reply: String?,
    val summary: String?,
    val reached: Boolean?,
    /** MANUAL, BIRTHDAY or ANNIVERSARY. */
    val origin: String,
    /** For wishes: "<lookupKey>|<kind>|<yyyy-MM-dd>", so a wish is never scheduled twice. */
    val originKey: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

/** 1.4: contacts the assistant wishes every year by itself (birthday and/or anniversary), no approval needed. */
@Entity(tableName = "auto_wish")
data class AutoWishEntity(
    @PrimaryKey val lookupKey: String,
    val name: String,
    val number: String,
    val birthday: Boolean,
    val anniversary: Boolean,
    val createdAt: Long,
)
