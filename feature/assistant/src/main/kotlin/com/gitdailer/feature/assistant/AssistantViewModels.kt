package com.gitdailer.feature.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.model.SimAccount
import com.gitdailer.data.sim.SimRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Dials an operator code (or a number) through one SIM. Returns false if the phone refused. */
// CALL_PHONE is declared in the app manifest and checked on the first line.
@android.annotation.SuppressLint("MissingPermission")
internal fun placeThrough(context: Context, sims: SimRepository, simKey: String?, number: String): Boolean {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return false
    val extras = Bundle().apply { simKey?.let(sims::handleFor)?.let { putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it) } }
    return runCatching {
        context.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", number, null), extras); true
    }.onFailure { AppLog.w("assistant dial failed", it) }.getOrDefault(false)
}

/** A forwarding change waiting for the user to say whether the operator confirmed it. */
data class PendingChange(val simKey: String, val type: ForwardType, val on: Boolean)

@HiltViewModel
class CallAssistantViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: AssistantRepository,
    private val sims: SimRepository,
) : ViewModel() {
    val settings: StateFlow<AssistantSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AssistantSettings())
    val simList: StateFlow<List<SimAccount>> = sims.accounts
    val config: StateFlow<AssistantConfig?> = repo.config

    init {
        viewModelScope.launch { repo.loadConfig() }; AssistantPush.register(repo, viewModelScope)
        viewModelScope.launch { runCatching { repo.applyCalendar() } }
    }

    fun hasCalendarPermission() = repo.hasCalendarPermission()
    fun setFollowCalendar(on: Boolean) = viewModelScope.launch { repo.setFollowCalendar(on) }

    fun setTransfer(urgent: Boolean? = null, vip: Boolean? = null) = viewModelScope.launch { repo.setTransfer(urgent, vip) }

    fun setRoute(r: AssistantRepository.Route, on: Boolean) = viewModelScope.launch { repo.setRoute(r, on) }
    fun setAutoSave(on: Boolean) = viewModelScope.launch { repo.setAutoSave(on) }

    /** True while the switch's run is going: the switch is shown busy and more taps are ignored. */
    val switching: StateFlow<Boolean> = repo.switching

    fun setEnabled(on: Boolean) {
        if (_oneTap.value?.done == false) return // codes are being dialled by a one-tap run
        if (!repo.switching.compareAndSet(false, true)) return // already running; a second tap must not start a second run
        // NonCancellable: leaving the page must not stop the run half-way (some forwards cleared, the switch still on).
        viewModelScope.launch(NonCancellable) {
            try {
                if (!on) {
                    // Clear the three conditional forwards on every SIM (never ##002#), one at a time.
                    val keys = simList.value.map { it.key }.ifEmpty { listOf<String?>(null) }
                    keys.forEach { k -> ForwardType.entries.forEach { t -> placeThrough(context, sims, k, AssistantCodes.off(t)); delay(4_000) } }
                }
                repo.setEnabled(on)
                AssistantSyncWorker.schedule(context, on)
            } finally {
                repo.switching.value = false
            }
        }
    }

    fun saveNumber(input: String): Boolean {
        val n = AssistantCodes.normalise(input) ?: return false
        viewModelScope.launch { repo.setNumber(n) }
        return true
    }

    /** Dials the code; the caller then asks the user whether the operator confirmed it. */
    fun requestChange(simKey: String, type: ForwardType, on: Boolean): PendingChange? {
        val code = if (on) settings.value.number.takeIf { AssistantCodes.normalise(it) != null }?.let { AssistantCodes.on(type, it) } ?: return null
            else AssistantCodes.off(type)
        return if (placeThrough(context, sims, simKey, code)) PendingChange(simKey, type, on) else null
    }

    fun confirm(change: PendingChange) = viewModelScope.launch { repo.setConfirmed(change.simKey, change.type, change.on) }

    fun checkStatus(simKey: String, type: ForwardType) { placeThrough(context, sims, simKey, AssistantCodes.status(type)) }

    /** Saves the user's details. False when the name is missing (the screen shows a hint). */
    /** [statusChosen]: the user picked "Right now I'm..." themselves (the smart replies then use it, even the default). */
    fun saveProfile(profile: AssistantProfile, statusChosen: Boolean = false, onDone: (Boolean) -> Unit) =
        viewModelScope.launch { onDone(repo.saveProfile(profile, statusChosen)) }

    /** Progress of a one-tap run: step (1-based) of total, on or off; null when idle. */
    data class OneTap(val simKey: String, val on: Boolean, val step: Int, val total: Int, val failed: Boolean = false, val done: Boolean = false)

    private val _oneTap = kotlinx.coroutines.flow.MutableStateFlow<OneTap?>(null)
    val oneTap: StateFlow<OneTap?> = _oneTap

    /**
     * "Turn on / off my assistant": dials the three operator codes on [simKey] one after another, so the user never
     * sees a code. The operator's replies appear on screen; at the end the user confirms once ([confirmOneTap]).
     * Returns false at once when turning on without a valid number.
     */
    fun runOneTap(simKey: String, on: Boolean): Boolean {
        if (_oneTap.value?.done == false) return true // already running; ignore double taps
        val codes = if (on) settings.value.number.takeIf { AssistantCodes.normalise(it) != null }?.let(AssistantCodes::allOn) ?: return false
            else AssistantCodes.allOff()
        viewModelScope.launch {
            codes.forEachIndexed { i, code ->
                _oneTap.value = OneTap(simKey, on, i + 1, codes.size)
                if (!placeThrough(context, sims, simKey, code)) { _oneTap.value = OneTap(simKey, on, i + 1, codes.size, failed = true, done = true); return@launch }
                delay(ONE_TAP_GAP_MS)
            }
            _oneTap.value = OneTap(simKey, on, codes.size, codes.size, done = true)
        }
        return true
    }

    /** The user says the operator accepted every step (true) or not (false). */
    fun confirmOneTap(accepted: Boolean) = viewModelScope.launch {
        val run = _oneTap.value ?: return@launch
        if (accepted && !run.failed) repo.setAllConfirmed(run.simKey, run.on)
        _oneTap.value = null
    }

    // ---- Guided setup ----
    val setupDone: StateFlow<Boolean?> = repo.setupDone.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _numbers = kotlinx.coroutines.flow.MutableStateFlow<List<String>?>(null)
    /** Free numbers offered by the server; null while loading or when none are offered. */
    val numbers: StateFlow<List<String>?> = _numbers
    private val _numbersLoaded = kotlinx.coroutines.flow.MutableStateFlow(false)
    val numbersLoaded: StateFlow<Boolean> = _numbersLoaded

    fun loadNumbers() = viewModelScope.launch {
        _numbersLoaded.value = false
        _numbers.value = repo.availableNumbers()
        _numbersLoaded.value = true
    }

    /** Picks a number: from the server list it is reserved there first; a typed one is just remembered. */
    fun chooseNumber(number: String, fromList: Boolean, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        val n = AssistantCodes.normalise(number) ?: return@launch onDone(false)
        onDone(if (fromList) repo.claimNumber(n) else { repo.setNumber(n); true })
    }

    /** Turns the feature on and dials only the chosen forwards on [simKey]; progress is in [oneTap]. */
    fun startAssistant(simKey: String, types: Set<ForwardType>) = viewModelScope.launch {
        repo.setEnabled(true)
        AssistantSyncWorker.schedule(context, true)
        val number = settings.value.number.takeIf { AssistantCodes.normalise(it) != null } ?: repo.settings.first().number
        val codes = AssistantCodes.normalise(number)?.let { AssistantCodes.someOn(it, types) } ?: return@launch
        codes.forEachIndexed { i, code ->
            _oneTap.value = OneTap(simKey, true, i + 1, codes.size)
            if (!placeThrough(context, sims, simKey, code)) { _oneTap.value = OneTap(simKey, true, i + 1, codes.size, failed = true, done = true); return@launch }
            delay(ONE_TAP_GAP_MS)
        }
        _oneTap.value = OneTap(simKey, true, codes.size, codes.size, done = true)
    }

    /** The user confirmed the operator accepted every step: remember which forwards are on. */
    fun confirmSetup(simKey: String, types: Set<ForwardType>) = viewModelScope.launch {
        types.forEach { repo.setConfirmed(simKey, it, true) }
        _oneTap.value = null
    }

    /** Last screen's Done: the page switches from the setup to the dashboard. */
    fun markSetupDone() = viewModelScope.launch { repo.setSetupDone(true) }

    fun runSetupAgain() = viewModelScope.launch { repo.setSetupDone(false) }

    private companion object { const val ONE_TAP_GAP_MS = 6_000L }
}

