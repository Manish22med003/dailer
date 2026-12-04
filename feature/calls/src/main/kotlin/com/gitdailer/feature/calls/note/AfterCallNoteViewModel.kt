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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import javax.inject.Inject

data class AfterCallNoteState(
    val text: String = "",
    val reminder: ExtractedReminder? = null,
    val reminderOn: Boolean = true,
    val aiAvailable: Boolean = false,
    val tidying: Boolean = false,
    val saving: Boolean = false,
)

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
            _state.map { it.text }.debounce(250).collect { t ->
                val r = NoteExtractor.extract(t, ZonedDateTime.now())
                _state.update { it.copy(reminder = r) }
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

    fun setReminderOn(on: Boolean) = _state.update { it.copy(reminderOn = on) }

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

    fun save(done: (SaveResult) -> Unit) {
        val s = _state.value
        val text = s.text.trim()
        if (text.isEmpty() || s.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            notes.save(lookupKey, text)
            val r = s.reminder?.takeIf { s.reminderOn && it.dueAt > System.currentTimeMillis() }
            if (r != null) {
                reminders.remindToCallBack(number, name, lookupKey, r.dueAt - System.currentTimeMillis(), note = text.take(200))
                done(SaveResult.SavedWithReminder(r.dueAt))
            } else done(SaveResult.Saved)
        }
    }
}
