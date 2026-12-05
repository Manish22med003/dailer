package com.gitdailer.feature.memory.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.data.memory.Conversation
import com.gitdailer.data.memory.ContactPolicy
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.data.memory.MemoryFact
import com.gitdailer.domain.memory.Briefs
import com.gitdailer.domain.memory.OpenItem
import com.gitdailer.domain.memory.PreCallBrief
import com.gitdailer.feature.memory.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContactMemoryState(
    val loaded: Boolean = false,
    val conversations: List<Conversation> = emptyList(),
    val facts: List<MemoryFact> = emptyList(),
    val policy: ContactPolicy? = null,
    val brief: PreCallBrief? = null,
)

@HiltViewModel
class ContactMemoryViewModel @Inject constructor(savedState: SavedStateHandle, private val repo: ConversationRepository) : ViewModel() {
    val key: String = savedState.get<String>("key").orEmpty()
    val name: String? = savedState.get<String>("name")?.takeIf { it.isNotBlank() }

    val state: StateFlow<ContactMemoryState> = combine(repo.observeForContact(key), repo.observeFacts(key), repo.observePolicy(key), repo.observeOpenActions()) { convs, facts, policy, _ ->
        val (_, open) = repo.searchCorpus(includeLocked = true)
        val mine: List<OpenItem> = open.filter { it.contactKey == key }
        val last = convs.maxByOrNull { it.startedAt }
        val lastLine = last?.let { repo.summary(it.id)?.executive?.firstOrNull()?.text }
        val brief = Briefs.preCall(convs.map { it.id to it.startedAt }, lastLine, mine, facts.filter { it.confirmed }.map { it.text })
        ContactMemoryState(true, convs.sortedByDescending { it.startedAt }, facts, policy, brief)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactMemoryState())

    fun confirm(f: MemoryFact) = viewModelScope.launch { repo.confirmFact(f.id, key) }
    fun discard(f: MemoryFact) = viewModelScope.launch { repo.deleteFact(f.id) }
    fun add(text: String) = viewModelScope.launch { repo.addFact(key, text) }
    fun setPolicy(p: ContactPolicy) = viewModelScope.launch { repo.setPolicy(p) }
}

/** What Git Dailer remembers about one person: pre-call brief, confirmed facts, suggestions, timeline, privacy. */
@Composable
fun ContactMemoryScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, vm: ContactMemoryViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    MemoryGate(s.policy?.locked == true) { ContactMemoryContent(s, vm, onBack, onOpen) }
}

@Composable
private fun ContactMemoryContent(s: ContactMemoryState, vm: ContactMemoryViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val colors = DialerTheme.colors
    val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
        MemoryTopBar(vm.name ?: stringResource(R.string.memory_contact_title), onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding) {
            val b = s.brief
            if (b != null && !b.isEmpty) {
                item { SectionHeader(stringResource(R.string.memory_brief)) }
                item { BriefCard(b, onOpen) }
            }
            val suggested = s.facts.filter { !it.confirmed }
            val confirmed = s.facts.filter { it.confirmed }
            item { SectionHeader(stringResource(R.string.memory_facts)) }
            item {
                GroupedSection {
                    confirmed.forEachIndexed { i, f ->
                        DialerRow(f.text, titleMaxLines = 4, onClick = f.conversationId?.let { id -> { onOpen(id) } },
                            onLongClick = { vm.discard(f) })
                        if (i < confirmed.lastIndex) RowSeparator(inset = 16.dp)
                    }
                    if (confirmed.isNotEmpty()) RowSeparator(inset = 16.dp)
                    DialerRow(stringResource(R.string.memory_add_fact), titleColor = colors.accent, onClick = { adding = true })
                }
            }
            if (suggested.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.memory_suggested)) }
                item {
                    GroupedSection {
                        suggested.forEachIndexed { i, f ->
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Text(f.text, style = DialerTheme.typography.body, color = colors.textPrimary)
                                Text(whenLabel(context, f.sourceAt), style = DialerTheme.typography.caption, color = colors.textTertiary)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Chip(stringResource(R.string.memory_confirm), true) { vm.confirm(f) }
                                    Chip(stringResource(R.string.memory_reject), false) { vm.discard(f) }
                                    f.conversationId?.let { id -> Chip(stringResource(R.string.memory_from_transcript), false) { onOpen(id) } }
                                }
                            }
                            if (i < suggested.lastIndex) RowSeparator(inset = 16.dp)
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.memory_timeline)) }
            item {
                GroupedSection {
                    if (s.loaded && s.conversations.isEmpty()) DialerRow(stringResource(R.string.memory_contact_empty), titleColor = colors.textSecondary)
                    s.conversations.forEachIndexed { i, c ->
                        ConversationRow(c, false, onClick = { onOpen(c.id) })
                        if (i < s.conversations.lastIndex) RowSeparator(inset = 68.dp)
                    }
                }
            }
            s.policy?.let { p ->
                item { SectionHeader(stringResource(R.string.memory_privacy)) }
                item {
                    GroupedSection {
                        SettingsToggleRow(stringResource(R.string.memory_lock_contact), p.locked, { vm.setPolicy(p.copy(locked = it)) }, icon = DialerIcons.Lock, iconTint = colors.accent)
                        RowSeparator(inset = 60.dp)
                        SettingsToggleRow(stringResource(R.string.memory_exclude_ai), p.excludeFromAi, { vm.setPolicy(p.copy(excludeFromAi = it)) }, icon = DialerIcons.Sparkle, iconTint = colors.accent)
                        RowSeparator(inset = 60.dp)
                        SettingsToggleRow(stringResource(R.string.memory_never_record), p.neverRecord, { vm.setPolicy(p.copy(neverRecord = it)) }, icon = DialerIcons.Mic, iconTint = colors.danger)
                    }
                }
            }
        }
    }
    if (adding) TextInputDialog(stringResource(R.string.memory_add_fact), "", { adding = false }, singleLine = false) { vm.add(it) }
}

/** The pre-call brief, also used on the contact page. */
@Composable
fun BriefCard(b: PreCallBrief, onOpen: (Long) -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(colors.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        b.lastTalkAt?.let { Text(stringResource(R.string.memory_last_talk, relativeLabel(it)), style = DialerTheme.typography.footnote, color = colors.textSecondary) }
        b.lastSummary?.let { Text(it, style = DialerTheme.typography.body, color = colors.textPrimary) }
        if (b.theyOwe.isNotEmpty()) {
            Text(stringResource(R.string.memory_they_owe), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
            b.theyOwe.take(3).forEach { Text("• ${it.text}", style = DialerTheme.typography.body, color = colors.textPrimary) }
        }
        if (b.iOwe.isNotEmpty()) {
            Text(stringResource(R.string.memory_you_owe), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
            b.iOwe.take(3).forEach { Text("• ${it.text}", style = DialerTheme.typography.body, color = colors.textPrimary) }
        }
        b.facts.take(3).forEach { Text("• $it", style = DialerTheme.typography.body, color = colors.textSecondary) }
    }
}
