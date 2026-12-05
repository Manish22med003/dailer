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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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

    fun setEnabled(on: Boolean) = viewModelScope.launch {
        if (!on) {
            // Clear the three conditional forwards on every SIM (never ##002#), one at a time.
            val keys = simList.value.map { it.key }.ifEmpty { listOf<String?>(null) }
            keys.forEach { k -> ForwardType.entries.forEach { t -> placeThrough(context, sims, k, AssistantCodes.off(t)); delay(4_000) } }
        }
        repo.setEnabled(on)
        AssistantSyncWorker.schedule(context, on)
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

}
