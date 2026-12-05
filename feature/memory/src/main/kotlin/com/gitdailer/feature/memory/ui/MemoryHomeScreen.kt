package com.gitdailer.feature.memory.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.EmptyState
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SearchField
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SubtitleText
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.data.memory.Conversation
import com.gitdailer.data.memory.Source
import com.gitdailer.feature.memory.R

/** The conversation library: search, filters, open follow-ups, multi-select, record and import. */
@Composable
fun MemoryHomeScreen(
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onRecord: () -> Unit,
    onAsk: () -> Unit,
    onSettings: () -> Unit,
    vm: MemoryHomeViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    MemoryGate(s.locked) { HomeContent(s, vm, onBack, onOpen, onRecord, onAsk, onSettings) }
}

@Composable
private fun HomeContent(
    s: MemoryHomeState, vm: MemoryHomeViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit, onRecord: () -> Unit, onAsk: () -> Unit, onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val colors = DialerTheme.colors
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.import(it) { id -> if (id == null) Toast.makeText(context, R.string.memory_import_failed, Toast.LENGTH_SHORT).show() else onOpen(id) } }
    }
    val selecting = selection.isNotEmpty()

    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
        if (selecting) {
            MemoryTopBar(stringResource(R.string.memory_selected, selection.size), vm::clearSelection, close = true) {
                BareIconButton(DialerIcons.Download, stringResource(if (filter == MemoryFilter.ARCHIVED) R.string.memory_unarchive else R.string.memory_archive), onClick = {
                    vm.archiveSelected(filter != MemoryFilter.ARCHIVED)
                })
                BareIconButton(DialerIcons.Delete, stringResource(R.string.memory_delete), onClick = { confirmDelete = true })
            }
        } else {
            MemoryTopBar(stringResource(R.string.memory_title), onBack) {
                BareIconButton(DialerIcons.Sparkle, stringResource(R.string.memory_ask), onAsk)
                BareIconButton(DialerIcons.Settings, stringResource(R.string.memory_settings), onSettings)
            }
        }
        SearchField(query, { vm.query.value = it }, stringResource(R.string.memory_search))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                MemoryFilter.ALL to R.string.memory_filter_all, MemoryFilter.FAVOURITES to R.string.memory_filter_fav,
                MemoryFilter.CALLS to R.string.memory_filter_calls, MemoryFilter.VOICE_NOTES to R.string.memory_filter_notes,
                MemoryFilter.ARCHIVED to R.string.memory_filter_archived,
            ).forEach { (f, label) -> Chip(stringResource(label), filter == f) { vm.filter.value = f } }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding) {
            if (s.followUps.isNotEmpty() && query.isBlank() && filter == MemoryFilter.ALL) {
                item { SectionHeader(stringResource(R.string.memory_open_items)) }
                item {
                    GroupedSection {
                        s.followUps.forEachIndexed { i, a ->
                            DialerRow(
                                a.text, titleMaxLines = 2,
                                leading = { Icon(DialerIcons.Bell, null, tint = colors.accent, modifier = Modifier.size(22.dp)) },
                                subtitle = { SubtitleText(listOfNotNull(a.contactName, a.dueAt?.let { dayLabel(context, it) }).joinToString(" · ")) },
                                onClick = { onOpen(a.conversationId) },
                            )
                            if (i < s.followUps.lastIndex) RowSeparator(inset = 52.dp)
                        }
                    }
                }
            }
            if (s.loaded && s.items.isEmpty()) {
                item {
                    if (s.total == 0) EmptyState(DialerIcons.Mic, stringResource(R.string.memory_empty_title), stringResource(R.string.memory_empty_body))
                    else EmptyState(DialerIcons.Search, stringResource(R.string.memory_no_results), "")
                }
            }
            if (s.items.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.memory_storage, s.total, bytesLabel(context, s.bytes))) }
                item {
                    GroupedSection {
                        s.items.forEachIndexed { i, c ->
                            ConversationRow(c, c.id in selection,
                                onClick = { if (selecting) vm.toggleSelect(c.id) else onOpen(c.id) },
                                onLongClick = { vm.toggleSelect(c.id) })
                            if (i < s.items.lastIndex) RowSeparator(inset = 68.dp)
                        }
                    }
                }
            }
        }
        if (!selecting) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(stringResource(R.string.memory_record), onRecord, Modifier.weight(1f), icon = DialerIcons.Mic)
                PillButton(stringResource(if (importing) R.string.memory_importing else R.string.memory_import), { pick.launch(arrayOf("audio/*")) },
                    Modifier.weight(1f), style = PillStyle.Soft, icon = DialerIcons.Download, enabled = !importing)
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(stringResource(R.string.memory_delete_confirm_title, selection.size), stringResource(R.string.memory_delete_confirm_body),
            stringResource(R.string.memory_delete), vm::deleteSelected, { confirmDelete = false }, destructive = true)
    }
}

@Composable
internal fun ConversationRow(c: Conversation, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val colors = DialerTheme.colors
    val context = LocalContext.current
    val status = stageLabel(c)
    DialerRow(
        c.title,
        titleMaxLines = 2,
        leading = {
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (selected) colors.accent else colors.accentSoft), contentAlignment = Alignment.Center) {
                Icon(if (selected) DialerIcons.Check else when (c.source) {
                    Source.VOICE_NOTE -> DialerIcons.Mic
                    Source.CALL_MIC, Source.RECORDER_FOLDER -> DialerIcons.Call
                    else -> DialerIcons.Note
                }, null, tint = if (selected) colors.onAccent else colors.accent, modifier = Modifier.size(20.dp))
            }
        },
        subtitle = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (c.processing) { CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 1.5.dp, color = colors.accent); Spacer(Modifier.width(6.dp)) }
                SubtitleText(listOfNotNull(c.contactName?.takeIf { it != c.title }, whenLabel(context, c.startedAt), clock(c.durationMs), status).joinToString(" · "))
            }
        },
        trailing = {
            if (c.favourite) Icon(DialerIcons.Star, null, tint = colors.warning, modifier = Modifier.size(16.dp))
        },
        onClick = onClick,
        onLongClick = onLongClick,
    )
}