@HiltViewModel
class AssistantMessagesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: AssistantRepository,
    private val sims: SimRepository,
) : ViewModel() {
    val state: StateFlow<MessagesState> = repo.messages

    init { refresh() }

    fun refresh() = viewModelScope.launch { repo.refresh(); repo.markAllRead() }

    fun callBack(m: AssistantMessage) = viewModelScope.launch {
        placeThrough(context, sims, sims.defaultOutgoing()?.key, m.caller)
    }

    fun message(m: AssistantMessage) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(m.caller))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun delete(m: AssistantMessage) = viewModelScope.launch { repo.hide(m.id); repo.dropFromScreen(m.id) }

    val lists: StateFlow<AssistantSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AssistantSettings())
    fun vip(m: AssistantMessage, on: Boolean) = viewModelScope.launch { repo.markVip(m.caller, on) }
    fun spam(m: AssistantMessage) = viewModelScope.launch { repo.markSpam(m.caller) }
    fun real(m: AssistantMessage) = viewModelScope.launch { repo.markReal(m.caller) }

    private val _saved = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)
    /** Result of the last "Save to contact notes" (true = saved, false = not a contact). */
    val saved: StateFlow<Boolean?> = _saved
    fun saveToContact(m: AssistantMessage) = viewModelScope.launch { _saved.value = repo.saveToContact(m) }
    fun clearSaved() { _saved.value = null }

}

