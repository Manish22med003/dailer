package com.gitdailer.feature.memory.ui

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.Banner
import com.gitdailer.core.designsystem.component.BannerTone
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SegmentedControl
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.ui.ActionSheet
import com.gitdailer.core.ui.SheetAction
import com.gitdailer.data.memory.ActionItem
import com.gitdailer.data.memory.Conversation
import com.gitdailer.data.memory.Stage
import com.gitdailer.data.memory.TranscriptLine
import com.gitdailer.domain.memory.ActionKind
import com.gitdailer.domain.memory.ActionStatus
import com.gitdailer.domain.memory.Cited
import com.gitdailer.domain.memory.ConversationSummary
import com.gitdailer.domain.memory.Party
import com.gitdailer.domain.memory.RetentionMode
import com.gitdailer.domain.memory.SummaryOrigin
import com.gitdailer.domain.memory.UNCERTAIN_BELOW
import com.gitdailer.feature.memory.pipeline.MemoryProcessor
import com.gitdailer.feature.memory.pipeline.MemoryReminders
import com.gitdailer.feature.memory.R
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** One conversation: player, summary A–K, transcript, actions, notes. */
@Composable
fun ConversationScreen(onBack: () -> Unit, onSettings: () -> Unit = {}, vm: ConversationViewModel = hiltViewModel()) {
    // Deleting closes the screen from two places (the delete callback and the vanished row): leave only once.
    val leave = androidx.compose.runtime.remember(onBack) { var left = false; { if (!left) { left = true; onBack() } } }
    ConversationScreenBody(leave, onSettings, vm)
}

@Composable
private fun ConversationScreenBody(onBack: () -> Unit, onSettings: () -> Unit, vm: ConversationViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.loaded, s.conversation) { if (s.loaded && s.conversation == null) onBack() }
    // Stop playback when the screen is left (another screen, Home, or the phone locks).
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) vm.pause() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    MemoryGate(s.locked) { s.conversation?.let { ConversationContent(s, it, vm, onBack, onSettings) } }
}

private enum class Sheet { NONE, MORE, RETENTION, LANGUAGE }

