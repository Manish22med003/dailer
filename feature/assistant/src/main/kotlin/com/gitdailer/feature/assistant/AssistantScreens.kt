package com.gitdailer.feature.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.CollapsingGlassBar
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.LargeTitle
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

@Composable
private fun Frame(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize().background(DialerTheme.colors.background)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(52.dp)) }
            item { LargeTitle(title) }
            content()
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) }
        }
        CollapsingGlassBar(title = title, listState = listState,
            navigation = { BareIconButton(DialerIcons.Back, stringResource(R.string.assistant_back), onBack) })
    }
}

private fun ForwardType.label(): Int = when (this) {
    ForwardType.NO_ANSWER -> R.string.assistant_no_answer
    ForwardType.BUSY -> R.string.assistant_busy
    ForwardType.UNREACHABLE -> R.string.assistant_unreachable
}

/** Settings → Call assistant. */
@Composable
fun CallAssistantScreen(onBack: () -> Unit, onOpenMessages: () -> Unit, vm: CallAssistantViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val simList by vm.simList.collectAsStateWithLifecycle()
    var numberText by rememberSaveable(s.number) { mutableStateOf(s.number) }
    var numberError by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PendingChange?>(null) }
    var statusFor by remember { mutableStateOf<String?>(null) }
    var howItWorks by remember { mutableStateOf(false) }
    var needNumber by remember { mutableStateOf(false) }
    val colors = DialerTheme.colors

    Frame(stringResource(R.string.assistant_title), onBack) {
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.assistant_title), s.enabled, { vm.setEnabled(it) }, DialerIcons.Sparkle)
                RowSeparator(inset = 16.dp)
                SettingsNavRow(stringResource(R.string.assistant_how), { howItWorks = true })
                RowSeparator(inset = 16.dp)
                SettingsNavRow(stringResource(R.string.assistant_messages), onOpenMessages, DialerIcons.Message)
            }
        }
        if (s.enabled) {
            item { SectionHeader(stringResource(R.string.assistant_number)) }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedTextField(numberText, { numberText = it; numberError = false }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("+91…") }, isError = numberError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                    if (numberError) Text(stringResource(R.string.assistant_number_invalid), color = colors.danger, style = DialerTheme.typography.footnote)
                    Spacer(Modifier.height(8.dp))
                    PillButton(stringResource(R.string.assistant_save), { numberError = !vm.saveNumber(numberText) }, style = PillStyle.Soft)
                }
            }
            simList.ifEmpty { listOf(null) }.forEach { sim ->
                val key = sim?.key ?: ""
                item { SectionHeader(sim?.shortLabel() ?: stringResource(R.string.assistant_this_phone)) }
                item {
                    GroupedSection {
                        ForwardType.entries.forEachIndexed { i, t ->
                            if (i > 0) RowSeparator(inset = 16.dp)
                            SettingsToggleRow(stringResource(t.label()), s.isOn(key, t), { on ->
                                val change = vm.requestChange(key, t, on)
                                if (change != null) pending = change else if (on) needNumber = true
                            })
                        }
                        RowSeparator(inset = 16.dp)
                        SettingsNavRow(stringResource(R.string.assistant_check_status), { statusFor = key })
                    }
                }
            }
        }
    }

    pending?.let { ch ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.assistant_confirm_title)) },
            text = { Text(stringResource(R.string.assistant_confirm_body)) },
            confirmButton = { TextButton(onClick = { vm.confirm(ch); pending = null }) { Text(stringResource(R.string.assistant_confirm_yes)) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.assistant_confirm_no)) } },
        )
    }
    statusFor?.let { key ->
        AlertDialog(
            onDismissRequest = { statusFor = null },
            title = { Text(stringResource(R.string.assistant_check_status)) },
            text = {
                Column {
                    ForwardType.entries.forEach { t ->
                        Text(stringResource(t.label()), color = colors.accent, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { vm.checkStatus(key, t); statusFor = null }.padding(vertical = 12.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { statusFor = null }) { Text(stringResource(R.string.assistant_close)) } },
        )
    }
    if (howItWorks) {
        AlertDialog(
            onDismissRequest = { howItWorks = false },
            title = { Text(stringResource(R.string.assistant_how)) },
            text = { Text(stringResource(R.string.assistant_explainer)) },
            confirmButton = { TextButton(onClick = { howItWorks = false }) { Text(stringResource(R.string.assistant_close)) } },
        )
    }
    if (needNumber) {
        AlertDialog(
            onDismissRequest = { needNumber = false },
            text = { Text(stringResource(R.string.assistant_number_first)) },
            confirmButton = { TextButton(onClick = { needNumber = false }) { Text(stringResource(R.string.assistant_close)) } },
        )
    }
}

/** Messages the AI agent took. */
@Composable
fun AssistantMessagesScreen(onBack: () -> Unit, vm: AssistantMessagesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = DialerTheme.colors
    Frame(stringResource(R.string.assistant_messages), onBack) {
        when (val s = state) {
            MessagesState.Loading -> item { Note(stringResource(R.string.assistant_loading)) }
            MessagesState.NotSetUp -> item { Note(stringResource(R.string.assistant_not_set_up)) }
            MessagesState.SignInNeeded -> item { Note(stringResource(R.string.assistant_sign_in)) }
            is MessagesState.Shown -> {
                if (s.messages.isEmpty()) item { Note(stringResource(R.string.assistant_empty)) }
                items(s.messages, key = { it.id }) { m -> MessageCard(m, vm) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                PillButton(stringResource(R.string.assistant_refresh), { vm.refresh() }, style = PillStyle.Plain)
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = DialerTheme.typography.body, color = DialerTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
}

@Composable
private fun MessageCard(m: AssistantMessage, vm: AssistantMessagesViewModel) {
    val colors = DialerTheme.colors
    var open by remember(m.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(colors.surface)
        .clickable { open = !open }.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(m.callerName ?: m.caller, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
                if (m.callerName != null) Text(m.caller, style = DialerTheme.typography.footnote, color = colors.textSecondary)
            }
            if (m.urgent) Text(stringResource(R.string.assistant_urgent), color = colors.danger, style = DialerTheme.typography.footnote,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(colors.warningSoft).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        m.reason?.let { Spacer(Modifier.height(6.dp)); Text(it, style = DialerTheme.typography.body, color = colors.textPrimary) }
        m.callbackTime?.let { Text(stringResource(R.string.assistant_callback, it), style = DialerTheme.typography.footnote, color = colors.accent) }
        m.startedAt?.let { Text(it.replace('T', ' ').take(16), style = DialerTheme.typography.footnote, color = colors.textTertiary) }
        if (open && m.transcript.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            m.transcript.forEach { t ->
                Text((if (t.fromAgent) stringResource(R.string.assistant_agent) else stringResource(R.string.assistant_caller)) + ": " + t.text,
                    style = DialerTheme.typography.footnote, color = colors.textSecondary, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(stringResource(R.string.assistant_call_back), { vm.callBack(m) }, style = PillStyle.Soft, icon = DialerIcons.Call)
            PillButton(stringResource(R.string.assistant_message), { vm.message(m) }, style = PillStyle.Soft, icon = DialerIcons.Message)
            PillButton(stringResource(R.string.assistant_delete), { vm.delete(m) }, style = PillStyle.Plain)
        }
    }
}
