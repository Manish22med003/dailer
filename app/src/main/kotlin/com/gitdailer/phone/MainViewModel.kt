package com.gitdailer.phone

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.common.AppPermission
import com.gitdailer.core.common.DialerRole
import com.gitdailer.core.model.AppearanceSettings
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.telecom.CallController
import com.gitdailer.telecom.core.CallsState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val role: DialerRole,
    calls: CallController,
    val sources: com.gitdailer.data.sim.CallSourceResolver,
    private val archive: com.gitdailer.data.calllog.stats.CallArchiveRepository,
    private val accounts: com.gitdailer.core.common.AccountProvider,
    private val aiDownloader: com.gitdailer.core.ai.ModelDownloader,
    private val ai: com.gitdailer.core.ai.OnDeviceAi,
) : ViewModel() {
    /** Null until DataStore has loaded, so the first frame never flashes the wrong screen. */
    val appearance: StateFlow<AppearanceSettings?> = settings.appearance
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val onboardingDone: StateFlow<Boolean?> = settings.onboardingComplete
        .map<Boolean, Boolean?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val calls: StateFlow<CallsState> = calls.state
    val historyLock: StateFlow<Boolean> = settings.behaviour.map { it.historyLock }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Pro features (stats, calling cards, minutes, AI, Drive): always on in 1.0.0, free year from first open. */
    val isPro: StateFlow<Boolean> = settings.isPro.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    init { viewModelScope.launch { settings.startProFreeYear(System.currentTimeMillis()) } }

    private val _roleHeld = MutableStateFlow(role.isHeld())
    val roleHeld: StateFlow<Boolean> = _roleHeld.asStateFlow()
    fun refreshRole() { _roleHeld.value = role.isHeld() }

    /** Keeps the private statistics archive current; called whenever the app comes to the foreground. */
    fun syncArchive() { viewModelScope.launch { runCatching { archive.sync() } } }
    fun roleAvailable() = role.isAvailable()
    fun roleRequestIntent() = role.requestIntent()

    /** Call log is only asked for once Git Dailer is the default phone app (Play policy). */
    fun corePermissions(): List<String> = AppPermission.requestable(AppPermission.core, role.isHeld())
    fun allPermissions(): List<String> = AppPermission.requestable(AppPermission.all, role.isHeld())

    /** Show the one-time "calls from other apps" screen: feature on, never answered, access not granted yet. */
    val askAppCalls: StateFlow<Boolean> = settings.behaviour.map { it.appCalls && !it.appCallsAsked }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun answeredAppCalls() = viewModelScope.launch { settings.updateBehaviour { it.copy(appCallsAsked = true) } }

    fun finishOnboarding() = viewModelScope.launch { settings.setOnboardingComplete(true) }

    // ---- 1.4 guided setup: Google sign-in and the on-device AI download, both optional.
    val account: StateFlow<com.gitdailer.core.common.SignedInAccount?> get() = accounts.account
    /** Sign-in needed before the AI download (owner's build flag); calling never needs it. */
    fun aiNeedsSignIn(): Boolean = accounts.signInRequired && accounts.account.value == null
    /** [done] gets null on success, the failure otherwise. */
    fun signIn(activity: android.app.Activity, done: (com.gitdailer.core.common.SignInResult) -> Unit) = viewModelScope.launch {
        done(runCatching { accounts.signIn(activity) }.getOrElse { com.gitdailer.core.common.SignInResult.Failed(it.message) })
    }
    val aiDownload: StateFlow<com.gitdailer.core.ai.ModelDownloadState> get() = aiDownloader.state
    fun aiInstalled(): Boolean = runCatching { aiDownloader.installed() || ai.localModelInstalled() }.getOrDefault(false)
    fun resumeAiDownload() = runCatching { aiDownloader.resume() }
    fun startAiDownload() = runCatching { aiDownloader.start() }
}
