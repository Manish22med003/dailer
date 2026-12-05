package com.gitdailer.feature.memory.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.recording.AudioPlaybackManager
import com.gitdailer.core.recording.PlaybackState
import com.gitdailer.data.memory.ActionItem
import com.gitdailer.data.memory.Conversation
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.data.memory.MemorySettings
import com.gitdailer.data.memory.Stage
import com.gitdailer.data.memory.TranscriptLine
import com.gitdailer.domain.memory.Briefs
import com.gitdailer.domain.memory.ConversationSummary
import com.gitdailer.domain.memory.RetentionMode
import com.gitdailer.feature.memory.pipeline.MemoryOps
import com.gitdailer.feature.memory.pipeline.MemoryProcessor
import com.gitdailer.feature.memory.pipeline.MemoryReminders
import com.gitdailer.feature.memory.pipeline.MemoryScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ConversationState(
    val loaded: Boolean = false,
    val conversation: Conversation? = null,
    val transcript: List<TranscriptLine> = emptyList(),
    val summary: ConversationSummary? = null,
    val actions: List<ActionItem> = emptyList(),
    val locked: Boolean = false,
    val working: Boolean = false,
)

@HiltViewModel
class ConversationViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: ConversationRepository,
    private val processor: MemoryProcessor,
    private val scheduler: MemoryScheduler,
    private val reminders: MemoryReminders,
    private val ops: MemoryOps,
    private val player: AudioPlaybackManager,
    settings: MemorySettings,
) : ViewModel() {
    val id: Long = savedState.get<Long>("id") ?: savedState.get<String>("id")?.toLongOrNull() ?: 0L
    private val working = MutableStateFlow(false)
    val playback: StateFlow<PlaybackState> = player.state

    private val locked = combine(repo.observeConversation(id), settings.flow) { c, p ->
        p.lockEnabled || (c?.contactKey?.let { repo.policy(it).locked } ?: false)
    }

    val state: StateFlow<ConversationState> = combine(
        repo.observeConversation(id), repo.observeTranscript(id), repo.observeSummary(id), repo.observeActions(id), combine(locked, working) { l, w -> l to w },
    ) { c, t, s, a, (l, w) ->
        ConversationState(true, c, t, s, a.sortedWith(compareBy({ it.status.ordinal > 2 }, { it.startMs })), l, w)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ConversationState())

    private var loadedPath: String? = null
    /** Opened from a citation: start playback position. */
    private var startAt: Long = savedState.get<Long>("at") ?: savedState.get<String>("at")?.toLongOrNull() ?: 0L

    init {
        viewModelScope.launch {
            repo.observeConversation(id).map { Pair(it?.hasAudio == true, it?.stage) }.collect { (has, _) ->
                val e = repo.entity(id)
                val path = e?.audioPath
                if (has && path != null && e.audioKey != null && !e.recording && path != loadedPath) {
                    loadedPath = path; player.load(path, e.audioKey!!)
                    if (startAt > 0) { player.seekTo(startAt); startAt = 0 }
                } else if (!has && loadedPath != null) { loadedPath = null; player.release() }
            }
        }
    }

    // Playback
    fun toggle() = player.toggle()
    fun seekTo(ms: Long) = player.seekTo(ms)
    fun skip(ms: Long) = player.skip(ms)
    fun setSpeed(s: Float) = player.setSpeed(s)
    fun playFrom(startMs: Long, endMs: Long? = null) { if (endMs != null) player.playRange(startMs, endMs) else { player.seekTo(startMs); player.play() } }

    // Organise
    fun rename(t: String) = viewModelScope.launch { repo.rename(id, t) }
    fun setFavourite(on: Boolean) = viewModelScope.launch { repo.setFavourite(id, on) }
    fun setPinned(on: Boolean) = viewModelScope.launch { repo.setPinned(id, on) }
    fun setArchived(on: Boolean) = viewModelScope.launch { repo.setArchived(id, on) }
    fun saveNote(n: String) = viewModelScope.launch { repo.setNote(id, n) }
    fun setRetention(m: RetentionMode?) = viewModelScope.launch {
        repo.setRetention(id, m)
        when (m) {
            RetentionMode.TRANSCRIPT_ONLY -> repo.deleteAudio(id)
            RetentionMode.SUMMARY_ONLY -> repo.deleteTranscript(id)
            else -> Unit
        }
    }
    fun deleteAudio() = viewModelScope.launch { player.release(); loadedPath = null; repo.deleteAudio(id) }
    fun delete(done: () -> Unit) = viewModelScope.launch { player.release(); withContext(NonCancellable) { ops.delete(id) }; done() }
    fun setLanguage(tag: String?) = viewModelScope.launch { repo.setLanguage(id, tag); processAgain() }

    // Processing
    fun processAgain() = viewModelScope.launch {
        repo.clearJob(id); repo.setStage(id, Stage.QUEUED); scheduler.restart(id)
    }
    fun setMeSpeaker(speaker: Int?) = viewModelScope.launch { repo.setMeSpeaker(id, speaker); resummarise(null) }
    fun regenerate(detailed: Boolean) = viewModelScope.launch { resummarise(detailed) }
    fun editLine(segmentId: Long, text: String) = viewModelScope.launch { repo.editLine(segmentId, text); resummarise(null) }
    fun setLineSpeaker(segmentId: Long, speaker: Int) = viewModelScope.launch { repo.setLineSpeaker(segmentId, speaker); resummarise(null) }

    private suspend fun resummarise(detailed: Boolean?) {
        if (repo.transcript(id).isEmpty()) return
        working.value = true
        try { withContext(Dispatchers.Default + NonCancellable) { processor.summarise(id, detailed ?: state.value.summary?.detailed) } }
        finally { working.value = false }
    }

    // Actions (each needs a tap; nothing is scheduled automatically)
    fun accept(a: ActionItem, dueAt: Long?) = viewModelScope.launch { reminders.accept(a, dueAt) }
    fun snooze(a: ActionItem, until: Long) = viewModelScope.launch { reminders.snooze(a, until) }
    fun complete(a: ActionItem) = viewModelScope.launch { reminders.complete(a) }
    fun dismiss(a: ActionItem) = viewModelScope.launch { reminders.dismiss(a) }
    fun editAction(a: ActionItem, text: String) = viewModelScope.launch { repo.editAction(a.id, text) }
    fun calendarIntent(a: ActionItem) = reminders.calendarIntent(a, state.value.conversation?.title.orEmpty())

    suspend fun exportText(includeTranscript: Boolean): String? {
        val c = repo.conversation(id) ?: return null
        return Briefs.exportText(c.title, c.startedAt, c.zone, repo.transcript(id).map { it.toSegment() }, c.speakerMap, c.contactName,
            repo.observeSummary(id).first(), includeTranscript)
    }

    override fun onCleared() { player.release() }
}