@Composable
private fun ConversationContent(s: ConversationState, c: Conversation, vm: ConversationViewModel, onBack: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val colors = DialerTheme.colors
    val scope = rememberCoroutineScope()
    val playback by vm.playback.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmExport by remember { mutableStateOf(false) }
    var confirmAudio by remember { mutableStateOf(false) }
    val res = androidx.compose.ui.platform.LocalResources.current
    var audioMime by remember { mutableStateOf("audio/aac") }
    val saveAudio = androidx.activity.compose.rememberLauncherForActivityResult(
        object : androidx.activity.result.contract.ActivityResultContracts.CreateDocument("audio/*") {
            override fun createIntent(context: android.content.Context, input: String) = super.createIntent(context, input).setType(audioMime)
        }) { uri ->
        if (uri != null) vm.saveAudio(uri) { ok ->
            android.widget.Toast.makeText(context, res.getString(if (ok) R.string.memory_audio_saved else R.string.memory_audio_save_failed), android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val names = speakerNames(c)
    val them = c.contactName ?: stringResource(R.string.memory_them)
    val pickContact = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickContact()) { it?.let(vm::linkContact) }

    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
        MemoryTopBar("", onBack) {
            BareIconButton(if (c.favourite) DialerIcons.Star else DialerIcons.StarOutline,
                stringResource(if (c.favourite) R.string.memory_unfavourite else R.string.memory_favourite), onClick = { vm.setFavourite(!c.favourite) })
            BareIconButton(DialerIcons.More, stringResource(R.string.memory_more), onClick = { sheet = Sheet.MORE })
        }
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding) {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    Text(c.title, style = DialerTheme.typography.title, color = colors.textPrimary)
                    Text(listOfNotNull(sourceLabel(c.source), dayLabel(context, c.startedAt), clock(c.durationMs)).joinToString(" · "),
                        style = DialerTheme.typography.footnote, color = colors.textSecondary)
                }
            }
            item {
                if (c.hasAudio) PlayerCard(playback, c.waveform, c.durationMs, vm::toggle, vm::seekTo, vm::skip, vm::setSpeed)
                else Text(stringResource(R.string.memory_no_audio), style = DialerTheme.typography.footnote, color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            if (c.interrupted) item { Banner(DialerIcons.Warning, stringResource(R.string.memory_interrupted), tone = BannerTone.Warning) }
            item { StageCard(c, vm::processAgain, onSettings) }
            if (c.speakers >= 2 && c.meSpeaker == null && s.transcript.isNotEmpty()) item { WhichVoice(c, names, vm::setMeSpeaker) }
            item {
                Spacer(Modifier.height(8.dp))
                SegmentedControl(listOf(stringResource(R.string.memory_tab_summary), stringResource(R.string.memory_tab_transcript),
                    stringResource(R.string.memory_tab_actions), stringResource(R.string.memory_tab_notes)), tab, { tab = it })
                Spacer(Modifier.height(4.dp))
            }
            when (tab) {
                0 -> summaryTab(s, c, names, them, vm)
                1 -> transcriptTab(s.transcript, c, names, playback.positionMs.takeIf { playback.playing }, vm)
                2 -> actionsTab(s.actions, vm)
                else -> item { NotesEditor(c.note.orEmpty(), vm::saveNote) }
            }
        }
    }

    when (sheet) {
        Sheet.MORE -> ActionSheet(c.title, actions = listOfNotNull(
            SheetAction(stringResource(R.string.memory_rename), DialerIcons.Edit) { renaming = true },
            SheetAction(stringResource(if (c.pinned) R.string.memory_unpin else R.string.memory_pin), DialerIcons.Sort) { vm.setPinned(!c.pinned) },
            SheetAction(stringResource(if (c.archived) R.string.memory_unarchive else R.string.memory_archive), DialerIcons.Download) { vm.setArchived(!c.archived) },
            SheetAction(stringResource(R.string.memory_link_contact), DialerIcons.Person) { runCatching { pickContact.launch(null) } },
            SheetAction(stringResource(R.string.memory_export_text), DialerIcons.Share) { confirmExport = true },
            if (c.hasAudio) SheetAction(stringResource(R.string.memory_save_audio), DialerIcons.Download) { confirmAudio = true } else null,
            SheetAction(stringResource(R.string.memory_language), DialerIcons.Globe) { sheet = Sheet.LANGUAGE },
            SheetAction(stringResource(R.string.memory_retention), DialerIcons.Privacy) { sheet = Sheet.RETENTION },
            if (c.hasAudio) SheetAction(stringResource(R.string.memory_delete_audio), DialerIcons.Delete, destructive = true) { vm.deleteAudio() } else null,
            SheetAction(stringResource(R.string.memory_delete), DialerIcons.Delete, destructive = true) { confirmDelete = true },
        ), onDismiss = { if (sheet == Sheet.MORE) sheet = Sheet.NONE })
        Sheet.RETENTION -> ActionSheet(stringResource(R.string.memory_retention), actions = listOf(
            SheetAction(stringResource(R.string.memory_retention_default), DialerIcons.Settings) { vm.setRetention(null) },
            SheetAction(stringResource(R.string.memory_ret_keep_one), DialerIcons.Lock) { vm.setRetention(RetentionMode.KEEP_ALL) },
            SheetAction(stringResource(R.string.memory_ret_transcript_one), DialerIcons.Note, destructive = c.hasAudio) { vm.setRetention(RetentionMode.TRANSCRIPT_ONLY) },
            SheetAction(stringResource(R.string.memory_ret_summary_one), DialerIcons.Delete, destructive = true) { vm.setRetention(RetentionMode.SUMMARY_ONLY) },
        ), onDismiss = { if (sheet == Sheet.RETENTION) sheet = Sheet.NONE })
        Sheet.LANGUAGE -> ActionSheet(stringResource(R.string.memory_language), actions = LANGUAGES.map { (tag, label) ->
            SheetAction(label ?: stringResource(R.string.memory_language_auto), if (c.language == tag) DialerIcons.Check else DialerIcons.Globe) { vm.setLanguage(tag) }
        }, onDismiss = { if (sheet == Sheet.LANGUAGE) sheet = Sheet.NONE })
        Sheet.NONE -> Unit
    }
    if (renaming) TextInputDialog(stringResource(R.string.memory_rename), c.title, { renaming = false }) { vm.rename(it) }
    if (confirmDelete) ConfirmDialog(stringResource(R.string.memory_delete_one_title), stringResource(R.string.memory_delete_confirm_body),
        stringResource(R.string.memory_delete), { vm.delete(onBack) }, { confirmDelete = false }, destructive = true)
    if (confirmAudio) ConfirmDialog(stringResource(R.string.memory_export_warning_title), stringResource(R.string.memory_save_audio_body),
        stringResource(R.string.memory_save_audio), {
            scope.launch {
                val (name, mime) = vm.audioFileInfo() ?: return@launch
                audioMime = mime
                runCatching { saveAudio.launch(name) }
            }
        }, { confirmAudio = false })
    if (confirmExport) ConfirmDialog(stringResource(R.string.memory_export_warning_title), stringResource(R.string.memory_export_warning_body),
        stringResource(R.string.memory_export_text), {
            scope.launch {
                val text = vm.exportText(includeTranscript = true) ?: return@launch
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, c.title).putExtra(Intent.EXTRA_TEXT, text), null))
            }
        }, { confirmExport = false })
}

