package com.gitdailer.feature.calls.minutes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.feature.calls.R

/** Minutes from a call recording made by the phone's own recorder: summary, actions, who said what. */
@Composable
fun MinutesScreen(onClose: () -> Unit, vm: MinutesViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = DialerTheme.colors
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::start) }
    val dateLabel = s.person?.date?.takeIf { it > 0 }?.let {
        DateUtils.formatDateTime(context, it, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)
    } ?: s.fileName.orEmpty()
    val name = s.person?.name ?: stringResource(R.string.minutes_them)

    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BareIconButton(DialerIcons.Close, stringResource(R.string.note_close), onClose)
            Text(stringResource(R.string.minutes_title), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(48.dp))
        }
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
            if (s.person != null || s.fileName != null) item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(name, style = DialerTheme.typography.title, color = colors.textPrimary)
                    if (dateLabel.isNotBlank()) Text(dateLabel, style = DialerTheme.typography.footnote, color = colors.textSecondary)
                }
            }
            when (s.phase) {
                MinutesPhase.PICK -> item { Intro(s.supported) { pick.launch(arrayOf("audio/*")) } }
                MinutesPhase.WORKING -> item { Working(s) }
                MinutesPhase.ERROR -> item {
                    Message(
                        stringResource(when (s.error) {
                            MinutesError.UNSUPPORTED -> R.string.minutes_err_unsupported
                            MinutesError.UNREADABLE -> R.string.minutes_err_unreadable
                            MinutesError.NO_SPEECH -> R.string.minutes_err_no_speech
                            else -> R.string.minutes_err_failed
                        }),
                    ) { pick.launch(arrayOf("audio/*")) }
                }
                MinutesPhase.READY -> {}
            }
            if (s.person == null && s.candidates.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.minutes_which_call)) }
                item {
                    GroupedSection {
                        s.candidates.forEachIndexed { i, e ->
                            Column(Modifier.fillMaxWidth().clickable { vm.choose(e) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Text(e.cachedName ?: e.number, style = DialerTheme.typography.body, color = colors.textPrimary)
                                Text(DateUtils.formatDateTime(context, e.date, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL) +
                                    " · " + DateUtils.formatElapsedTime(e.durationSeconds), style = DialerTheme.typography.caption, color = colors.textSecondary)
                            }
                            if (i < s.candidates.lastIndex) RowSeparator(inset = 16.dp)
                        }
                    }
                }
            }
            val m = s.minutes
            if (m != null) {
                m.summary?.let { summary ->
                    item { SectionHeader(stringResource(R.string.minutes_summary)) }
                    item {
                        GroupedSection {
                            Column(Modifier.padding(16.dp)) {
                                Text(summary, style = DialerTheme.typography.body, color = colors.textPrimary)
                                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(DialerIcons.Sparkle, null, tint = colors.accent, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.minutes_by_ai), style = DialerTheme.typography.caption, color = colors.textSecondary)
                                }
                            }
                        }
                    }
                }
                if (m.actions.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.minutes_actions)) }
                    item { GroupedSection { m.actions.forEach { a -> Text("• $a", style = DialerTheme.typography.body, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) } } }
                }
                if (s.followUps.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.minutes_followups)) }
                    itemsIndexed(s.followUps) { i, sf ->
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.accentSoft)
                                .clickable(role = Role.Switch) { vm.toggleFollowUp(i) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(DialerIcons.Bell, null, tint = colors.accent, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.note_followup_title, sf.f.reason), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
                                Text(DateUtils.formatDateTime(context, sf.f.dueAt, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL),
                                    style = DialerTheme.typography.footnote, color = colors.textSecondary)
                            }
                            Switch(sf.on, { vm.toggleFollowUp(i) }, colors = SwitchDefaults.colors(checkedTrackColor = colors.accent, checkedThumbColor = Color.White, checkedBorderColor = colors.accent))
                        }
                    }
                }
                item {
                    SectionHeader(stringResource(R.string.minutes_transcript))
                    Text(stringResource(if (m.speakersGuessed) R.string.minutes_guessed else R.string.minutes_exact),
                        style = DialerTheme.typography.caption, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 20.dp))
                }
                itemsIndexed(m.turns) { i, t ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp), horizontalArrangement = if (t.mine) Arrangement.End else Arrangement.Start) {
                        Column(
                            Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(16.dp))
                                .background(if (t.mine) colors.accentSoft else colors.surface)
                                .clickable { vm.toggleSpeaker(i) }.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(if (t.mine) stringResource(R.string.minutes_you) else name, style = DialerTheme.typography.caption, color = colors.accent)
                            Text(t.text, style = DialerTheme.typography.body, color = colors.textPrimary)
                        }
                    }
                }
            }
        }
        if (s.phase == MinutesPhase.READY) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(stringResource(R.string.minutes_copy), {
                    vm.noteText(dateLabel)?.let { text ->
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("minutes", text))
                        Toast.makeText(context, R.string.minutes_copied, Toast.LENGTH_SHORT).show()
                    }
                }, Modifier.weight(1f), style = PillStyle.Soft, icon = DialerIcons.Copy)
                if (s.person?.lookupKey != null) {
                    PillButton(stringResource(R.string.minutes_save), {
                        vm.save(dateLabel) { ok -> if (ok) { Toast.makeText(context, R.string.minutes_saved, Toast.LENGTH_SHORT).show(); onClose() } }
                    }, Modifier.weight(1f), enabled = !s.saving, icon = DialerIcons.Note)
                } else {
                    PillButton(stringResource(R.string.minutes_share), {
                        vm.noteText(dateLabel)?.let { text ->
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                        }
                    }, Modifier.weight(1f), icon = DialerIcons.Share)
                }
            }
        }
    }
}

