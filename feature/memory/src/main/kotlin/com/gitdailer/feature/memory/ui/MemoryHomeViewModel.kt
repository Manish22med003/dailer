package com.gitdailer.feature.memory.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.recording.AudioImportManager
import com.gitdailer.data.memory.ActionItem
import com.gitdailer.data.memory.Conversation
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.data.memory.MemorySettings
import com.gitdailer.data.memory.Source
import com.gitdailer.domain.memory.ActionStatus
import com.gitdailer.domain.memory.ConversationSearch
import com.gitdailer.feature.memory.pipeline.MemoryOps
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class MemoryFilter { ALL, FAVOURITES, CALLS, VOICE_NOTES, ARCHIVED }

data class MemoryHomeState(
    val loaded: Boolean = false,
    val items: List<Conversation> = emptyList(),
    val total: Int = 0,
    val bytes: Long = 0,
    val followUps: List<ActionItem> = emptyList(),
    val toReview: Int = 0,
    val locked: Boolean = false,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class MemoryHomeViewModel @Inject constructor(
    private val repo: ConversationRepository,
    private val importer: AudioImportManager,
    private val ops: MemoryOps,
    settings: MemorySettings,
) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(MemoryFilter.ALL)
    val selection = MutableStateFlow<Set<Long>>(emptySet())
    val importing = MutableStateFlow(false)

    /** Conversation ids whose transcript, summary, notes or actions match the query (searched on the device). */
    private val textMatches = query.debounce(250).mapLatest { q ->
        if (q.trim().length < 2) null
        else runCatching {
            val (docs, _) = repo.searchCorpus()
            ConversationSearch(docs).search(q, limit = 200).map { it.doc.conversationId }.toSet()
        }.getOrDefault(emptySet())
    }

    val state: StateFlow<MemoryHomeState> = combine(
        repo.observeConversations(), repo.observeOpenActions(), repo.observeAudioBytes(), combine(query, filter, textMatches) { q, f, m -> Triple(q, f, m) }, settings.flow,
    ) { all, open, bytes, (q, f, matches), prefs ->
        val needle = q.trim().lowercase()
        val visible = all.filter { c ->
            when (f) {
                MemoryFilter.ALL -> !c.archived
                MemoryFilter.FAVOURITES -> c.favourite && !c.archived
                MemoryFilter.CALLS -> !c.archived && (c.source == Source.CALL_MIC || c.source == Source.RECORDER_FOLDER || c.contactKey != null)
                MemoryFilter.VOICE_NOTES -> !c.archived && c.source == Source.VOICE_NOTE
                MemoryFilter.ARCHIVED -> c.archived
            }
        }.filter { c ->
            needle.isEmpty() || c.title.lowercase().contains(needle) || c.contactName?.lowercase()?.contains(needle) == true ||
                c.note?.lowercase()?.contains(needle) == true || c.number?.filter(Char::isDigit)?.let { d -> needle.any(Char::isDigit) && d.contains(needle.filter(Char::isDigit)) } == true ||
                (matches != null && c.id in matches)
        }.sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.startedAt })
        MemoryHomeState(
            loaded = true, items = visible, total = all.size, bytes = bytes,
            followUps = open.filter { it.status != ActionStatus.PROPOSED }.take(5),
            toReview = open.count { it.status == ActionStatus.PROPOSED },
            locked = prefs.lockEnabled,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MemoryHomeState())

    fun toggleSelect(id: Long) { selection.value = selection.value.let { if (id in it) it - id else it + id } }
    fun clearSelection() { selection.value = emptySet() }

    fun archiveSelected(archive: Boolean) = viewModelScope.launch {
        selection.value.forEach { repo.setArchived(it, archive) }; clearSelection()
    }

    fun deleteSelected() = viewModelScope.launch {
        selection.value.forEach { ops.delete(it) }; clearSelection()
    }

    fun import(uri: Uri, done: (Long?) -> Unit) = viewModelScope.launch {
        importing.value = true
        val id = runCatching { importer.import(uri, Source.IMPORT) }.getOrNull()
        importing.value = false
        done(id)
    }
}