/** Languages the recogniser is asked for; Hinglish is transcribed with the Indian English model. */
internal val LANGUAGES = listOf<Pair<String?, String?>>(null to null, "en-IN" to "English (India) · Hinglish", "hi-IN" to "हिन्दी", "en-US" to "English (US)", "en-GB" to "English (UK)", "te-IN" to "తెలుగు", "gu-IN" to "ગુજરાતી")

@Composable
private fun speakerNames(c: Conversation): (Int) -> String {
    val me = stringResource(R.string.memory_me)
    val them = c.contactName ?: stringResource(R.string.memory_them)
    val unknown = stringResource(R.string.memory_unknown_speaker)
    return { sp ->
        when {
            c.meSpeaker == sp -> me
            c.meSpeaker != null && c.speakers == 2 -> them
            else -> unknown.replace("%1\$d", (sp + 1).toString())
        }
    }
}

@Composable
private fun StageCard(c: Conversation, onRetry: () -> Unit, onSettings: () -> Unit) {
    val colors = DialerTheme.colors
    val label = stageLabel(c) ?: return
    val body = when (c.stage) {
        Stage.UNSUPPORTED -> stringResource(if (c.stageDetail == "language") R.string.memory_language_body else R.string.memory_unsupported_body)
        Stage.NO_SPEECH -> stringResource(R.string.memory_nospeech_body)
        Stage.FAILED -> stringResource(if (c.stageDetail == MemoryProcessor.TRANSCRIBE_FAILED) R.string.memory_transcribe_failed_body else R.string.memory_failed_body)
        else -> stringResource(R.string.memory_processing_body)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp))
        .background(if (c.processing) colors.accentSoft else colors.warningSoft).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (c.processing) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accent); Spacer(Modifier.width(10.dp)) }
            else { Icon(DialerIcons.Info, null, tint = colors.warning, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(10.dp)) }
            Text(label, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
        }
        Spacer(Modifier.height(4.dp))
        Text(body, style = DialerTheme.typography.footnote, color = colors.textSecondary)
        if (!c.processing && c.hasAudio) {
            Spacer(Modifier.height(10.dp))
            PillButton(stringResource(R.string.memory_process_again), onRetry, style = PillStyle.Soft)
        }
        if (!c.processing && c.stageDetail == MemoryProcessor.TRANSCRIBE_FAILED) {
            Spacer(Modifier.height(8.dp))
            PillButton(stringResource(R.string.memory_get_speech_model), onSettings, style = PillStyle.Soft, icon = DialerIcons.Download)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhichVoice(c: Conversation, names: (Int) -> String, onPick: (Int) -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(colors.surface).padding(16.dp)) {
        Text(stringResource(R.string.memory_which_voice), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
        Text(stringResource(R.string.memory_which_voice_body), style = DialerTheme.typography.footnote, color = colors.textSecondary)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (0 until c.speakers).forEach { sp -> Chip(names(sp), false) { onPick(sp) } }
        }
    }
}

