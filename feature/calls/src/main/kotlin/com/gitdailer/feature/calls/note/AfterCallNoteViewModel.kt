package com.gitdailer.feature.calls.note

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.ai.OnDeviceAi
import com.gitdailer.core.model.ContactDetail
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.NotesRepository
import com.gitdailer.data.local.notes.ExtractedReminder
import com.gitdailer.data.local.notes.NoteExtractor
import com.gitdailer.telecom.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import javax.inject.Inject

data class AfterCallNoteState(
    val text: String = "",
    /** Follow-ups found in the note; each becomes a "Call X: reason" reminder only if switched on. */
    val followUps: List<SuggestedFollowUp> = emptyList(),
    val findingFollowUps: Boolean = false,
    val aiAvailable: Boolean = false,
    val tidying: Boolean = false,
    val saving: Boolean = false,
)

/** [edited]: the user picked the time, so re-reading the note must not replace it. */
data class SuggestedFollowUp(val f: com.gitdailer.data.local.notes.FollowUp, val on: Boolean, val edited: Boolean = false)

sealed interface SaveResult {
    data object Saved : SaveResult
    data class SavedWithReminder(val dueAt: Long) : SaveResult
}

@HiltViewModel
class AfterCallNoteViewModel @Inject constructor(
    saved: SavedStateHandle,
    contacts: ContactsRepository,
    private val notes: NotesRepository,
    private val reminders: ReminderScheduler,
    private val ai: OnDeviceAi,
) : ViewModel() {
    val number: String = saved.get<String>("number").orEmpty().take(64)
    val name: String = saved.get<String>("name").orEmpty().take(120)
    val lookupKey: String = saved.get<String>("lookupKey").orEmpty().take(512)
    val endedAt: Long = saved.get<String>("endedAt")?.toLongOrNull() ?: System.currentTimeMillis()
    val startWithVoice: Boolean = saved.get<String>("voice") == "true"

    val contact: StateFlow<ContactDetail?> = contacts.contact(lookupKey).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _state = MutableStateFlow(AfterCallNoteState())
    val state: StateFlow<AfterCallNoteState> = _state.asStateFlow()

    init {
        viewModelScope.launch { _state.update { it.copy(aiAvailable = ai.refresh().active != null) } }
        @OptIn(FlowPreview::class)
        viewModelScope.launch {
            _state.map { it.text }.distinctUntilChanged().debounce(250).collect { t ->
                val r = com.gitdailer.data.local.notes.FollowUps.fromRules(t, ZonedDateTime.now())
                _state.update { st ->
                    val ai = st.followUps.filter { it.f.fromAi }
                    val prevRule = st.followUps.firstOrNull { !it.f.fromAi }
                    if (prevRule?.edited == true) return@update st
                    // An explicit time is switched on (as before); a guessed time waits for a tap.
                    val rule = r?.let { SuggestedFollowUp(it, on = if (prevRule != null && prevRule.f.timeGiven == it.timeGiven) prevRule.on else it.timeGiven) }
                    st.copy(followUps = listOfNotNull(rule) + ai.filter { a -> rule == null || !a.f.reason.equals(rule.f.reason, true) })
                }
            }
        }
    }

    fun setText(t: String) = _state.update { it.copy(text = t.take(4_000)) }

    /** Appends a dictated sentence, capitalised, to whatever is already written. */
    fun appendDictation(spoken: String) = _state.update { s ->
        val piece = spoken.trim().replaceFirstChar { it.uppercase() }
        if (piece.isEmpty()) s else {
            val base = s.text.trimEnd()
            val sep = when { base.isEmpty() -> ""; base.last() in ".!?" -> " "; else -> ". " }
            s.copy(text = (base + sep + piece).take(4_000))
        }
    }

    fun toggleFollowUp(index: Int) = _state.update { s ->
        s.copy(followUps = s.followUps.mapIndexed { i, f -> if (i == index) f.copy(on = !f.on) else f })
    }

    fun setFollowUpTime(index: Int, at: Long) = _state.update { s ->
        s.copy(followUps = s.followUps.mapIndexed { i, f -> if (i == index) f.copy(f = f.f.copy(dueAt = at, timeGiven = true), on = true, edited = true) else f })
    }

    /** Asks the on-device model for follow-ups the rules missed; results are suggestions, off until tapped. */
    fun findFollowUps() {
        val text = _state.value.text.trim()
        if (text.length < 15 || _state.value.findingFollowUps) return
        _state.update { it.copy(findingFollowUps = true) }
        viewModelScope.launch {
            val found = com.gitdailer.data.local.notes.FollowUps.parseAi(
                ai.complete(com.gitdailer.data.local.notes.FollowUps.aiPrompt(name.ifBlank { "this person" }, text), timeoutMs = 20_000),
                ZonedDateTime.now(),
            )
            _state.update { s ->
                val known = s.followUps.map { it.f.reason.lowercase() }.toSet()
                s.copy(findingFollowUps = false, followUps = s.followUps + found.filter { it.reason.lowercase() !in known }.map { SuggestedFollowUp(it, on = false) })
            }
        }
    }

    /** Rewrites a rambling dictation into a short clean note with the on-device model; keeps the original on failure. */
    fun tidy() {
        val original = _state.value.text.trim()
        if (original.isEmpty() || _state.value.tidying) return
        _state.update { it.copy(tidying = true) }
        viewModelScope.launch {
            val prompt = """
                Rewrite this note from a phone call with $name as a short, clear note.
                Keep every fact, name, number, date and promise. Do not add anything. Use plain sentences, no heading.
                Note: $original
            """.trimIndent()
            val out = ai.complete(prompt, timeoutMs = 10_000)?.trim()?.removeSurrounding("\"")
            _state.update { s -> s.copy(tidying = false, text = if (!out.isNullOrBlank() && out.length < original.length * 3) out else s.text) }
        }
    }

    /** [pending]: dictated words not yet final when Save was tapped; saved too instead of being lost. */
    fun save(pending: String = "", done: (SaveResult) -> Unit) {
        if (pending.isNotBlank()) appendDictation(pending)
        val s = _state.value
        val text = s.text.trim()
        if (text.isEmpty() || s.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            notes.save(lookupKey, text)
            // Text added in the last moment (typing or dictation) may not have been read for a time yet.
            val late = if (s.followUps.none { !it.f.fromAi }) com.gitdailer.data.local.notes.FollowUps.fromRules(text, ZonedDateTime.now())?.takeIf { it.timeGiven } else null
            val all = s.followUps + listOfNotNull(late?.let { SuggestedFollowUp(it, on = true) })
            val chosen = all.filter { it.on && it.f.dueAt > System.currentTimeMillis() }
            chosen.forEach { f ->
                reminders.remindToCallBack(number, name, lookupKey, f.f.dueAt - System.currentTimeMillis(), note = f.f.reason)
            }
            if (chosen.isNotEmpty()) done(SaveResult.SavedWithReminder(chosen.minOf { it.f.dueAt })) else done(SaveResult.Saved)
        }
    }
}
