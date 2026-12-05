package com.gitdailer.feature.calls.keypad

import android.content.Context
import android.telephony.TelephonyManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.common.di.DefaultDispatcher
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.core.model.PlaceCallResult
import com.gitdailer.core.model.SimAccount
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.core.smartdial.SmartDialCandidate
import com.gitdailer.core.smartdial.SmartDialHit
import com.gitdailer.core.smartdial.SmartDialIndex
import com.gitdailer.core.ui.CallRequest
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.data.sim.SimRepository
import com.gitdailer.telecom.CallPlacer
import com.gitdailer.telecom.DialTonePlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class Suggestion(
    val contact: ContactSummary,
    val number: String,
    val formattedNumber: String,
    val nameRanges: List<IntRange>,
    val numberRange: IntRange?,
)

data class KeypadUiState(
    val input: String = "",
    val formatted: String = "",
    val suggestions: List<Suggestion> = emptyList(),
    val exactMatch: ContactSummary? = null,
    val accounts: List<SimAccount> = emptyList(),
    /** Explicit SIM for the next call; null = automatic (preferences / ask). */
    val selectedSim: SimAccount? = null,
    val dtmfTones: Boolean = true,
    val canSearchContacts: Boolean = false,
)

sealed interface KeypadEvent {
    data class Call(val request: CallRequest) : KeypadEvent
    data object VoicemailUnavailable : KeypadEvent
    data object NeedsCallPermission : KeypadEvent
    /** Long-pressed an unassigned speed-dial key: offer to pick a contact for it. */
    data class AssignSpeedDial(val digit: Int) : KeypadEvent
}