private fun LazyListScope.summaryTab(s: ConversationState, c: Conversation, names: (Int) -> String, them: String, vm: ConversationViewModel) {
    val sum = s.summary
    item {
        val colors = DialerTheme.colors
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(stringResource(R.string.memory_concise), sum?.detailed == false) { if (sum?.detailed != false) vm.regenerate(false) }
            Chip(stringResource(R.string.memory_detailed), sum?.detailed == true) { if (sum?.detailed != true) vm.regenerate(true) }
            Spacer(Modifier.weight(1f))
            if (s.working) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.accent)
            else if (s.transcript.isNotEmpty()) Text(stringResource(R.string.memory_regenerate), style = DialerTheme.typography.footnote, color = colors.accent,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { vm.regenerate(sum?.detailed ?: false) }.padding(8.dp))
        }
    }
    if (sum == null || sum.isEmpty) {
        item { Empty(stringResource(R.string.memory_summary_empty)) }
        return
    }
    item {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (sum.origin == SummaryOrigin.ON_DEVICE_AI) DialerIcons.Sparkle else DialerIcons.Note, null, tint = DialerTheme.colors.accent, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (sum.origin == SummaryOrigin.ON_DEVICE_AI) R.string.memory_summary_ai else R.string.memory_summary_extracted),
                style = DialerTheme.typography.caption, color = DialerTheme.colors.textSecondary)
        }
    }
    citedSection(R.string.memory_sec_a, null, sum.executive, vm)
    if (sum.topics.isNotEmpty()) {
        item { SectionHeader(stringResource(R.string.memory_sec_b)) }
        item {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sum.topics.forEach { Chip(it, false) }
            }
        }
    }
    citedSection(R.string.memory_sec_c, null, sum.important, vm)
    citedSection(R.string.memory_sec_d, null, sum.decisions, vm)
    citedSection(R.string.memory_sec_e, null, sum.myCommitments, vm)
    citedSection(R.string.memory_sec_f, them, sum.theirCommitments, vm)
    citedSection(R.string.memory_sec_g, null, sum.questions, vm)
    citedSection(R.string.memory_sec_h, null, sum.unresolved, vm)
    citedSection(R.string.memory_sec_i, null, sum.datesAndNumbers, vm)
    citedSection(R.string.memory_sec_j, null, sum.nextSteps, vm)
    sum.followUp?.let { f ->
        item { SectionHeader(stringResource(R.string.memory_sec_k)) }
        item {
            var editing by remember { mutableStateOf(false) }
            if (editing) TextInputDialog(stringResource(R.string.memory_edit_summary), f, { editing = false }, singleLine = false) { t -> vm.editFollowUp(t) }
            GroupedSection { Text(f, style = DialerTheme.typography.body, color = DialerTheme.colors.textPrimary, modifier = Modifier.fillMaxWidth().clickable { editing = true }.padding(16.dp)) }
        }
    }
}

