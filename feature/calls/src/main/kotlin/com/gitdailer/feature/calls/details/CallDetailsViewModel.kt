package com.gitdailer.feature.calls.details

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.core.model.SimAccount
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.core.ui.Formatters
import com.gitdailer.data.blocking.BlockedNumbersRepository
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.RulesRepository
import com.gitdailer.data.local.SimPreferenceRepository
import com.gitdailer.data.sim.SimRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CallDetailsUiState(
    val loading: Boolean = true,
    val title: String = "",
    val number: String = "",
    val formattedNumber: String = "",
    val subtitle: String? = null,
    val isPrivate: Boolean = false,
    val contact: ContactSummary? = null,
    val entries: List<CallLogEntry> = emptyList(),
    val sims: List<SimAccount> = emptyList(),
    val simPreference: String? = null,
    val isBlocked: Boolean = false,
    val canBlock: Boolean = false,
    val reported: Boolean = false,
)

@HiltViewModel
class CallDetailsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val callLog: CallLogRepository,
    private val contacts: ContactsRepository,
    private val sims: SimRepository,
    private val simPrefs: SimPreferenceRepository,
    private val blocked: BlockedNumbersRepository,
    private val rules: RulesRepository,
    private val numbers: PhoneNumbers,
    private val ai: com.gitdailer.core.ai.OnDeviceAi,
    private val notesRepo: com.gitdailer.data.local.NotesRepository,
) : ViewModel() {
    private val _aiBrief = MutableStateFlow<com.gitdailer.core.ui.AiBrief>(com.gitdailer.core.ui.AiBrief.Unavailable)
    val aiBrief: StateFlow<com.gitdailer.core.ui.AiBrief> = _aiBrief

    init {
        viewModelScope.launch {
            _aiBrief.value = if (runCatching { ai.refresh().active != null }.getOrDefault(false)) com.gitdailer.core.ui.AiBrief.Idle else com.gitdailer.core.ui.AiBrief.IdleBasic
        }
    }

    /** "Summarise with AI" for this number: rhythm of calls, plus the contact's notes when it is saved. */
    fun summarise() {
        val current = _aiBrief.value
        if (current == com.gitdailer.core.ui.AiBrief.Working || current == com.gitdailer.core.ui.AiBrief.Unavailable) return
        val s = state.value
        if (s.isPrivate || s.entries.isEmpty()) return
        _aiBrief.value = com.gitdailer.core.ui.AiBrief.Working
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val notes = s.contact?.takeUnless { it.isWork }?.lookupKey?.let { k ->
                runCatching { notesRepo.notesFor(k).first() }.getOrNull()
            }.orEmpty().sortedByDescending { it.updatedAt }.map { it.text }
            val prompt = com.gitdailer.data.calllog.stats.AiSummaries.contactBulletsPrompt(s.contact?.displayName ?: s.title, s.entries, notes, System.currentTimeMillis())
            val basic = com.gitdailer.data.calllog.stats.AiSummaries.basicContactBullets(s.entries, notes, System.currentTimeMillis())
            val aiReady = runCatching { ai.status.value.active != null }.getOrDefault(false)
            com.gitdailer.core.ui.AiBriefs.runFast(prompt, basic, aiReady, { _aiBrief.value = it }) {
                com.gitdailer.data.calllog.stats.AiSummaries.cleanBullets(ai.complete(it, timeoutMs = 20_000))
            }
        }
    }

    private val ids: List<Long> = savedState.get<String>("ids").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
    private val refresh = MutableStateFlow(0)

    private val seed = flow { emit(callLog.byIds(ids)) }

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<CallDetailsUiState> = seed.flatMapLatest { group ->
        val first = group.firstOrNull()
        val history = if (first == null || first.isPrivate) flow { emit(group) } else callLog.forNumber(first.number)
        combine(history, contacts.contacts, sims.accounts, blocked.blocked, combine(refresh, rules.reports) { _, r -> r }) { entries, contactList, accounts, blockedList, reports ->
            val e = entries.firstOrNull() ?: first
            if (e == null) return@combine CallDetailsUiState(loading = false)
            val region = sims.regionIso(e.simKey)
            val contact = if (e.isPrivate) null else contactList.firstOrNull { c -> c.phones.any { numbers.isSameNumber(it.number, e.number, region) } }
            val label = contact?.phones?.firstOrNull { numbers.isSameNumber(it.number, e.number, region) }?.let { p ->
                android.provider.ContactsContract.CommonDataKinds.Phone.getTypeLabel(context.resources, p.type, p.label).toString()
            }
            val k = key(e.number)
            CallDetailsUiState(
                loading = false,
                title = Formatters.entryTitle(context, e, contact?.displayName) { numbers.format(it, region) },
                number = e.number,
                formattedNumber = numbers.format(e.number, region),
                subtitle = label ?: e.geocodedLocation?.takeIf { it.isNotBlank() } ?: numbers.describeLocation(e.number, region),
                isPrivate = e.isPrivate,
                contact = contact,
                entries = entries.ifEmpty { group },
                sims = if (accounts.size > 1) accounts else emptyList(),
                simPreference = if (accounts.size > 1) runCatching { simPrefs.forNumber(k) }.getOrNull() else null,
                isBlocked = !e.isPrivate && blockedList.any { key(it.e164 ?: it.number) == k },
                canBlock = blocked.canBlock(),
                reported = reports.any { key(it.number) == k },
            )
        }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CallDetailsUiState())

    fun setSimPreference(simKey: String?) = viewModelScope.launch {
        simPrefs.setForNumber(key(state.value.number), simKey)
        refresh.value++
    }
    fun block(report: Boolean, done: (Boolean) -> Unit) = viewModelScope.launch {
        if (report) rules.report(state.value.number)
        done(blocked.block(state.value.number))
    }
    fun unblock(done: (Boolean) -> Unit) = viewModelScope.launch {
        rules.unreport(state.value.number)
        done(blocked.unblock(state.value.number))
    }
    fun deleteAll(done: () -> Unit) = viewModelScope.launch { callLog.delete(state.value.entries.map { it.id }); done() }
    fun simFor(e: CallLogEntry): SimAccount? = state.value.sims.firstOrNull { it.key == e.simKey }

    private fun key(n: String) = n.filter { it.isDigit() }.takeLast(9)
}