@HiltViewModel
class KeypadViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    @DefaultDispatcher private val default: CoroutineDispatcher,
    private val contacts: ContactsRepository,
    private val callLog: CallLogRepository,
    private val sims: SimRepository,
    private val settings: SettingsRepository,
    private val numbers: PhoneNumbers,
    private val placer: CallPlacer,
    private val tones: DialTonePlayer,
    private val speedDial: com.gitdailer.data.local.SpeedDialRepository,
) : ViewModel() {

    private val input = MutableStateFlow("")
    private val selectedSimKey = MutableStateFlow<String?>(null)
    private val events = Channel<KeypadEvent>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()
    private val formatter by lazy { numbers.asYouTypeFormatter(sims.regionIso(null)) }

    /** Rebuilt only when contacts or call history change, off the main thread. */
    private val index: StateFlow<SmartDialIndex<ContactSummary>?> = combine(contacts.contacts, callLog.recent(1000)) { list, log ->
        val now = System.currentTimeMillis()
        val timesByKey = HashMap<String, MutableList<Long>>()
        log.forEach { e -> if (!e.isPrivate) timesByKey.getOrPut(key(e.normalizedNumber ?: e.number)) { ArrayList() } += e.date }
        SmartDialIndex(list.filter { it.phones.isNotEmpty() }.map { c ->
            val times = c.phones.flatMap { timesByKey[key(it.normalizedNumber ?: it.number)].orEmpty() }
            SmartDialCandidate(c, c.displayName, c.phones.map { it.number }, Frecency.boost(Frecency.score(times, now), c.starred))
        })
    }.flowOn(default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(10_000), null)

    /** Up to three people you usually call around now, shown while the dial field is empty. */
    private val contextual: StateFlow<List<Suggestion>> = combine(contacts.contacts, callLog.recent(1000)) { list, log ->
        val now = System.currentTimeMillis()
        val region = sims.regionIso(null)
        val timesByKey = HashMap<String, MutableList<Long>>()
        log.forEach { e -> if (!e.isPrivate && e.durationSeconds > 0) timesByKey.getOrPut(key(e.normalizedNumber ?: e.number)) { ArrayList() } += e.date }
        list.mapNotNull { c ->
            val best = c.phones.map { p -> p to ContextRank.score(timesByKey[key(p.normalizedNumber ?: p.number)].orEmpty(), now) }.maxByOrNull { it.second }
            best?.takeIf { it.second >= ContextRank.MIN_SCORE }?.let { (p, score) -> score to Suggestion(c, p.number, numbers.format(p.number, region), emptyList(), null) }
        }.sortedByDescending { it.first }.take(3).map { it.second }
    }.flowOn(default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(10_000), emptyList())

    private val hits = combine(input, index) { q, idx ->
        if (q.isEmpty() || idx == null) emptyList() else idx.search(q, limit = 40)
    }.flowOn(default)

    val state: StateFlow<KeypadUiState> = combine(
        combine(input, hits, contextual) { q, h, ctx -> Triple(q, h, ctx) }, sims.accounts, selectedSimKey, settings.appearance,
    ) { (q, h, ctx), accounts, simKey, appearance ->
        val region = sims.regionIso(null)
        val suggestions = if (q.isEmpty()) ctx else h.map { it.toSuggestion(region) }
        KeypadUiState(
            input = q,
            formatted = if (q.isEmpty()) "" else formatter.format(q),
            suggestions = suggestions,
            exactMatch = h.firstOrNull { hit -> hit.matchedNumber != null && numbers.isSameNumber(hit.matchedNumber.orEmpty(), q, region) }?.item,
            accounts = accounts,
            selectedSim = accounts.firstOrNull { it.key == simKey },
            dtmfTones = appearance.dtmfTones,
            canSearchContacts = contacts.hasReadPermission(),
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KeypadUiState())

    private fun SmartDialHit<ContactSummary>.toSuggestion(region: String): Suggestion {
        val number = matchedNumber ?: item.primaryPhone?.number ?: item.phones.first().number
        return Suggestion(item, number, numbers.format(number, region), nameMatches, numberMatch)
    }

    fun onStart() = tones.start()
    fun onStop() = tones.stop()

    fun press(ch: Char) {
        tones.play(ch, state.value.dtmfTones)
        val next = DialInput.append(input.value, ch)
        input.value = next
        DialInput.secretCode(next)?.let { code ->
            val sent = runCatching { context.getSystemService(TelephonyManager::class.java)?.sendDialerSpecialCode(code) }.isSuccess
            if (sent) input.value = ""
        }
    }

    /** Long press: 0 → '+', '*' → pause, '#' → wait, 1 → voicemail when the field is empty. */
    fun longPress(ch: Char) {
        when (ch) {
            '0' -> input.value = DialInput.append(DialInput.backspace(input.value), '+')
            '*' -> input.value = DialInput.append(DialInput.backspace(input.value), ',')
            '#' -> input.value = DialInput.append(DialInput.backspace(input.value), ';')
            '1' -> if (input.value == "1" || input.value.isEmpty()) {
                input.value = ""
                callVoicemail()
            }
            in '2'..'9' -> if (input.value == ch.toString() || input.value.isEmpty()) {
                input.value = ""
                val d = ch.digitToInt()
                val entry = speedDial.get(d)
                if (entry != null) events.trySend(KeypadEvent.Call(CallRequest(entry.number)))
                else events.trySend(KeypadEvent.AssignSpeedDial(d))
            }
        }
    }

    fun assignSpeedDial(digit: Int, number: String, name: String?) = speedDial.set(digit, number, name)

    fun backspace() { input.value = DialInput.backspace(input.value) }
    fun clear() { input.value = "" }
    fun paste(text: String) { input.value = DialInput.sanitizePaste(text) }
    fun setInput(number: String) { input.value = DialInput.sanitizePaste(number) }
    fun selectSim(key: String?) { selectedSimKey.value = key }

    fun call() {
        val number = input.value
        viewModelScope.launch {
            if (number.isEmpty()) {
                // Classic dialer behaviour: an empty Call press recalls the last dialled number.
                callLog.lastOutgoingNumber()?.let { input.value = it }
                return@launch
            }
            if (DialInput.isMmi(number) && !placer.isEmergency(number)) {
                if (placer.handleMmi(number)) { input.value = ""; return@launch }
            }
            events.send(KeypadEvent.Call(CallRequest(number, state.value.exactMatch?.lookupKey, selectedSimKey.value)))
        }
    }

    fun callSuggestion(s: Suggestion) {
        viewModelScope.launch { events.send(KeypadEvent.Call(CallRequest(s.number, s.contact.lookupKey, selectedSimKey.value))) }
    }

    /** Clears the field after a call was handed off, so returning to the keypad starts fresh. */
    fun onCallStarted() { input.value = "" }

    private fun callVoicemail() = viewModelScope.launch {
        when (placer.placeVoicemail(selectedSimKey.value)) {
            PlaceCallResult.Placed -> Unit
            PlaceCallResult.PermissionRequired -> events.send(KeypadEvent.NeedsCallPermission)
            else -> events.send(KeypadEvent.VoicemailUnavailable)
        }
    }

    private fun key(n: String) = n.filter { it.isDigit() }.takeLast(9)
}
