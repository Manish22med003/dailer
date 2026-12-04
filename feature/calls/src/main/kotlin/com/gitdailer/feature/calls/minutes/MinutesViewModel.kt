package com.gitdailer.feature.calls.minutes

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.ai.OnDeviceAi
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.NotesRepository
import com.gitdailer.data.local.notes.CallMinutes
import com.gitdailer.data.local.notes.FollowUp
import com.gitdailer.data.local.notes.FollowUps
import com.gitdailer.data.local.notes.Minutes
import com.gitdailer.data.local.notes.NoteExtractor
import com.gitdailer.feature.calls.note.SuggestedFollowUp
import com.gitdailer.telecom.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import javax.inject.Inject

/** Who the recording is with. Without a [lookupKey] the minutes can be copied but not saved as a note. */
data class MinutesPerson(val name: String, val number: String, val lookupKey: String?, val date: Long, val incoming: Boolean?)

enum class MinutesPhase { PICK, WORKING, READY, ERROR }

enum class MinutesError { UNSUPPORTED, UNREADABLE, NO_SPEECH, FAILED }

data class MinutesState(
    val phase: MinutesPhase = MinutesPhase.PICK,
    val step: Int = 0, // 0 reading audio, 1 transcribing, 2 AI writing
    val segmentsSoFar: Int = 0,
    val error: MinutesError? = null,
    val supported: Boolean = true,
    val aiAvailable: Boolean = false,
    val fileName: String? = null,
    val person: MinutesPerson? = null,
    val candidates: List<CallLogEntry> = emptyList(),
    val minutes: Minutes? = null,
    val followUps: List<SuggestedFollowUp> = emptyList(),
    val saving: Boolean = false,
)

