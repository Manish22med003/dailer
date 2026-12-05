package com.gitdailer.data.memory

import android.content.Context
import android.content.SharedPreferences
import com.gitdailer.domain.memory.RetentionMode
import com.gitdailer.domain.memory.RetentionRule
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Conversation Memory preferences. Nothing sensitive is stored here; it lives in no-backup storage anyway. */
data class MemoryPrefs(
    val consentAccepted: Boolean,
    val lockEnabled: Boolean,
    val retention: RetentionRule,
    val detailedSummaries: Boolean,
    val useAi: Boolean,
    /** BCP-47 tag for the recogniser, or null for the phone's language. */
    val language: String?,
    val recorderFolder: String?,
    val recorderFolderLastScan: Long,
    val autoProcess: Boolean,
    /** Which speech-to-text engine transcribes conversations. */
    val engine: AsrEngine = AsrEngine.AUTO,
    /** Personal call recording builds: record every answered call automatically. */
    val autoRecordCalls: Boolean = false,
)

enum class AsrEngine {
    /** The phone's on-device recogniser where it has the language, otherwise a downloaded offline model. */
    AUTO,
    /** Only the phone's recogniser (Android 13+). */
    PHONE,
    /** Only Git Dailer's downloaded offline models. */
    OFFLINE,
}

@Singleton
class MemorySettings @Inject constructor(@ApplicationContext context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("memory_settings", Context.MODE_PRIVATE)

    fun get(): MemoryPrefs = MemoryPrefs(
        consentAccepted = prefs.getBoolean(CONSENT, false),
        lockEnabled = prefs.getBoolean(LOCK, false),
        retention = RetentionRule(
            runCatching { RetentionMode.valueOf(prefs.getString(RET_MODE, null) ?: "") }.getOrDefault(RetentionMode.KEEP_ALL),
            prefs.getInt(RET_DAYS, 0),
        ),
        detailedSummaries = prefs.getBoolean(DETAILED, false),
        useAi = prefs.getBoolean(USE_AI, true),
        language = prefs.getString(LANGUAGE, null),
        recorderFolder = prefs.getString(FOLDER, null),
        recorderFolderLastScan = prefs.getLong(FOLDER_SCAN, 0L),
        autoProcess = prefs.getBoolean(AUTO, true),
        autoRecordCalls = prefs.getBoolean(AUTO_REC, false),
        engine = runCatching { AsrEngine.valueOf(prefs.getString(ENGINE, null) ?: "") }.getOrDefault(AsrEngine.AUTO),
    )

    val flow: Flow<MemoryPrefs> = callbackFlow {
        trySend(get())
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(get()) }
        prefs.registerOnSharedPreferenceChangeListener(l)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(l) }
    }

    fun setConsent(on: Boolean) = prefs.edit().putBoolean(CONSENT, on).apply()
    fun setLock(on: Boolean) = prefs.edit().putBoolean(LOCK, on).apply()
    fun setRetention(r: RetentionRule) = prefs.edit().putString(RET_MODE, r.mode.name).putInt(RET_DAYS, r.afterDays).apply()
    fun setDetailed(on: Boolean) = prefs.edit().putBoolean(DETAILED, on).apply()
    fun setUseAi(on: Boolean) = prefs.edit().putBoolean(USE_AI, on).apply()
    fun setLanguage(tag: String?) = prefs.edit().putString(LANGUAGE, tag).apply()
    fun setRecorderFolder(uri: String?) = prefs.edit().putString(FOLDER, uri).putLong(FOLDER_SCAN, System.currentTimeMillis()).apply()
    fun setFolderScanned(at: Long) = prefs.edit().putLong(FOLDER_SCAN, at).apply()
    fun setAutoProcess(on: Boolean) = prefs.edit().putBoolean(AUTO, on).apply()
    fun setAutoRecordCalls(on: Boolean) = prefs.edit().putBoolean(AUTO_REC, on).apply()
    fun setEngine(e: AsrEngine) = prefs.edit().putString(ENGINE, e.name).apply()
    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val CONSENT = "consent"; const val LOCK = "lock"; const val RET_MODE = "ret_mode"; const val RET_DAYS = "ret_days"
        const val DETAILED = "detailed"; const val USE_AI = "use_ai"; const val LANGUAGE = "language"; const val FOLDER = "folder"
        const val FOLDER_SCAN = "folder_scan"; const val AUTO = "auto"; const val ENGINE = "engine"; const val AUTO_REC = "auto_record_calls"
    }
}
