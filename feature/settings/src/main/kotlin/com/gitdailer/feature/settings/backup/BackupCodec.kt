package com.gitdailer.feature.settings.backup

import com.gitdailer.core.model.BlockRule
import com.gitdailer.core.model.ContactNote
import com.gitdailer.core.model.Reminder
import com.gitdailer.core.model.ReminderKind
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.model.RuleMatch
import com.gitdailer.core.model.SimPreference
import com.gitdailer.core.model.SimPreferenceScope
import com.gitdailer.core.model.SpamReport
import org.json.JSONArray
import org.json.JSONObject

/** Everything Git Dailer stores itself. Contacts and call history belong to the system and are not included. */
data class BackupData(
    val appVersion: String,
    val createdAt: Long,
    val settings: Map<String, String> = emptyMap(),
    val simPreferences: List<SimPreference> = emptyList(),
    val favouriteOrder: List<String> = emptyList(),
    val notes: List<ContactNote> = emptyList(),
    val rules: List<BlockRule> = emptyList(),
    val reports: List<SpamReport> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    val quickResponses: List<String> = emptyList(),
)

class BackupFormatException(msg: String) : Exception(msg)

/**
 * Versioned JSON. Readers accept every older [FORMAT_VERSION]; unknown fields are ignored so a
 * newer app's backup still restores what this version understands.
 */
object BackupCodec {
    const val FORMAT_VERSION = 1
    const val MAGIC = "gitdailer-backup"

    fun encode(d: BackupData): String = JSONObject().apply {
        put("format", MAGIC)
        put("formatVersion", FORMAT_VERSION)
        put("appVersion", d.appVersion)
        put("createdAt", d.createdAt)
        put("settings", JSONObject().apply { d.settings.forEach { (k, v) -> put(k, v) } })
        put("simPreferences", JSONArray(d.simPreferences.map { JSONObject().put("scope", it.scope.name).put("target", it.target).put("simKey", it.simKey) }))
        put("favouriteOrder", JSONArray(d.favouriteOrder))
        put("notes", JSONArray(d.notes.map { JSONObject().put("lookupKey", it.lookupKey).put("text", it.text).put("createdAt", it.createdAt).put("updatedAt", it.updatedAt) }))
        put("rules", JSONArray(d.rules.map { r ->
            JSONObject().put("match", r.match.name).put("pattern", r.pattern).put("action", r.action.name).put("enabled", r.enabled)
                .put("startMinute", r.startMinute ?: JSONObject.NULL).put("endMinute", r.endMinute ?: JSONObject.NULL)
                .put("label", r.label ?: JSONObject.NULL).put("createdAt", r.createdAt)
        }))
        put("reports", JSONArray(d.reports.map { JSONObject().put("number", it.number).put("reportedAt", it.reportedAt) }))
        put("reminders", JSONArray(d.reminders.map { r ->
            JSONObject().put("kind", r.kind.name).put("number", r.number ?: JSONObject.NULL).put("lookupKey", r.lookupKey ?: JSONObject.NULL)
                .put("displayName", r.displayName ?: JSONObject.NULL).put("note", r.note ?: JSONObject.NULL).put("dueAt", r.dueAt)
                .put("done", r.done).put("createdAt", r.createdAt)
        }))
        put("quickResponses", JSONArray(d.quickResponses))
    }.toString(2)

    fun decode(text: String): BackupData {
        val o = try { JSONObject(text) } catch (e: Exception) { throw BackupFormatException("not json") }
        if (o.optString("format") != MAGIC) throw BackupFormatException("not a Git Dailer backup")
        val version = o.optInt("formatVersion", -1)
        if (version < 1 || version > FORMAT_VERSION) throw BackupFormatException("unsupported version $version")
        return BackupData(
            appVersion = o.optString("appVersion"),
            createdAt = o.optLong("createdAt"),
            settings = o.optJSONObject("settings")?.let { s -> s.keys().asSequence().associateWith { s.optString(it) } }.orEmpty(),
            simPreferences = o.array("simPreferences").mapNotNull { j ->
                val scope = SimPreferenceScope.entries.firstOrNull { it.name == j.optString("scope") } ?: return@mapNotNull null
                SimPreference(scope, j.optString("target"), j.optString("simKey"))
            },
            favouriteOrder = o.optJSONArray("favouriteOrder")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
            notes = o.array("notes").map { j -> ContactNote(0, j.optString("lookupKey"), j.optString("text"), j.optLong("createdAt"), j.optLong("updatedAt")) }
                .filter { it.lookupKey.isNotBlank() && it.text.isNotBlank() },
            rules = o.array("rules").mapNotNull { j ->
                val m = RuleMatch.entries.firstOrNull { it.name == j.optString("match") } ?: return@mapNotNull null
                val a = RuleAction.entries.firstOrNull { it.name == j.optString("action") } ?: return@mapNotNull null
                BlockRule(0, m, j.optString("pattern"), a, j.optBoolean("enabled", true), j.intOrNull("startMinute"), j.intOrNull("endMinute"),
                    j.stringOrNull("label"), j.optLong("createdAt"))
            },
            reports = o.array("reports").map { SpamReport(it.optString("number"), it.optLong("reportedAt")) }.filter { it.number.isNotBlank() },
            reminders = o.array("reminders").map { j ->
                Reminder(0, ReminderKind.entries.firstOrNull { it.name == j.optString("kind") } ?: ReminderKind.CALLBACK,
                    j.stringOrNull("number"), j.stringOrNull("lookupKey"), j.stringOrNull("displayName"), j.stringOrNull("note"),
                    j.optLong("dueAt"), j.optBoolean("done"), j.optLong("createdAt"))
            },
            quickResponses = o.optJSONArray("quickResponses")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().filter { it.isNotBlank() },
        )
    }

    private fun JSONObject.array(name: String): List<JSONObject> =
        optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
    private fun JSONObject.intOrNull(name: String): Int? = if (isNull(name) || !has(name)) null else optInt(name)
    private fun JSONObject.stringOrNull(name: String): String? = if (isNull(name) || !has(name)) null else optString(name)
}
