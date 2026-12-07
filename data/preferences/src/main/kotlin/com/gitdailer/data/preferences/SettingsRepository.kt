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
        p[K.fullScreenPhotos] = n.fullScreenPhotos
        p[K.googleBackup] = n.googleBackup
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
        val fullScreenPhotos = booleanPreferencesKey("full_screen_photos")
        val googleBackup = booleanPreferencesKey("google_backup")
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
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val proStart = longPreferencesKey("pro_free_year_started_at")
        val assistantSub = booleanPreferencesKey("assistant_subscribed")

        val booleans = listOf(dtmf, highContrast, reducedMotion, senior, glass, rememberLastSim, roamingWarn, intlWarn,
            confirmCall, dashboard, formatNumbers, groupLog, birthdays, privateLock, floatingCall, proxSpeaker, preferBt, afterCallNotes, showSavedNumbers, fullScreenPhotos, googleBackup, historyLock, announce, announceHeadphones, voiceAnswer, protEnabled,
            silenceHidden, silenceUnknown, warnVerif, warnFirst, warnShort, spamGuard, quietOn, repeatRing, onboardingDone)
        val strings = listOf(themeMode, accent, keypadStyle, haptics, oneHanded)
        val ints = listOf(quietStart, quietEnd)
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
            fullScreenPhotos = this[K.fullScreenPhotos] ?: d.fullScreenPhotos,
            googleBackup = this[K.googleBackup] ?: d.googleBackup,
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

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
}

@Module
@InstallIn(SingletonComponent::class)
object PreferencesModule {
    @Provides @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> = context.settingsStore
}