@HiltViewModel
class AssistantPlansViewModel @Inject constructor(
    private val billing: AssistantBilling,
    private val repo: AssistantRepository,
) : ViewModel() {
    val items: StateFlow<List<PlanItem>> = billing.items
    val state: StateFlow<PlansState> = billing.state
    fun retry() { billing.refresh() }
    val config: StateFlow<AssistantConfig?> = repo.config
    val message: StateFlow<Int?> = billing.message

    init { billing.refresh(); viewModelScope.launch { repo.loadConfig() } }

    fun buy(activity: android.app.Activity, item: PlanItem) = billing.buy(activity, item)
    fun clearMessage() = billing.clearMessage()
}

/** SENDING while waiting; DONE carries the server's answer. */
sealed interface AskState {
    data object Sending : AskState
    data class Done(val result: CallResult) : AskState
}

@HiltViewModel
class AskAssistantCallViewModel @Inject constructor(
    savedState: androidx.lifecycle.SavedStateHandle,
    private val repo: AssistantRepository,
) : ViewModel() {
    val to: String = savedState.get<String>("to").orEmpty()
    val name: String? = savedState.get<String>("name")?.takeIf { it.isNotBlank() }
    private val _result = kotlinx.coroutines.flow.MutableStateFlow<AskState?>(null)
    val result: StateFlow<AskState?> = _result

    /** One call to the one number picked; a second tap while sending does nothing. */
    fun send(purpose: OutboundRequest.Purpose, values: Map<String, String>, reply: Boolean, hindi: Boolean, spokenName: String? = null) {
        if (_result.value == AskState.Sending || to.isBlank() || !PurposeForm.ready(purpose, values)) return
        if (!CallHours.allowedNow()) { _result.value = AskState.Done(CallResult.OUTSIDE_HOURS); return }
        val message = PurposeForm.message(purpose, values)
        val details = PurposeForm.details(purpose, values)
        _result.value = AskState.Sending
        viewModelScope.launch {
            // 1.4: the name the assistant says is the one the user chose (defaults to the saved contact name).
            _result.value = AskState.Done(repo.askToCall(OutboundRequest(to, ScheduleLogic.spokenName(spokenName, name), purpose, message, reply, hindi, details)))
        }
    }
}