@HiltViewModel
class MinutesViewModel @Inject constructor(
    saved: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val contacts: ContactsRepository,
    private val callLog: CallLogRepository,
    private val notes: NotesRepository,
    private val reminders: ReminderScheduler,
    private val ai: OnDeviceAi,
) : ViewModel() {
    private val transcriber = RecordingTranscriber(context)
    private val _state = MutableStateFlow(MinutesState(supported = transcriber.isSupported()))
    val state: StateFlow<MinutesState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        val number = saved.get<String>("number")?.takeIf { it.isNotBlank() }
        if (number != null) {
            _state.update {
                it.copy(person = MinutesPerson(saved.get<String>("name").orEmpty().ifBlank { number }, number,
                    saved.get<String>("lookupKey")?.takeIf { k -> k.isNotBlank() }, saved.get<String>("date")?.toLongOrNull() ?: 0L,
                    saved.get<String>("incoming")?.toBooleanStrictOrNull()))
            }
        }
        viewModelScope.launch { _state.update { it.copy(aiAvailable = runCatching { ai.refresh().active != null }.getOrDefault(false)) } }
        saved.get<String>("uri")?.takeIf { it.isNotBlank() }?.let { start(Uri.parse(it)) }
    }

    fun start(uri: Uri) {
        job?.cancel()
        job = viewModelScope.launch {
            val (name, modified) = withContext(Dispatchers.IO) { describe(uri) }
            _state.update { it.copy(phase = MinutesPhase.WORKING, step = 0, error = null, fileName = name, minutes = null, followUps = emptyList(), segmentsSoFar = 0) }
            if (_state.value.person == null) matchPerson(name, modified)
            _state.update { it.copy(step = 1) }
            when (val r = transcriber.transcribe(uri) { n -> _state.update { it.copy(segmentsSoFar = n) } }) {
                is RecordingTranscriber.Result.Done -> buildMinutes(r.segments)
                RecordingTranscriber.Result.Unsupported -> fail(MinutesError.UNSUPPORTED)
                RecordingTranscriber.Result.Unreadable -> fail(MinutesError.UNREADABLE)
                RecordingTranscriber.Result.NoSpeech -> fail(MinutesError.NO_SPEECH)
                is RecordingTranscriber.Result.Failed -> fail(MinutesError.FAILED)
            }
        }
    }

    private fun fail(e: MinutesError) = _state.update { it.copy(phase = MinutesPhase.ERROR, error = e) }

    private suspend fun buildMinutes(segments: List<String>) {
        val person = _state.value.person
        val name = person?.name ?: "the caller"
        // Whoever answers usually speaks first: you on an incoming call, them on an outgoing one.
        var turns = CallMinutes.alternate(segments, youSpeakFirst = person?.incoming ?: true)
        var minutes = Minutes(turns)
        if (_state.value.aiAvailable) {
            _state.update { it.copy(step = 2, minutes = minutes) }
            turns = CallMinutes.applySpeakers(ai.complete(CallMinutes.speakersPrompt(name, segments), timeoutMs = 45_000), turns)
            val (summary, actions) = CallMinutes.parseSummary(ai.complete(CallMinutes.summaryPrompt(name, turns), timeoutMs = 45_000))
            minutes = Minutes(turns, summary, actions)
        }
        val now = ZonedDateTime.now()
        val suggestions = minutes.actions.map { a ->
            val due = NoteExtractor.extract("call back $a", now)?.dueAt
            SuggestedFollowUp(FollowUp(a.take(90), due ?: FollowUps.defaultTime(now), timeGiven = due != null, fromAi = true), on = false)
        }.ifEmpty {
            listOfNotNull(FollowUps.fromRules(segments.joinToString(". "), now)?.let { SuggestedFollowUp(it, on = false) })
        }
        _state.update { it.copy(phase = MinutesPhase.READY, minutes = minutes, followUps = suggestions) }
    }

    fun toggleSpeaker(index: Int) = _state.update { s ->
        val m = s.minutes ?: return@update s
        s.copy(minutes = m.copy(turns = m.turns.mapIndexed { i, t -> if (i == index) t.copy(mine = !t.mine) else t }))
    }

    fun toggleFollowUp(index: Int) = _state.update { s ->
        s.copy(followUps = s.followUps.mapIndexed { i, f -> if (i == index) f.copy(on = !f.on) else f })
    }

    fun choose(e: CallLogEntry) = viewModelScope.launch {
        val c = runCatching { contacts.lookupNumber(e.number) }.getOrNull()
        _state.update {
            it.copy(person = MinutesPerson(c?.displayName ?: e.cachedName ?: e.number, e.number, c?.lookupKey?.takeUnless { _ -> c.isWork },
                e.date, e.type == CallType.INCOMING || e.type == CallType.ANSWERED_EXTERNALLY), candidates = emptyList())
        }
    }

    fun noteText(dateLabel: String): String? {
        val s = _state.value
        return s.minutes?.let { CallMinutes.noteText(s.person?.name ?: "Them", dateLabel, it) }
    }

    fun save(dateLabel: String, done: (Boolean) -> Unit) {
        val s = _state.value
        val p = s.person ?: return done(false)
        val key = p.lookupKey ?: return done(false)
        val text = noteText(dateLabel) ?: return done(false)
        if (s.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            notes.save(key, text)
            s.followUps.filter { it.on && it.f.dueAt > System.currentTimeMillis() }.forEach { f ->
                reminders.remindToCallBack(p.number, p.name, key, f.f.dueAt - System.currentTimeMillis(), note = f.f.reason)
            }
            _state.update { it.copy(saving = false) }
            done(true)
        }
    }

    /** File name and last-modified time, used to find the call the recording belongs to. */
    private fun describe(uri: Uri): Pair<String?, Long?> = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null to null
            val name = c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { c.getString(it) }
            val mod = c.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED).takeIf { it >= 0 }
                ?.let { c.getLong(it) }?.takeIf { it > 0 }
            name to mod
        }
    }.getOrNull() ?: (null to null)

    /** Recorders name files after the number or contact and the time: try the number, then the closest call. */
    private suspend fun matchPerson(fileName: String?, modified: Long?) {
        val recent = runCatching { callLog.since(System.currentTimeMillis() - 30L * 86_400_000L, 300) }.getOrDefault(emptyList())
            .filter { !it.isPrivate && it.durationSeconds > 0 }
        val digits = fileName?.let { Regex("""\+?\d[\d\s-]{6,}\d""").find(it)?.value?.filter { ch -> ch.isDigit() || ch == '+' } }
        val byNumber = digits?.let { d -> recent.firstOrNull { it.number.filter(Char::isDigit).takeLast(9) == d.filter(Char::isDigit).takeLast(9) } }
        val byTime = modified?.let { m -> recent.minByOrNull { kotlin.math.abs(it.date + it.durationSeconds * 1000 - m) }
            ?.takeIf { kotlin.math.abs(it.date + it.durationSeconds * 1000 - m) < 15 * 60_000L } }
        val match = byNumber ?: byTime
        if (match != null) choose(match).join() else _state.update { it.copy(candidates = recent.take(12)) }
    }
}
