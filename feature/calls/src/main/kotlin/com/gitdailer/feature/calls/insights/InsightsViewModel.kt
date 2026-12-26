package com.gitdailer.feature.calls.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.ai.OnDeviceAi
import com.gitdailer.core.common.di.DefaultDispatcher
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.core.model.Reminder
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.calllog.stats.AiSummaries
import com.gitdailer.data.calllog.stats.CallArchiveRepository
import com.gitdailer.data.calllog.stats.SmartInsights
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.RemindersRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** A person in an insight row, with the saved contact when there is one. */
data class InsightPerson(val number: String, val name: String, val contact: ContactSummary?)

data class InsightsUiState(
    val loading: Boolean = true,
    val hasPermission: Boolean = true,
    val headline: String = "",
    val headlineByAi: Boolean = false,
    val aiWorking: Boolean = false,
    val missed: List<Pair<InsightPerson, SmartInsights.Missed>> = emptyList(),
    val today: List<Pair<InsightPerson, SmartInsights.Suggestion>> = emptyList(),
    val people: List<Triple<InsightPerson, SmartInsights.Person, SmartInsights.Tag?>> = emptyList(),
    val weekly: SmartInsights.Weekly? = null,
    val quiet: SmartInsights.QuietSuggestion? = null,
    /** Name → next birthday or anniversary from PocketCal / Daysie (empty when it is not installed). */
    val occasions: Map<String, com.gitdailer.data.local.PocketCalContract.Occasion> = emptyMap(),
)

@HiltViewModel
class InsightsViewModel @Inject constructor(
    @DefaultDispatcher private val default: CoroutineDispatcher,
    private val archive: CallArchiveRepository,
    private val callLog: CallLogRepository,
    private val contacts: ContactsRepository,
    private val ai: OnDeviceAi,
    reminders: RemindersRepository,
    private val settings: com.gitdailer.data.preferences.SettingsRepository,
    private val pocketCal: com.gitdailer.data.local.PocketCalReader,
) : ViewModel() {
    private val _state = MutableStateFlow(InsightsUiState())
    val state: StateFlow<InsightsUiState> = _state

    /** Promises you made: open call-back reminders, soonest first. */
    val promises: StateFlow<List<Reminder>> = reminders.pending.map { l -> l.filter { !it.done }.sortedBy { it.dueAt }.take(5) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Quiet hours as they are set now: the suggestion card shows "On" once they match. */
    val quietOn: StateFlow<Boolean> = settings.protection.map { it.quietHoursEnabled }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** The card's button: switches quiet hours on for the suggested hours. */
    fun turnOnQuiet(q: SmartInsights.QuietSuggestion) = viewModelScope.launch {
        settings.updateProtection { it.copy(quietHoursEnabled = true, quietHoursStart = q.startHour * 60, quietHoursEnd = q.endHour * 60) }
    }

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        if (!callLog.hasReadPermission()) { _state.update { it.copy(loading = false, hasPermission = false) }; return@launch }
        runCatching { archive.sync() }
        val calls = runCatching { archive.since(0) }.getOrDefault(emptyList())
        val list = runCatching { contacts.contacts.first() }.getOrDefault(emptyList())
        val now = System.currentTimeMillis()
        val s = withContext(default) {
            val byKey = HashMap<String, ContactSummary>()
            list.forEach { c -> c.phones.forEach { p -> key(p.normalizedNumber ?: p.number)?.let { byKey.putIfAbsent(it, c) } } }
            fun person(number: String, cached: String?) = InsightPerson(number, byKey[key(number)]?.displayName ?: cached ?: number, byKey[key(number)])
            val isContact: (String) -> Boolean = { n -> key(n)?.let(byKey::containsKey) == true }
            val missed = SmartInsights.missedDigest(calls, now, 24, isContact)
            val people = SmartInsights.health(calls, now).map { p ->
                Triple(person(p.number, p.name), p, SmartInsights.tag(calls.filter { key(it.number) == p.key }))
            }
            val weekly = SmartInsights.weekly(calls, now)
            InsightsUiState(
                loading = false,
                headline = SmartInsights.headline(weekly, missed.size, people.count { it.second.health == SmartInsights.Health.DRIFTING }),
                missed = missed.map { person(it.number, it.name) to it },
                today = SmartInsights.callToday(calls, now, isContact = isContact).map { person(it.number, it.name) to it },
                people = people,
                weekly = weekly,
                quiet = SmartInsights.quietHours(calls, now),
            )
        }
        _state.value = s
        // Daysie / PocketCal: birthdays and anniversaries of the people listed, when that app is installed.
        launch {
            val found = withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.gitdailer.data.local.PocketCalContract.matchOccasions(s.people.map { it.first.name }, pocketCal.occasions(31)) }.getOrDefault(emptyMap())
            }
            if (found.isNotEmpty()) _state.update { it.copy(occasions = found) }
        }
        // The optional AI rewords the headline; the plain one stays if it is off, slow or odd.
        if (runCatching { ai.refresh().active != null }.getOrDefault(false)) {
            _state.update { it.copy(aiWorking = true) }
            val text = AiSummaries.clean(ai.complete(SmartInsights.headlinePrompt(s.headline), timeoutMs = 30_000), max = 260)
            _state.update { if (text != null) it.copy(headline = text, headlineByAi = true, aiWorking = false) else it.copy(aiWorking = false) }
        }
    }

    /** "Sorry I missed your call" text for [p]: AI-worded when the model answers in time, otherwise the plain version. */
    fun draftMissed(p: InsightPerson, done: (String) -> Unit) = viewModelScope.launch {
        val name = p.contact?.displayName
        val out = if (runCatching { ai.refresh().active != null }.getOrDefault(false))
            runCatching { settings.smartNow() }.getOrNull().let { smart ->
                val prompt = if (smart == null) com.gitdailer.data.calllog.stats.AiWriter.missedCallPrompt(name)
                    else com.gitdailer.data.calllog.stats.AiWriter.missedCallPrompt(name, smart.replyLanguage, smart.replyGender)
                AiSummaries.clean(ai.complete(prompt, timeoutMs = 8_000), max = 200)
            } else null
        done(out ?: com.gitdailer.data.calllog.stats.AiWriter.missedCall(name))
    }

    private fun key(n: String) = n.filter(Char::isDigit).takeLast(9).takeIf { it.length >= 7 }
}