@Composable
private fun Intro(supported: Boolean, onPick: () -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.padding(20.dp)) {
        Icon(DialerIcons.Note, null, tint = colors.accent, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.minutes_intro_title), style = DialerTheme.typography.title, color = colors.textPrimary)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.minutes_intro_body), style = DialerTheme.typography.body, color = colors.textSecondary)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.minutes_intro_privacy), style = DialerTheme.typography.footnote, color = colors.textSecondary)
        if (!supported) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.minutes_err_unsupported), style = DialerTheme.typography.footnote, color = colors.danger)
        }
        Spacer(Modifier.height(20.dp))
        PillButton(stringResource(R.string.minutes_choose), onPick, enabled = supported, icon = DialerIcons.Add)
    }
}

@Composable
private fun Working(s: MinutesState) {
    val colors = DialerTheme.colors
    val steps = listOf(R.string.minutes_step_read, R.string.minutes_step_transcribe, R.string.minutes_step_ai)
    Column(Modifier.padding(20.dp)) {
        steps.forEachIndexed { i, res ->
            if (i == 2 && !s.aiAvailable) return@forEachIndexed
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (i == s.step) CircularProgressIndicator(Modifier.size(18.dp), color = colors.accent, strokeWidth = 2.dp)
                else Icon(if (i < s.step) DialerIcons.Check else DialerIcons.Recents, null, tint = if (i < s.step) colors.accent else colors.textTertiary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(12.dp))
                val label = stringResource(res) + if (i == 1 && s.segmentsSoFar > 0) " · ${s.segmentsSoFar}" else ""
                Text(label, style = DialerTheme.typography.body, color = if (i <= s.step) colors.textPrimary else colors.textTertiary)
            }
        }
        Text(stringResource(R.string.minutes_working_hint), style = DialerTheme.typography.footnote, color = colors.textSecondary, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Message(text: String, onRetry: () -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.padding(20.dp)) {
        Text(text, style = DialerTheme.typography.body, color = colors.textPrimary)
        Spacer(Modifier.height(16.dp))
        PillButton(stringResource(R.string.minutes_choose_other), onRetry, style = PillStyle.Soft)
    }
}
