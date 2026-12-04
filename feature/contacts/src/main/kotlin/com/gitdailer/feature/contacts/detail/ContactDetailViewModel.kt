package com.gitdailer.feature.contacts.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.ContactDetail
import com.gitdailer.core.model.ContactNote
import com.gitdailer.core.model.SimAccount
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.blocking.BlockedNumbersRepository
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.NotesRepository
import com.gitdailer.data.local.SimPreferenceRepository
import com.gitdailer.data.sim.SimRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContactDetailUiState(
    val loading: Boolean = true,
    val contact: ContactDetail? = null,
    val notes: List<ContactNote> = emptyList(),
    val recentCalls: List<CallLogEntry> = emptyList(),
    val sims: List<SimAccount> = emptyList(),
    val simPreference: String? = null,
    val blockedCount: Int = 0,
    val canBlock: Boolean = false,
    /** When they're usually reachable, from past conversations (null until there's enough history). */
    val bestTime: com.gitdailer.data.calllog.stats.BestTime? = null,
)

@HiltViewModel
class ContactDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val contacts: ContactsRepository,
    private val callLog: CallLogRepository,
    private val notesRepo: NotesRepository,
    private val simPrefs: SimPreferenceRepository,
    private val sims: SimRepository,
    private val blocked: BlockedNumbersRepository,
    private val numbers: PhoneNumbers,
    private val callerMediaRepo: com.gitdailer.data.local.CallerMediaRepository,
    private val reminders: com.gitdailer.telecom.ReminderScheduler,
    private val temporary: com.gitdailer.data.local.TemporaryContactsRepository,
) : ViewModel() {
    /** When this contact will be deleted automatically, or null to keep it. */
    val expiresAt: StateFlow<Long?> = temporary.expiry.map { it[lookupKey] }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun keepFor(days: Int?) = temporary.set(lookupKey, days?.let { System.currentTimeMillis() + it * 86_400_000L })

    /** "Call Mum at 7 PM": a reminder notification with a Call button at [at]. */
    fun scheduleCall(at: Long, done: () -> Unit) = viewModelScope.launch {
        val c = state.value.contact ?: return@launch
        val number = (c.phones.firstOrNull { it.isPrimary } ?: c.phones.firstOrNull())?.number ?: return@launch
        reminders.remindToCallBack(number, c.displayName, lookupKey, (at - System.currentTimeMillis()).coerceAtLeast(60_000))
        done()
    }

    val lookupKey: String = savedState.get<String>("lookupKey").orEmpty()

    /** Video / GIF / photo shown full-screen when this contact calls. */
    val callerMedia: StateFlow<com.gitdailer.data.local.CallerMedia?> = callerMediaRepo.observe(lookupKey)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setCallerMedia(uri: android.net.Uri, done: (com.gitdailer.data.local.CallerMediaResult) -> Unit) =
        viewModelScope.launch { done(callerMediaRepo.set(lookupKey, uri)) }
    fun removeCallerMedia() = viewModelScope.launch { callerMediaRepo.remove(lookupKey) }
    private val refresh = MutableStateFlow(0)

    val state: StateFlow<ContactDetailUiState> = combine(
        contacts.contact(lookupKey), notesRepo.notesFor(lookupKey), callLog.recent(1000), combine(sims.accounts, refresh) { a, _ -> a }, blocked.blocked,
    ) { c, notes, log, accounts, blockedList ->
        val region = sims.regionIso(null)
        val phones = c?.phones.orEmpty()
        val theirs = log.filter { e -> !e.isPrivate && phones.any { numbers.isSameNumber(it.number, e.number, region) } }
        ContactDetailUiState(
            bestTime = com.gitdailer.data.calllog.stats.Relationships.bestTime(theirs),
            loading = false,
            contact = c,
            notes = notes,
            recentCalls = theirs.take(10),
            sims = if (accounts.size > 1) accounts else emptyList(),
            simPreference = if (accounts.size > 1) runCatching { simPrefs.forContact(lookupKey) }.getOrNull() else null,
            blockedCount = phones.count { p -> blockedList.any { b -> numbers.isSameNumber(b.number, p.number, region) } },
            canBlock = blocked.canBlock(),
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactDetailUiState())

    fun format(n: String) = numbers.format(n, sims.regionIso(null))
    fun toggleStar() = state.value.contact?.let { c -> viewModelScope.launch { contacts.setStarred(c.id, !c.starred) } }
    fun setSendToVoicemail(v: Boolean) = state.value.contact?.let { c -> viewModelScope.launch { contacts.setSendToVoicemail(c.id, v) } }
    fun setRingtone(uri: String?) = state.value.contact?.let { c -> viewModelScope.launch { contacts.setRingtone(c.id, uri) } }
    fun setSim(key: String?) = viewModelScope.launch { simPrefs.setForContact(lookupKey, key); refresh.value++ }
    fun saveNote(text: String, id: Long = 0) = viewModelScope.launch { if (text.isNotBlank()) notesRepo.save(lookupKey, text.trim(), id) }
    fun deleteNote(id: Long) = viewModelScope.launch { notesRepo.delete(id) }
    fun delete(done: (Boolean) -> Unit) = viewModelScope.launch { done(contacts.delete(lookupKey)) }
    fun setBlocked(block: Boolean, done: (Boolean) -> Unit) = viewModelScope.launch {
        val phones = state.value.contact?.phones.orEmpty()
        val results = phones.map { if (block) blocked.block(it.number) else blocked.unblock(it.number) }
        done(results.isNotEmpty() && results.all { it })
    }
}
