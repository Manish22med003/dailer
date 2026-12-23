package com.gitdailer.feature.contacts.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.ContactDetail
import com.gitdailer.core.model.ContactNote
import com.gitdailer.core.model.SimAccount
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.core.ui.AiBrief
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
    val allCalls: List<CallLogEntry> = emptyList(),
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
    private val ai: com.gitdailer.core.ai.OnDeviceAi,
    remindersRepo: com.gitdailer.data.local.RemindersRepository,
    private val autoWishes: com.gitdailer.core.common.AutoWishSource,
    private val kove: com.gitdailer.data.local.KoveReader,
    private val settings: com.gitdailer.data.preferences.SettingsRepository,
) : ViewModel() {
    /** Open call-backs for this contact ("Call Asha: send the quote"), soonest first. */
    val followUps: StateFlow<List<com.gitdailer.core.model.Reminder>> = remindersRepo.pending
        .map { l -> l.filter { it.lookupKey == lookupKey && !it.done }.sortedBy { it.dueAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun removeFollowUp(id: Long) = viewModelScope.launch { reminders.cancel(id) }

    private val _aiBrief = MutableStateFlow<AiBrief>(AiBrief.Unavailable)
    val aiBrief: StateFlow<AiBrief> = _aiBrief

    init {
        viewModelScope.launch { _aiBrief.value = if (runCatching { ai.refresh().active != null }.getOrDefault(false)) AiBrief.Idle else AiBrief.IdleBasic }
    }

    /** "Summarise with AI": open promises, follow-ups and the rhythm of your calls, from notes and history. */
    fun summarise() {
        if (_aiBrief.value == AiBrief.Working || _aiBrief.value == AiBrief.Unavailable) return
        val s = state.value
        val name = s.contact?.displayName ?: return
        _aiBrief.value = AiBrief.Working
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val prompt = com.gitdailer.data.calllog.stats.AiSummaries.contactBulletsPrompt(
                name, s.allCalls, s.notes.sortedByDescending { it.updatedAt }.map { it.text }, System.currentTimeMillis(),
            )
            val basic = com.gitdailer.data.calllog.stats.AiSummaries.basicContactBullets(s.allCalls, s.notes.sortedByDescending { it.updatedAt }.map { it.text }, System.currentTimeMillis())
            val aiReady = runCatching { ai.status.value.active != null }.getOrDefault(false)
            com.gitdailer.core.ui.AiBriefs.runFast(prompt, basic, aiReady, { _aiBrief.value = it }) {
                com.gitdailer.data.calllog.stats.AiSummaries.cleanBullets(ai.complete(it, timeoutMs = 20_000))
            }
        }
    }

    /**
     * Writes a short text with the on-device AI, falling back to [plain] (null: nothing to offer, e.g.
     * translation without AI). [done] gets the text and whether AI wrote it.
     */
    fun aiText(prompt: String, plain: String?, done: (String?, Boolean) -> Unit) = viewModelScope.launch {
        val out = com.gitdailer.data.calllog.stats.AiSummaries.clean(runCatching { ai.complete(prompt, timeoutMs = 25_000) }.getOrNull(), max = 800)
        done(out ?: plain, out != null)
    }

    /**
     * "Ask about this contact": counts, talk time and dates are answered in plain code; questions about
     * notes go to the on-device AI with the notes as its only source. [done] gets the answer (null: not
     * understood and no AI) and whether AI wrote it.
     */
    fun ask(question: String, done: (String?, Boolean) -> Unit) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
        val s = state.value
        val name = s.contact?.displayName ?: return@launch
        val now = System.currentTimeMillis()
        // "When did X last contact me?": our last call and Kove's last SMS for this contact's numbers, the newest wins.
        val koveRows = if (com.gitdailer.data.calllog.stats.ContactAsk.asksLastContact(question)) koveAsk(s.contact) else emptyList()
        val plain = com.gitdailer.data.calllog.stats.ContactAsk.answer(question, name, s.allCalls, now, kove = koveRows)
        val result: Pair<String?, Boolean> = if (plain != null) plain to false else {
            val prompt = com.gitdailer.data.calllog.stats.ContactAsk.prompt(question, name, s.allCalls, s.notes.sortedByDescending { it.updatedAt }.map { it.text }, now)
            val ai = prompt?.let { com.gitdailer.data.calllog.stats.AiSummaries.clean(runCatching { this@ContactDetailViewModel.ai.complete(it, timeoutMs = 25_000) }.getOrNull(), max = 400) }
            ai to (ai != null)
        }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(result.first, result.second) }
    }

    /** Kove contract v3 "one ask": SMS counts and times only, on the phone; nothing when "Share with Kove" is off. */
    private suspend fun koveAsk(c: ContactDetail?): List<com.gitdailer.data.local.KoveContract.AskRow> {
        if (c == null || !runCatching { settings.smartNow().shareWithKove }.getOrDefault(false)) return emptyList()
        val region = sims.regionIso(null)
        val e164 = c.phones.mapNotNull { numbers.toE164(it.number, region) }.distinct()
        return kove.ask(e164, com.gitdailer.data.local.KoveContract.ASK_DAYS_MAX)
    }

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

    /** 1.4: "Wish automatically every year" (the call assistant calls on the birthday / anniversary). */
    val autoWish: StateFlow<com.gitdailer.core.common.AutoWish?> = autoWishes.observe(lookupKey)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val assistantOn: StateFlow<Boolean> = autoWishes.assistantOn().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    fun setAutoWish(name: String, number: String, wish: com.gitdailer.core.common.AutoWish) =
        viewModelScope.launch { autoWishes.set(lookupKey, name, number, wish) }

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
            allCalls = theirs,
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
