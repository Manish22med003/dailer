package com.gitdailer.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gitdailer.core.model.AccentColor
import com.gitdailer.core.model.AppearanceSettings
import com.gitdailer.core.model.BehaviourSettings
import com.gitdailer.core.model.HapticsLevel
import com.gitdailer.core.model.KeypadStyle
import com.gitdailer.core.model.ProtectionSettings
import com.gitdailer.core.model.SmartSettings
import com.gitdailer.core.model.FamilyUnknown
import com.gitdailer.core.model.ReplyGender
import com.gitdailer.core.model.ReplyLanguage
import com.gitdailer.core.model.ThemeMode
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Every setting the user can change, persisted locally with DataStore. */
@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {

    private val prefs: Flow<Preferences> = store.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val appearance: Flow<AppearanceSettings> = prefs.map { it.toAppearance() }.distinctUntilChanged()
    val behaviour: Flow<BehaviourSettings> = prefs.map { it.toBehaviour() }.distinctUntilChanged()
    val protection: Flow<ProtectionSettings> = prefs.map { it.toProtection() }.distinctUntilChanged()
    val smart: Flow<SmartSettings> = prefs.map { it.toSmart() }.distinctUntilChanged()
    val onboardingComplete: Flow<Boolean> = prefs.map { it[K.onboardingDone] ?: false }.distinctUntilChanged()

    /** When the free Pro year started (first app open); kept in backups, earliest value wins. */
    val proFreeYearStartedAt: Flow<Long?> = prefs.map { it[K.proStart] }.distinctUntilChanged()

    /** The single Pro check. Always true in 1.0.0 (no billing yet; see ProStatus.ENFORCED). */
    val isPro: Flow<Boolean> = prefs.map {
        com.gitdailer.core.common.ProStatus.isPro(it[K.proStart], System.currentTimeMillis(), purchased = it[K.assistantSub] ?: false)
    }.distinctUntilChanged()

    /** An active AI Assistant subscription includes Pro. Set from Play Billing. */
    suspend fun setAssistantSubscribed(active: Boolean) { store.edit { it[K.assistantSub] = active } }

    suspend fun startProFreeYear(now: Long) { store.edit { p ->
        com.gitdailer.core.common.ProStatus.earliest(p[K.proStart], now)?.let { p[K.proStart] = it }
    } }

    suspend fun appearanceNow(): AppearanceSettings = appearance.first()
    suspend fun behaviourNow(): BehaviourSettings = behaviour.first()
    suspend fun protectionNow(): ProtectionSettings = protection.first()
    suspend fun smartNow(): SmartSettings = smart.first()

    /**
     * Kove contract v3 `updated_at_ms`: when the user last changed family mode, the family number, what happens to
     * unknown callers or the family scam alert (0: never). Not part of backups.
     */
    val familyUpdatedAt: Flow<Long> = prefs.map { it[K.familyUpdatedAt] ?: 0L }.distinctUntilChanged()
    suspend fun familyUpdatedAtNow(): Long = familyUpdatedAt.first()

    /**
     * Kove's family row was changed after ours: take `enabled`, `family_number` and `scam_alert` (never
     * `unknown_callers`) and its time. Does nothing, and returns false, unless [updatedAtMs] is newer than ours.
     */
    suspend fun applyKoveFamily(enabled: Boolean, familyNumber: String?, scamAlert: Boolean, updatedAtMs: Long): Boolean {
        var applied = false
        store.edit { p ->
            if (updatedAtMs <= (p[K.familyUpdatedAt] ?: 0L)) return@edit
            val number = familyNumber.orEmpty()
            // The name we keep belongs to the old number.
            if (number.filter(Char::isDigit) != (p[K.familyNumber] ?: "").filter(Char::isDigit)) p[K.familyName] = ""
            p[K.familyMode] = enabled
            p[K.familyNumber] = number
            p[K.familyScamAlert] = scamAlert
            p[K.familyUpdatedAt] = updatedAtMs
            applied = true
        }
        return applied
    }

    suspend fun updateSmart(transform: (SmartSettings) -> SmartSettings) { store.edit { p ->
        val old = p.toSmart()
        val n = transform(old)
        if (n.familyMode != old.familyMode || n.familyUnknown != old.familyUnknown ||
            n.familyContactNumber != old.familyContactNumber || n.familyScamAlert != old.familyScamAlert
        ) p[K.familyUpdatedAt] = System.currentTimeMillis()
        p[K.scamShield] = n.scamShield
        p[K.whyCard] = n.whyCard
        p[K.busyReplies] = n.busyReplies
        p[K.autoDriving] = n.autoDriving
        p[K.autoSleeping] = n.autoSleeping
        p[K.sleepStart] = n.sleepStart
        p[K.sleepEnd] = n.sleepEnd
        p[K.familyMode] = n.familyMode
        p[K.familyUnknown] = n.familyUnknown.name
        p[K.familyNumber] = n.familyContactNumber
        p[K.familyName] = n.familyContactName
        p[K.familyScamAlert] = n.familyScamAlert
        p[K.shareSpam] = n.shareSpam
        p[K.sharedSpamDownload] = n.sharedSpamDownload
        p[K.webSync] = n.webSync
        p[K.replyLanguage] = n.replyLanguage.name
        p[K.replyGender] = n.replyGender.name
        p[K.shareWithKove] = n.shareWithKove
        p[K.shareWithDaysie] = n.shareWithDaysie
    } }

    suspend fun updateAppearance(transform: (AppearanceSettings) -> AppearanceSettings) { store.edit { p ->
        val n = transform(p.toAppearance())
        p[K.themeMode] = n.themeMode.name
        p[K.accent] = n.accent.name
        p[K.keypadStyle] = n.keypadStyle.name
        p[K.haptics] = n.haptics.name
        p[K.oneHanded] = n.oneHanded.name
        p[K.dtmf] = n.dtmfTones
        p[K.highContrast] = n.highContrast
        p[K.reducedMotion] = n.reducedMotion
        p[K.senior] = n.seniorMode
        p[K.glass] = n.glassEffects
    } }

    suspend fun updateBehaviour(transform: (BehaviourSettings) -> BehaviourSettings) { store.edit { p ->
        val n = transform(p.toBehaviour())
        p[K.rememberLastSim] = n.rememberLastSim
        p[K.roamingWarn] = n.roamingWarnings
        p[K.intlWarn] = n.internationalWarnings
        p[K.confirmCall] = n.confirmBeforeCalling
        p[K.dashboard] = n.showDashboard
        p[K.formatNumbers] = n.formatNumbers
        p[K.groupLog] = n.groupCallLog
        p[K.birthdays] = n.birthdayReminders
        p[K.missedDigest] = n.missedDigest
        p[K.appCalls] = n.appCalls
        p[K.slideToAnswer] = n.slideToAnswer
        p[K.appCallsOff] = n.appCallsOff
        p[K.appCallsAsked] = n.appCallsAsked
        p[K.privateLock] = n.privateLockScreen
        p[K.historyLock] = n.historyLock
        p[K.announce] = n.announceCallers
        p[K.announceHeadphones] = n.announceOnlyWithHeadphones
        p[K.voiceAnswer] = n.voiceAnswer
        p[K.proxSpeaker] = n.proximityAutoSpeaker
        p[K.preferBt] = n.preferBluetooth
        p[K.afterCallNotes] = n.afterCallNotes
        p[K.showSavedNumbers] = n.showSavedNumbers
        p[K.recentsShowNumbers] = n.recentsShowNumbers
        p[K.fullScreenPhotos] = n.fullScreenPhotos
        p[K.googleBackup] = n.googleBackup
        p[K.shareDiagnostics] = n.shareDiagnostics
        p[K.floatingCall] = n.floatingCall
    } }

    suspend fun updateProtection(transform: (ProtectionSettings) -> ProtectionSettings) { store.edit { p ->
        val n = transform(p.toProtection())
        p[K.protEnabled] = n.enabled
        p[K.silenceHidden] = n.silenceHidden
        p[K.silenceUnknown] = n.silenceUnknown
        p[K.warnVerif] = n.warnFailedVerification
        p[K.warnFirst] = n.warnFirstTimeCallers
        p[K.warnShort] = n.warnRepeatedShortCalls
        p[K.spamGuard] = n.spamGuard
        p[K.quietOn] = n.quietHoursEnabled
        p[K.repeatRing] = n.repeatCallersRing
        p[K.quietStart] = n.quietHoursStart
        p[K.quietEnd] = n.quietHoursEnd
    } }

    suspend fun setOnboardingComplete(done: Boolean) { store.edit { it[K.onboardingDone] = done } }

    /** Raw export of all settings for backups (key → string value). */
    suspend fun exportAll(): Map<String, String> = store.data.first().asMap().mapKeys { it.key.name }.mapValues { it.value.toString() }

    suspend fun importAll(values: Map<String, String>) { store.edit { p ->
        values.forEach { (k, v) -> applyRaw(p, k, v) }
    } }

    suspend fun clearAll() = store.edit { it.clear() }

    private fun applyRaw(p: MutablePreferences, key: String, value: String) {
        val bool = K.booleans.firstOrNull { it.name == key }
        val str = K.strings.firstOrNull { it.name == key }
        val int = K.ints.firstOrNull { it.name == key }
        when {
            key == K.proStart.name -> com.gitdailer.core.common.ProStatus.earliest(p[K.proStart], value.toLongOrNull())?.let { p[K.proStart] = it }
            // A string set is exported as "[a, b]".
            key == K.appCallsOff.name -> p[K.appCallsOff] = value.removeSurrounding("[", "]").split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            bool != null -> value.toBooleanStrictOrNull()?.let { p[bool] = it }
            str != null -> p[str] = value
            int != null -> value.toIntOrNull()?.let { p[int] = it }
        }
    }

    private object K {
        val themeMode = stringPreferencesKey("theme_mode")
        val accent = stringPreferencesKey("accent")
        val keypadStyle = stringPreferencesKey("keypad_style")
        val haptics = stringPreferencesKey("haptics")
        val oneHanded = stringPreferencesKey("one_handed")
        val dtmf = booleanPreferencesKey("dtmf")
        val highContrast = booleanPreferencesKey("high_contrast")
        val reducedMotion = booleanPreferencesKey("reduced_motion")
        val senior = booleanPreferencesKey("senior_mode")
        val glass = booleanPreferencesKey("glass")
        val rememberLastSim = booleanPreferencesKey("remember_last_sim")
        val roamingWarn = booleanPreferencesKey("roaming_warn")
        val intlWarn = booleanPreferencesKey("intl_warn")
        val confirmCall = booleanPreferencesKey("confirm_call")
        val dashboard = booleanPreferencesKey("dashboard")
        val formatNumbers = booleanPreferencesKey("format_numbers")
        val groupLog = booleanPreferencesKey("group_log")
        val birthdays = booleanPreferencesKey("birthdays")
        val missedDigest = booleanPreferencesKey("missed_digest")
        val appCalls = booleanPreferencesKey("app_calls")
        val slideToAnswer = booleanPreferencesKey("slide_to_answer")
        val appCallsOff = androidx.datastore.preferences.core.stringSetPreferencesKey("app_calls_off")
        val appCallsAsked = booleanPreferencesKey("app_calls_asked")
        val privateLock = booleanPreferencesKey("private_lock")
        val floatingCall = booleanPreferencesKey("floating_call")
        val historyLock = booleanPreferencesKey("history_lock")
        val announce = booleanPreferencesKey("announce_callers")
        val announceHeadphones = booleanPreferencesKey("announce_headphones")
        val voiceAnswer = booleanPreferencesKey("voice_answer")
        val proxSpeaker = booleanPreferencesKey("prox_speaker")
        val preferBt = booleanPreferencesKey("prefer_bt")
        val afterCallNotes = booleanPreferencesKey("after_call_notes")
        val showSavedNumbers = booleanPreferencesKey("show_saved_numbers")
        val recentsShowNumbers = booleanPreferencesKey("recents_show_numbers")
        val fullScreenPhotos = booleanPreferencesKey("full_screen_photos")
        val googleBackup = booleanPreferencesKey("google_backup")
        val shareDiagnostics = booleanPreferencesKey("share_diagnostics")
        val protEnabled = booleanPreferencesKey("prot_enabled")
        val silenceHidden = booleanPreferencesKey("silence_hidden")
        val silenceUnknown = booleanPreferencesKey("silence_unknown")
        val warnVerif = booleanPreferencesKey("warn_verif")
        val warnFirst = booleanPreferencesKey("warn_first")
        val warnShort = booleanPreferencesKey("warn_short")
        val spamGuard = booleanPreferencesKey("spam_guard")
        val quietOn = booleanPreferencesKey("quiet_on")
        val repeatRing = booleanPreferencesKey("repeat_callers_ring")
        val quietStart = intPreferencesKey("quiet_start")
        val quietEnd = intPreferencesKey("quiet_end")
        val scamShield = booleanPreferencesKey("scam_shield")
        val whyCard = booleanPreferencesKey("why_card")
        val busyReplies = booleanPreferencesKey("busy_replies")
        val autoDriving = booleanPreferencesKey("auto_driving")
        val autoSleeping = booleanPreferencesKey("auto_sleeping")
        val sleepStart = intPreferencesKey("sleep_start")
        val sleepEnd = intPreferencesKey("sleep_end")
        val familyMode = booleanPreferencesKey("family_mode")
        val familyUnknown = stringPreferencesKey("family_unknown")
        val familyNumber = stringPreferencesKey("family_number")
        val familyName = stringPreferencesKey("family_name")
        val familyScamAlert = booleanPreferencesKey("family_scam_alert")
        val familyUpdatedAt = longPreferencesKey("family_updated_at_ms")
        val shareWithKove = booleanPreferencesKey("share_with_kove")
        val shareWithDaysie = booleanPreferencesKey("share_with_daysie")
        val shareSpam = booleanPreferencesKey("share_spam")
        val sharedSpamDownload = booleanPreferencesKey("shared_spam_download")
        val webSync = booleanPreferencesKey("web_sync")
        val replyLanguage = stringPreferencesKey("reply_language")
        val replyGender = stringPreferencesKey("reply_gender")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val proStart = longPreferencesKey("pro_free_year_started_at")
        val assistantSub = booleanPreferencesKey("assistant_subscribed")

        val booleans = listOf(dtmf, highContrast, reducedMotion, senior, glass, rememberLastSim, roamingWarn, intlWarn,
            confirmCall, dashboard, formatNumbers, groupLog, birthdays, privateLock, floatingCall, proxSpeaker, preferBt, afterCallNotes, showSavedNumbers, recentsShowNumbers, shareDiagnostics, fullScreenPhotos, googleBackup, historyLock, announce, announceHeadphones, voiceAnswer, protEnabled,
            silenceHidden, silenceUnknown, warnVerif, warnFirst, warnShort, spamGuard, quietOn, repeatRing, onboardingDone,
            scamShield, whyCard, busyReplies, autoDriving, autoSleeping, familyMode, familyScamAlert, sharedSpamDownload,
            missedDigest, appCalls, slideToAnswer, appCallsAsked, shareWithKove, shareWithDaysie)
        val strings = listOf(themeMode, accent, keypadStyle, haptics, oneHanded, familyUnknown, familyNumber, familyName, replyLanguage, replyGender)
        val ints = listOf(quietStart, quietEnd, sleepStart, sleepEnd)
    }

    private fun Preferences.toAppearance(): AppearanceSettings {
        val d = AppearanceSettings()
        return AppearanceSettings(
            themeMode = enumOr(this[K.themeMode], d.themeMode),
            accent = enumOr(this[K.accent], d.accent),
            keypadStyle = enumOr(this[K.keypadStyle], d.keypadStyle),
            haptics = enumOr(this[K.haptics], d.haptics),
            oneHanded = enumOr(this[K.oneHanded], d.oneHanded),
            dtmfTones = this[K.dtmf] ?: d.dtmfTones,
            highContrast = this[K.highContrast] ?: d.highContrast,
            reducedMotion = this[K.reducedMotion] ?: d.reducedMotion,
            seniorMode = this[K.senior] ?: d.seniorMode,
            glassEffects = this[K.glass] ?: d.glassEffects,
        )
    }

    private fun Preferences.toBehaviour(): BehaviourSettings {
        val d = BehaviourSettings()
        return BehaviourSettings(
            rememberLastSim = this[K.rememberLastSim] ?: d.rememberLastSim,
            roamingWarnings = this[K.roamingWarn] ?: d.roamingWarnings,
            internationalWarnings = this[K.intlWarn] ?: d.internationalWarnings,
            confirmBeforeCalling = this[K.confirmCall] ?: d.confirmBeforeCalling,
            showDashboard = this[K.dashboard] ?: d.showDashboard,
            formatNumbers = this[K.formatNumbers] ?: d.formatNumbers,
            groupCallLog = this[K.groupLog] ?: d.groupCallLog,
            birthdayReminders = this[K.birthdays] ?: d.birthdayReminders,
            missedDigest = this[K.missedDigest] ?: d.missedDigest,
            appCalls = this[K.appCalls] ?: d.appCalls,
            slideToAnswer = this[K.slideToAnswer] ?: d.slideToAnswer,
            appCallsOff = this[K.appCallsOff] ?: d.appCallsOff,
            appCallsAsked = this[K.appCallsAsked] ?: d.appCallsAsked,
            privateLockScreen = this[K.privateLock] ?: d.privateLockScreen,
            historyLock = this[K.historyLock] ?: d.historyLock,
            announceCallers = this[K.announce] ?: d.announceCallers,
            announceOnlyWithHeadphones = this[K.announceHeadphones] ?: d.announceOnlyWithHeadphones,
            voiceAnswer = this[K.voiceAnswer] ?: d.voiceAnswer,
            proximityAutoSpeaker = this[K.proxSpeaker] ?: d.proximityAutoSpeaker,
            preferBluetooth = this[K.preferBt] ?: d.preferBluetooth,
            afterCallNotes = this[K.afterCallNotes] ?: d.afterCallNotes,
            showSavedNumbers = this[K.showSavedNumbers] ?: d.showSavedNumbers,
            recentsShowNumbers = this[K.recentsShowNumbers] ?: d.recentsShowNumbers,
            fullScreenPhotos = this[K.fullScreenPhotos] ?: d.fullScreenPhotos,
            googleBackup = this[K.googleBackup] ?: d.googleBackup,
            shareDiagnostics = this[K.shareDiagnostics] ?: d.shareDiagnostics,
            floatingCall = this[K.floatingCall] ?: d.floatingCall,
        )
    }

    private fun Preferences.toProtection(): ProtectionSettings {
        val d = ProtectionSettings()
        return ProtectionSettings(
            enabled = this[K.protEnabled] ?: d.enabled,
            silenceHidden = this[K.silenceHidden] ?: d.silenceHidden,
            silenceUnknown = this[K.silenceUnknown] ?: d.silenceUnknown,
            warnFailedVerification = this[K.warnVerif] ?: d.warnFailedVerification,
            warnFirstTimeCallers = this[K.warnFirst] ?: d.warnFirstTimeCallers,
            warnRepeatedShortCalls = this[K.warnShort] ?: d.warnRepeatedShortCalls,
            spamGuard = this[K.spamGuard] ?: d.spamGuard,
            quietHoursEnabled = this[K.quietOn] ?: d.quietHoursEnabled,
            repeatCallersRing = this[K.repeatRing] ?: d.repeatCallersRing,
            quietHoursStart = this[K.quietStart] ?: d.quietHoursStart,
            quietHoursEnd = this[K.quietEnd] ?: d.quietHoursEnd,
        )
    }

    private fun Preferences.toSmart(): SmartSettings {
        val d = SmartSettings()
        return SmartSettings(
            scamShield = this[K.scamShield] ?: d.scamShield,
            whyCard = this[K.whyCard] ?: d.whyCard,
            busyReplies = this[K.busyReplies] ?: d.busyReplies,
            autoDriving = this[K.autoDriving] ?: d.autoDriving,
            autoSleeping = this[K.autoSleeping] ?: d.autoSleeping,
            sleepStart = this[K.sleepStart] ?: d.sleepStart,
            sleepEnd = this[K.sleepEnd] ?: d.sleepEnd,
            familyMode = this[K.familyMode] ?: d.familyMode,
            familyUnknown = enumOr<FamilyUnknown>(this[K.familyUnknown], d.familyUnknown),
            familyContactNumber = this[K.familyNumber] ?: d.familyContactNumber,
            familyContactName = this[K.familyName] ?: d.familyContactName,
            familyScamAlert = this[K.familyScamAlert] ?: d.familyScamAlert,
            shareSpam = this[K.shareSpam] ?: d.shareSpam,
            sharedSpamDownload = this[K.sharedSpamDownload] ?: d.sharedSpamDownload,
            webSync = this[K.webSync] ?: d.webSync,
            replyLanguage = enumOr<ReplyLanguage>(this[K.replyLanguage], d.replyLanguage),
            replyGender = enumOr<ReplyGender>(this[K.replyGender], d.replyGender),
            shareWithKove = this[K.shareWithKove] ?: d.shareWithKove,
            shareWithDaysie = this[K.shareWithDaysie] ?: d.shareWithDaysie,
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
}

@Module
@InstallIn(SingletonComponent::class)
object PreferencesModule {
    @Provides @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> = context.settingsStore
}
