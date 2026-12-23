package com.gitdailer.core.ui

import android.Manifest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.model.PlaceCallResult
import com.gitdailer.core.model.SimAccount
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.local.WarningsRepository
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.data.sim.SimRepository
import com.gitdailer.telecom.CallPlacer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

data class CallRequest(
    val number: String,
    val contactLookupKey: String? = null,
    val simKey: String? = null,
    val rememberForContact: Boolean = false,
    val rememberForNumber: Boolean = false,
    val skipWarnings: Boolean = false,
)

sealed interface CallPrompt {
    data class ChooseSim(val request: CallRequest, val accounts: List<SimAccount>, val suggested: SimAccount?, val suggestionIsCountry: Boolean) : CallPrompt
    data class Warning(
        val request: CallRequest, val kind: Kind, val simLabel: String, val country: String?,
        /** The other person's local time, e.g. "2:15 AM", when it can be known. */
        val theirTime: String? = null,
    ) : CallPrompt {
        enum class Kind { ROAMING, INTERNATIONAL, LATE_NIGHT }
    }
    data object NeedsPermission : CallPrompt
    data class Error(val kind: ErrorKind) : CallPrompt
    enum class ErrorKind { NO_ACCOUNT, FAILED }
}

/** Shared outgoing-call flow: permission → SIM choice → warnings → place. */
@HiltViewModel
class CallRequestViewModel @Inject constructor(
    private val placer: CallPlacer,
    private val sims: SimRepository,
    private val settings: SettingsRepository,
    private val warnings: WarningsRepository,
    private val simPrefs: com.gitdailer.data.local.SimPreferenceRepository,
    private val numbers: PhoneNumbers,
) : ViewModel() {
    private val _prompt = MutableStateFlow<CallPrompt?>(null)
    val prompt: StateFlow<CallPrompt?> = _prompt.asStateFlow()
    private var pendingAfterPermission: CallRequest? = null
    /** Told once the call in progress is really placed; dropped when the flow is dismissed or fails. */
    private var onPlaced: (() -> Unit)? = null

    val callPermission = Manifest.permission.CALL_PHONE

    /** Starts the flow. [onPlaced] runs once if the call is placed, also after a permission, SIM or warning step. */
    fun call(request: CallRequest, onPlaced: (() -> Unit)? = null) {
        if (request.number.isBlank()) return
        this.onPlaced = onPlaced
        resume(request)
    }

    /** Continues the same call after a prompt, keeping its [onPlaced]. */
    private fun resume(request: CallRequest) {
        viewModelScope.launch { proceed(request) }
    }

    fun dismiss() { _prompt.value = null; pendingAfterPermission = null; onPlaced = null }

    fun onPermissionResult(granted: Boolean) {
        val r = pendingAfterPermission
        pendingAfterPermission = null
        _prompt.value = null
        if (granted && r != null) resume(r) else onPlaced = null
    }

    fun chooseSim(request: CallRequest, sim: SimAccount, rememberForContact: Boolean, rememberForNumber: Boolean) {
        _prompt.value = null
        resume(request.copy(simKey = sim.key, rememberForContact = rememberForContact, rememberForNumber = rememberForNumber))
    }

    fun confirmWarning(w: CallPrompt.Warning, dontWarnAgain: Boolean) {
        _prompt.value = null
        viewModelScope.launch {
            if (dontWarnAgain) warnings.dismiss(key(w.request.number), w.kind.name)
            proceed(w.request.copy(skipWarnings = true))
        }
    }

    private suspend fun proceed(request: CallRequest) {
        var r = request
        if (!placer.isEmergency(r.number) && !r.skipWarnings) {
            // Resolve the SIM first so warnings apply to the SIM that will actually be used.
            when (val d = placer.resolveSim(r.number, r.simKey, r.contactLookupKey)) {
                is com.gitdailer.telecom.core.SimResolver.Decision.Use -> {
                    r = r.copy(simKey = d.account.key)
                    warningFor(r)?.let { _prompt.value = it; return }
                }
                is com.gitdailer.telecom.core.SimResolver.Decision.Ask -> {
                    val region = numbers.regionOf(r.number, sims.regionIso(null))
                    _prompt.value = CallPrompt.ChooseSim(r, d.accounts, d.suggested,
                        suggestionIsCountry = d.reason?.code == com.gitdailer.core.model.ReasonCode.SAME_COUNTRY_SIM && region != null)
                    return
                }
                else -> Unit
            }
        }
        when (val result = placer.place(r.number, r.simKey, r.contactLookupKey, rememberChoice = r.rememberForNumber)) {
            PlaceCallResult.Placed -> {
                if (r.rememberForContact && r.contactLookupKey != null && r.simKey != null) simPrefs.setForContact(r.contactLookupKey, r.simKey)
                _prompt.value = null
                val placed = onPlaced
                onPlaced = null
                placed?.invoke()
            }
            PlaceCallResult.PermissionRequired -> { pendingAfterPermission = r; _prompt.value = CallPrompt.NeedsPermission }
            PlaceCallResult.NotDefaultDialer -> _prompt.value = CallPrompt.Error(CallPrompt.ErrorKind.FAILED)
            PlaceCallResult.NoCallCapableAccount -> _prompt.value = CallPrompt.Error(CallPrompt.ErrorKind.NO_ACCOUNT)
            is PlaceCallResult.SimSelectionRequired -> {
                val region = numbers.regionOf(r.number, sims.regionIso(null))
                _prompt.value = CallPrompt.ChooseSim(r, result.accounts, result.suggested,
                    suggestionIsCountry = result.suggested?.countryIso?.equals(region, true) == true && result.accounts.count { it.countryIso.equals(region, true) } == 1)
            }
            is PlaceCallResult.Failed -> _prompt.value = CallPrompt.Error(CallPrompt.ErrorKind.FAILED)
        }
    }

    private suspend fun warningFor(r: CallRequest): CallPrompt.Warning? {
        val b = settings.behaviourNow()
        val sim = sims.accountForKey(r.simKey) ?: return null
        val k = key(r.number)
        if (b.roamingWarnings && sim.isRoaming && !warnings.isDismissed(k, CallPrompt.Warning.Kind.ROAMING.name)) {
            return CallPrompt.Warning(r, CallPrompt.Warning.Kind.ROAMING, sim.label, null)
        }
        val simRegion = sim.countryIso ?: sims.regionIso(sim.key)
        if (b.internationalWarnings && numbers.isInternational(r.number, simRegion)) {
            val region = numbers.regionOf(r.number, simRegion)
            val country = region?.let { Locale("", it).displayCountry }?.takeIf { it.isNotBlank() }
            val theirs = numbers.localTime(r.number, simRegion)
            val theirTime = theirs?.let { java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT).format(it).replace('\u202F', ' ') }
            if (!warnings.isDismissed(k, CallPrompt.Warning.Kind.INTERNATIONAL.name)) {
                return CallPrompt.Warning(r, CallPrompt.Warning.Kind.INTERNATIONAL, sim.label, country, theirTime)
            }
            // Even after "don't warn again", still flag waking someone up (10 PM – 7 AM their time).
            if (theirs != null && (theirs.hour >= 22 || theirs.hour < 7)) {
                return CallPrompt.Warning(r, CallPrompt.Warning.Kind.LATE_NIGHT, sim.label, country, theirTime)
            }
        }
        return null
    }

    fun formatNumber(n: String): String = numbers.format(n, sims.regionIso(null))

    private fun key(n: String) = n.filter { it.isDigit() }.takeLast(9)
}