private fun LazyListScope.citedSection(title: Int, arg: String?, items: List<Cited>, vm: ConversationViewModel) {
    if (items.isEmpty()) return
    item { SectionHeader(if (arg != null) stringResource(title, arg) else stringResource(title)) }
    item {
        GroupedSection {
            items.forEachIndexed { i, it ->
                var editing by remember { mutableStateOf(false) }
                if (editing) TextInputDialog(stringResource(R.string.memory_edit_summary), it.text, { editing = false }, singleLine = false) { t -> vm.editSummaryItem(it, t) }
                @OptIn(ExperimentalFoundationApi::class)
                Row(Modifier.fillMaxWidth().combinedClickable(onClick = { vm.playFrom(it.startMs) }, onLongClick = { editing = true }).padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text("•", style = DialerTheme.typography.body, color = DialerTheme.colors.accent)
                    Spacer(Modifier.width(10.dp))
                    Text(it.text, style = DialerTheme.typography.body, color = DialerTheme.colors.textPrimary, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(clock(it.startMs), style = DialerTheme.typography.caption, color = DialerTheme.colors.accent)
                }
                if (i < items.lastIndex) RowSeparator(inset = 16.dp)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.transcriptTab(lines: List<TranscriptLine>, c: Conversation, names: (Int) -> String, playingAt: Long?, vm: ConversationViewModel) {
    if (lines.isEmpty()) { item { Empty(stringResource(R.string.memory_transcript_empty)) }; return }
    items(lines, key = { it.id }) { l ->
        val colors = DialerTheme.colors
        var menu by remember { mutableStateOf(false) }
        var editing by remember { mutableStateOf(false) }
        var speakerPick by remember { mutableStateOf(false) }
        val active = playingAt != null && playingAt in l.startMs until l.endMs
        val uncertain = (l.confidence ?: 1f) < UNCERTAIN_BELOW
        Column(
            Modifier.fillMaxWidth().background(if (active) colors.accentSoft else colors.background)
                .combinedClickable(onClick = { if (c.hasAudio) vm.playFrom(l.startMs, l.endMs) }, onLongClick = { menu = true })
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(names(l.speaker), style = DialerTheme.typography.footnote, color = if (c.meSpeaker == l.speaker) colors.accent else colors.textPrimary)
                if (l.speakerConfidence < UNCERTAIN_BELOW && c.speakers > 1) Text(" ?", style = DialerTheme.typography.footnote, color = colors.textTertiary)
                Spacer(Modifier.width(8.dp))
                Text(clock(l.startMs), style = DialerTheme.typography.caption, color = colors.textTertiary)
                if (uncertain) { Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.memory_uncertain), style = DialerTheme.typography.caption, color = colors.warning) }
            }
            Text(l.text, style = DialerTheme.typography.body.copy(fontStyle = if (l.edited) FontStyle.Italic else FontStyle.Normal),
                color = if (uncertain) colors.textSecondary else colors.textPrimary)
        }
        if (menu) ActionSheet(null, actions = listOfNotNull(
            if (c.hasAudio) SheetAction(stringResource(R.string.memory_play_line), DialerIcons.Resume) { vm.playFrom(l.startMs) } else null,
            SheetAction(stringResource(R.string.memory_edit_line), DialerIcons.Edit) { editing = true },
            if (c.speakers > 1) SheetAction(stringResource(R.string.memory_change_speaker), DialerIcons.Person) { speakerPick = true } else null,
        ), onDismiss = { menu = false })
        if (editing) TextInputDialog(stringResource(R.string.memory_edit_line), l.text, { editing = false }, singleLine = false) { vm.editLine(l.id, it) }
        if (speakerPick) ActionSheet(stringResource(R.string.memory_change_speaker), actions = (0 until c.speakers).map { sp ->
            SheetAction(names(sp), if (sp == l.speaker) DialerIcons.Check else DialerIcons.Person) { vm.setLineSpeaker(l.id, sp) }
        }, onDismiss = { speakerPick = false })
    }
}

private fun LazyListScope.actionsTab(actions: List<ActionItem>, vm: ConversationViewModel) {
    if (actions.isEmpty()) { item { Empty(stringResource(R.string.memory_actions_empty)) }; return }
    item {
        Text(stringResource(R.string.memory_actions_hint), style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
    }
    items(actions, key = { it.id }) { a -> ActionCard(a, vm) }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun ActionCard(a: ActionItem, vm: ConversationViewModel) {
    val colors = DialerTheme.colors
    val context = LocalContext.current
    var pickDate by remember { mutableStateOf(false) }
    var snooze by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    if (editing) TextInputDialog(stringResource(R.string.memory_edit_action), a.text, { editing = false }, singleLine = false) { vm.editAction(a, it) }
    val obligation = a.kind == ActionKind.COMMITMENT || a.kind == ActionKind.REQUEST
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(colors.surface)
        .combinedClickable(onClick = { vm.playFrom(a.startMs) }, onLongClick = { editing = true }).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(stringResource(when (a.kind) {
                ActionKind.COMMITMENT -> R.string.memory_kind_commitment
                ActionKind.REQUEST -> R.string.memory_kind_request
                ActionKind.SUGGESTION -> R.string.memory_kind_suggestion
                ActionKind.DECISION -> R.string.memory_kind_decision
                ActionKind.QUESTION -> R.string.memory_kind_question
            }), obligation)
            if (obligation) Text(when (a.owner) {
                Party.ME -> stringResource(R.string.memory_owner_me)
                Party.THEM -> a.contactName ?: stringResource(R.string.memory_them)
                Party.UNKNOWN -> stringResource(R.string.memory_owner_unknown)
            }, style = DialerTheme.typography.footnote, color = colors.textSecondary)
            if (a.confidence < UNCERTAIN_BELOW) Text(stringResource(R.string.memory_uncertain), style = DialerTheme.typography.caption, color = colors.warning)
            Spacer(Modifier.weight(1f))
            Text(clock(a.startMs), style = DialerTheme.typography.caption, color = colors.accent)
        }
        Spacer(Modifier.height(6.dp))
        Text(a.text, style = DialerTheme.typography.body, color = if (a.status == ActionStatus.DONE || a.status == ActionStatus.DISMISSED) colors.textTertiary else colors.textPrimary)
        when {
            a.dueAmbiguous && a.status == ActionStatus.PROPOSED -> Text(stringResource(R.string.memory_ambiguous, a.duePhrase.orEmpty()), style = DialerTheme.typography.footnote, color = colors.warning)
            a.dueAt != null -> Text(stringResource(R.string.memory_due, dayLabel(context, a.dueAt!!)), style = DialerTheme.typography.footnote, color = colors.textSecondary)
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (a.status) {
                ActionStatus.PROPOSED -> {
                    if (obligation || a.kind == ActionKind.SUGGESTION) {
                        if (a.dueAt != null && !a.dueAmbiguous && a.dueAt!! > System.currentTimeMillis()) Chip(stringResource(R.string.memory_accept), true) { vm.accept(a, a.dueAt) }
                        Chip(stringResource(R.string.memory_pick_time), a.dueAmbiguous || a.dueAt == null) { pickDate = true }
                        Chip(stringResource(R.string.memory_accept_nodate), false) { vm.track(a) }
                    }
                    Chip(stringResource(R.string.memory_dismiss), false) { vm.dismiss(a) }
                }
                ActionStatus.ACCEPTED, ActionStatus.SNOOZED -> {
                    Text(stringResource(if (a.status == ActionStatus.SNOOZED) R.string.memory_status_snoozed else R.string.memory_status_accepted),
                        style = DialerTheme.typography.footnote, color = colors.accent, modifier = Modifier.padding(vertical = 7.dp))
                    Chip(stringResource(R.string.memory_done), true) { vm.complete(a) }
                    Chip(stringResource(R.string.memory_snooze), false) { snooze = true }
                    Chip(stringResource(R.string.memory_reschedule), false) { pickDate = true }
                    Chip(stringResource(R.string.memory_calendar), false) { runCatching { context.startActivity(vm.calendarIntent(a)) } }
                }
                ActionStatus.DONE -> Text(stringResource(R.string.memory_status_done), style = DialerTheme.typography.footnote, color = colors.textSecondary)
                ActionStatus.DISMISSED -> Text(stringResource(R.string.memory_status_dismissed), style = DialerTheme.typography.footnote, color = colors.textSecondary)
            }
        }
    }
    if (snooze) {
        val nineAm = { days: Long -> LocalDate.now().plusDays(days).atTime(LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        ActionSheet(stringResource(R.string.memory_snooze), actions = listOf(
            SheetAction(stringResource(R.string.memory_snooze_1d), DialerIcons.Reminder) { vm.snooze(a, nineAm(1)) },
            SheetAction(stringResource(R.string.memory_snooze_3d), DialerIcons.Reminder) { vm.snooze(a, nineAm(3)) },
            SheetAction(stringResource(R.string.memory_snooze_1w), DialerIcons.Reminder) { vm.snooze(a, nineAm(7)) },
        ), onDismiss = { snooze = false })
    }
    if (pickDate) {
        // The picker works in UTC days: only today and later can be picked, as a reminder in the past never fires.
        val todayUtc = remember { LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
        val initial = maxOf(a.dueAt ?: (System.currentTimeMillis() + 86_400_000L), todayUtc)
        val state = rememberDatePickerState(initialSelectedDateMillis = initial, selectableDates = remember(todayUtc) {
            object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtc }
        })
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(enabled = state.selectedDateMillis != null, onClick = {
                    pickDate = false
                    // DatePicker returns UTC midnight of the chosen day; remind at 10:00 local that day
                    // (today: 10:00 or an hour from now, whichever is later).
                    val date = java.time.Instant.ofEpochMilli(state.selectedDateMillis!!).atZone(ZoneOffset.UTC).toLocalDate()
                    MemoryReminders.reminderTimeFor(date, ZonedDateTime.now())?.let { vm.accept(a, it) }
                }) { Text(stringResource(R.string.memory_accept)) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(stringResource(R.string.memory_cancel)) } },
        ) { DatePicker(state) }
    }
}

@Composable
private fun NotesEditor(initial: String, onSave: (String) -> Unit) {
    var text by rememberSaveable(initial) { mutableStateOf(initial) }
    Column(Modifier.padding(16.dp)) {
        OutlinedTextField(text, { text = it }, placeholder = { Text(stringResource(R.string.memory_note_hint)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp))
        Spacer(Modifier.height(10.dp))
        PillButton(stringResource(R.string.memory_save), { onSave(text) }, enabled = text != initial)
    }
}

@Composable
private fun Empty(text: String) {
    Text(text, style = DialerTheme.typography.body, color = DialerTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp))
}
