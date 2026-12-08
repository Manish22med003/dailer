package com.gitdailer.feature.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.data.local.SharedSpamEntity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** JSON for the 1.3 sync. Pure, so it is tested. */
object CloudSyncJson {
    const val CALLLOG_DAYS = 90L

    fun type(t: CallType) = when (t) {
        CallType.INCOMING, CallType.ANSWERED_EXTERNALLY -> "incoming"
        CallType.OUTGOING -> "outgoing"
        CallType.MISSED -> "missed"
        CallType.REJECTED -> "rejected"
        CallType.BLOCKED -> "blocked"
        CallType.VOICEMAIL -> "voicemail"
        CallType.UNKNOWN -> "other"
    }

    /** Hidden numbers are left out: nothing to call back. */
    fun calls(entries: List<CallLogEntry>): List<JSONObject> = entries.filter { it.number.isNotBlank() && it.number.any(Char::isDigit) }.map { e ->
        JSONObject().put("id", e.id.toString()).put("number", e.number).put("name", e.cachedName ?: JSONObject.NULL)
            .put("at", e.date).put("duration_s", e.durationSeconds).put("type", type(e.type))
    }

    data class SpamDelta(val now: String?, val items: List<SharedSpamEntity>, val removed: List<String>)

    fun spamDelta(body: String, receivedAt: Long): SpamDelta? = runCatching {
        val o = JSONObject(body)
        val items = o.optJSONArray("items") ?: JSONArray()
        val removed = o.optJSONArray("removed") ?: JSONArray()
        SpamDelta(
            o.optString("now").ifBlank { null },
            (0 until items.length()).mapNotNull { i ->
                val r = items.getJSONObject(i)
                val n = r.optString("number").takeIf { it.startsWith("+") && it.length in 9..16 } ?: return@mapNotNull null
                SharedSpamEntity(n, r.optDouble("score", 0.5).coerceIn(0.0, 1.0), r.optString("reason", "spam_marked"), r.optInt("count", 0), receivedAt)
            },
            (0 until removed.length()).map { removed.getString(it) },
        )
    }.getOrNull()
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CloudSyncEntryPoint {
    fun settings(): com.gitdailer.data.preferences.SettingsRepository
    fun sharedSpam(): com.gitdailer.data.local.SharedSpamRepository
    fun rules(): com.gitdailer.data.local.RulesRepository
    fun callLog(): com.gitdailer.data.calllog.CallLogRepository
    fun accounts(): com.gitdailer.core.common.AccountProvider
}

/**
 * Once a day: downloads the shared spam list (warn-only, on by default), and only when the user switched them on
 * and is signed in, uploads their spam reports and copies calls (last 90 days) and contacts to their web page.
 */
class CloudSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val e = EntryPointAccessors.fromApplication(applicationContext, CloudSyncEntryPoint::class.java)
        val smart = e.settings().smartNow()
        val prefs = applicationContext.getSharedPreferences("cloud_sync", Context.MODE_PRIVATE)
        if (smart.sharedSpamDownload) runCatching {
            val body = AssistantClient.spamList(prefs.getString("spam_since", null)) ?: return@runCatching
            val d = CloudSyncJson.spamDelta(body, System.currentTimeMillis()) ?: return@runCatching
            e.sharedSpam().apply(d.items, d.removed)
            d.now?.let { prefs.edit().putString("spam_since", it).apply() }
        }
        val token = runCatching { e.accounts().idToken() }.getOrNull()
        if (token != null) {
            runCatching {
                if (smart.shareSpam) {
                    val reports = e.rules().reportsNow().takeLast(200).map { JSONObject().put("number", it.number).put("reason", "spam_marked") }
                    if (reports.isNotEmpty()) AssistantClient.put(token, "spam/reports", JSONObject().put("reports", JSONArray(reports)))
                    prefs.edit().putBoolean("spam_shared", true).apply()
                } else if (prefs.getBoolean("spam_shared", false)) {
                    if (AssistantClient.delete(token, "spam/reports")) prefs.edit().putBoolean("spam_shared", false).apply()
                }
            }
            runCatching {
                if (smart.webSync) {
                    val calls = CloudSyncJson.calls(e.callLog().since(System.currentTimeMillis() - CloudSyncJson.CALLLOG_DAYS * 86_400_000L, 5000))
                    calls.chunked(500).forEach { AssistantClient.put(token, "calllog", JSONObject().put("calls", JSONArray(it))) }
                    readContacts()?.let { AssistantClient.put(token, "contacts", JSONObject().put("contacts", JSONArray(it))) }
                    prefs.edit().putBoolean("web_synced", true).apply()
                } else if (prefs.getBoolean("web_synced", false)) {
                    if (AssistantClient.delete(token, "calllog")) prefs.edit().putBoolean("web_synced", false).apply()
                }
            }
        }
        return Result.success()
    }

    /** Names and numbers only. Null without the contacts permission. */
    private fun readContacts(): List<JSONObject>? {
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val by = LinkedHashMap<String, Pair<String, MutableList<String>>>()
        applicationContext.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext() && by.size < 5000) {
                val key = c.getString(0) ?: continue
                val number = c.getString(2)?.trim().orEmpty().ifBlank { continue }
                val entry = by.getOrPut(key) { (c.getString(1) ?: "") to mutableListOf() }
                if (entry.second.none { it.filter(Char::isDigit).takeLast(10) == number.filter(Char::isDigit).takeLast(10) }) entry.second += number
            }
        }
        return by.map { (k, v) -> JSONObject().put("id", k.take(64)).put("name", v.first).put("numbers", JSONArray(v.second.take(10))) }
    }

    companion object {
        private const val NAME = "cloud-sync-daily"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<CloudSyncWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        /** After a switch changes: run once soon (uploads, or deletes from the server when turned off). */
        fun runSoon(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork("cloud-sync-now", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<CloudSyncWorker>().setInitialDelay(5, TimeUnit.SECONDS).build())
        }
    }
}
