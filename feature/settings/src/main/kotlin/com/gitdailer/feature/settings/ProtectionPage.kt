package com.gitdailer.feature.settings

import kotlinx.coroutines.launch
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.Banner
import com.gitdailer.core.designsystem.component.BannerTone
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.component.SubtitleText
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.BlockRule
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.model.RuleMatch
import java.util.Calendar

@Composable
internal fun minuteLabel(minute: Int): String {
    val context = LocalContext.current
    val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, minute / 60); set(Calendar.MINUTE, minute % 60) }
    return DateFormat.getTimeFormat(context).format(cal.time)
}

@Composable
private fun matchLabel(m: RuleMatch) = stringResource(
    when (m) {
        RuleMatch.EXACT -> R.string.match_exact
        RuleMatch.PREFIX -> R.string.match_prefix
        RuleMatch.COUNTRY_CODE -> R.string.match_country
        RuleMatch.HIDDEN -> R.string.match_hidden
        RuleMatch.UNKNOWN_CALLERS -> R.string.match_unknown
    },
)

@Composable
private fun actionLabel(a: RuleAction) = stringResource(
    when (a) {
        RuleAction.ALLOW -> R.string.action_allow
        RuleAction.WARN -> R.string.action_warn
        RuleAction.SILENCE -> R.string.action_silence
        RuleAction.BLOCK -> R.string.action_block
    },
)

@Composable
internal fun ProtectionPage(onBack: () -> Unit) {
    val settingsVm: SettingsViewModel = hiltViewModel()
    val vm: ProtectionViewModel = hiltViewModel()
    val p by settingsVm.protection.collectAsStateWithLifecycle()
    val roleHeld by settingsVm.roleHeld.collectAsStateWithLifecycle()
    val rules by vm.ruleList.collectAsStateWithLifecycle()
    val reports by vm.reports.collectAsStateWithLifecycle()
    val blocked by vm.systemBlocked.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editingRule by remember { mutableStateOf<BlockRule?>(null) }
    var timeFor by rememberSaveable { mutableStateOf<Int?>(null) } // 0 = quiet start, 1 = quiet end
    var blockDialog by rememberSaveable { mutableStateOf(false) }
    val importScope = androidx.compose.runtime.rememberCoroutineScope()
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importScope.launch {
            // Read off the main thread, and never more than 2 MB however large the chosen file is.
            val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val buf = ByteArray(2_000_000)
                        var n = 0
                        while (n < buf.size) { val r = input.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                        String(buf, 0, n, Charsets.UTF_8)
                    }
                }.getOrNull()
            }
            if (text == null) android.widget.Toast.makeText(context, R.string.import_failed, android.widget.Toast.LENGTH_SHORT).show()
            else vm.importList(text) { n -> android.widget.Toast.makeText(context, context.resources.getQuantityString(R.plurals.import_done, n, n), android.widget.Toast.LENGTH_LONG).show() }
        }
    }
    val imported = rules.count { it.label == ProtectionViewModel.LABEL_IMPORTED }
    val shownRules = rules.filter { it.label != ProtectionViewModel.LABEL_IMPORTED }

    SettingsPageFrame(stringResource(R.string.protection), onBack) {
        if (!roleHeld) item { Banner(DialerIcons.Warning, stringResource(R.string.protection_needs_role), tone = BannerTone.Warning) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.protection_enabled), p.enabled, { v -> settingsVm.protection { it.copy(enabled = v) } },
                    icon = DialerIcons.Shield, iconTint = SettingsRed)
            }
        }
        item { SectionHeader(stringResource(R.string.focus_modes)) }
        item { FocusModePicker(FocusMode.of(p)) { m -> settingsVm.protection { m.applyTo(it) } } }
        item { Spacer(Modifier.height(20.dp)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.silence_hidden), p.silenceHidden, { v -> settingsVm.protection { it.copy(silenceHidden = v) } }, enabled = p.enabled)
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.silence_unknown), p.silenceUnknown, { v -> settingsVm.protection { it.copy(silenceUnknown = v) } }, enabled = p.enabled)
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.warn_verification), p.warnFailedVerification, { v -> settingsVm.protection { it.copy(warnFailedVerification = v) } }, enabled = p.enabled)
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.warn_first), p.warnFirstTimeCallers, { v -> settingsVm.protection { it.copy(warnFirstTimeCallers = v) } }, enabled = p.enabled)
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.warn_short), p.warnRepeatedShortCalls, { v -> settingsVm.protection { it.copy(warnRepeatedShortCalls = v) } }, enabled = p.enabled)
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.spam_guard), p.spamGuard, { v -> settingsVm.protection { it.copy(spamGuard = v) } }, enabled = p.enabled)
            }
        }
        item { SectionHeader(stringResource(R.string.quiet_hours)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.quiet_hours), p.quietHoursEnabled, { v -> settingsVm.protection { it.copy(quietHoursEnabled = v) } },
                    icon = DialerIcons.Bell, iconTint = SettingsIndigo, enabled = p.enabled)
                if (p.quietHoursEnabled) {
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.quiet_from), { timeFor = 0 }, value = minuteLabel(p.quietHoursStart))
                    RowSeparator(inset = 16.dp)
                    SettingsNavRow(stringResource(R.string.quiet_to), { timeFor = 1 }, value = minuteLabel(p.quietHoursEnd))
                }
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.repeat_callers), p.repeatCallersRing, { v -> settingsVm.protection { it.copy(repeatCallersRing = v) } }, enabled = p.enabled)
            }
        }
        item { SectionHeader(stringResource(R.string.rules)) }
        item {
            GroupedSection {
                if (shownRules.isEmpty() && imported == 0) Footnote(stringResource(R.string.rules_empty))
                if (imported > 0) {
                    SettingsNavRow(pluralStringResource(R.plurals.imported_count, imported, imported), vm::removeImported,
                        icon = DialerIcons.Blocked, iconTint = SettingsRed, value = stringResource(R.string.remove))
                    if (shownRules.isNotEmpty()) RowSeparator(inset = 16.dp)
                }
                shownRules.forEachIndexed { i, rule ->
                    val title = rule.label ?: listOfNotNull(matchLabel(rule.match), rule.pattern.takeIf { it.isNotEmpty() }).joinToString(" ")
                    val rs = rule.startMinute
                    val re = rule.endMinute
                    val schedule = if (rs != null && re != null) " · ${minuteLabel(rs)}–${minuteLabel(re)}" else ""
                    DialerRow(
                        title = title,
                        subtitle = { SubtitleText(actionLabel(rule.action) + schedule) },
                        onClick = { editingRule = rule },
                        onClickLabel = stringResource(R.string.edit_rule),
                        trailing = { Switch(checked = rule.enabled, onCheckedChange = { vm.setEnabled(rule, it) }) },
                    )
                    if (i < shownRules.lastIndex) RowSeparator(inset = 16.dp)
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
        item {
            GroupedSection {
                SettingsNavRow(stringResource(R.string.add_rule), { editingRule = BlockRule(match = RuleMatch.PREFIX, action = RuleAction.BLOCK) }, DialerIcons.Add, SettingsBlue)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.import_list), { runCatching { importLauncher.launch(arrayOf("text/*", "application/octet-stream")) } },
                    DialerIcons.Download, SettingsTeal)
            }
        }
        item { SectionHeader(stringResource(R.string.blocked_numbers)) }
        item {
            if (!vm.canBlock) {
                Footnote(stringResource(R.string.blocked_unavailable))
            } else {
                Column {
                    GroupedSection {
                        if (blocked.isEmpty()) Footnote(stringResource(R.string.blocked_empty))
                        blocked.forEachIndexed { i, b ->
                            DialerRow(
                                title = b.number,
                                leading = { Icon(DialerIcons.Blocked, null, tint = DialerTheme.colors.danger) },
                                trailing = {
                                    Text(
                                        stringResource(R.string.unblock), color = DialerTheme.colors.accent, style = DialerTheme.typography.callout,
                                        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { vm.unblock(b.number) }.padding(horizontal = 8.dp, vertical = 14.dp),
                                    )
                                },
                            )
                            if (i < blocked.lastIndex) RowSeparator(inset = 56.dp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    GroupedSection { SettingsNavRow(stringResource(R.string.settings_block_number), { blockDialog = true }, DialerIcons.Blocked, SettingsRed) }
                    Footnote(stringResource(R.string.blocked_numbers_sub))
                }
            }
        }
        item { SectionHeader(stringResource(R.string.reported_numbers)) }
        item {
            GroupedSection {
                if (reports.isEmpty()) Footnote(stringResource(R.string.reported_empty))
                reports.forEachIndexed { i, r ->
                    DialerRow(
                        title = r.number,
                        subtitle = { SubtitleText(stringResource(R.string.reported_on, DateFormat.getMediumDateFormat(context).format(r.reportedAt))) },
                        trailing = {
                            Text(
                                stringResource(R.string.remove), color = DialerTheme.colors.accent, style = DialerTheme.typography.callout,
                                modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { vm.unreport(r.number) }.padding(horizontal = 8.dp, vertical = 14.dp),
                            )
                        },
                    )
                    if (i < reports.lastIndex) RowSeparator(inset = 16.dp)
                }
            }
        }
    }

    editingRule?.let { rule -> RuleEditorDialog(rule, onDismiss = { editingRule = null }, onSave = { vm.save(it); editingRule = null },
        onDelete = if (rule.id != 0L) ({ vm.delete(rule.id); editingRule = null }) else null) }

    timeFor?.let { which ->
        TimeDialog(initial = if (which == 0) p.quietHoursStart else p.quietHoursEnd, onDismiss = { timeFor = null }) { m ->
            settingsVm.protection { if (which == 0) it.copy(quietHoursStart = m) else it.copy(quietHoursEnd = m) }
            timeFor = null
        }
    }

    if (blockDialog) {
        var number by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { blockDialog = false },
            title = { Text(stringResource(R.string.settings_block_number)) },
            text = {
                OutlinedTextField(number, { number = it.filter { c -> c.isDigit() || c in "+ -()" }.take(32) }, label = { Text(stringResource(R.string.number_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
            },
            confirmButton = {
                TextButton(enabled = number.count { it.isDigit() } >= 3, onClick = {
                    vm.block(number.trim()) { ok -> if (!ok) Toast.makeText(context, R.string.block_failed, Toast.LENGTH_SHORT).show() }
                    blockDialog = false
                }) { Text(stringResource(R.string.action_block)) }
            },
            dismissButton = { TextButton(onClick = { blockDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(initial / 60, initial % 60, DateFormat.is24HourFormat(context))
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RuleEditorDialog(initial: BlockRule, onDismiss: () -> Unit, onSave: (BlockRule) -> Unit, onDelete: (() -> Unit)?) {
    var rule by remember { mutableStateOf(initial) }
    var showErrors by remember { mutableStateOf(false) }
    var timeFor by remember { mutableStateOf<Int?>(null) }
    val error = RuleValidation.validate(RuleValidation.normalize(rule))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.id == 0L) R.string.add_rule else R.string.edit_rule)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rule_match), style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RuleMatch.entries.forEach { m -> FilterChip(rule.match == m, { rule = rule.copy(match = m) }, { Text(matchLabel(m)) }) }
                }
                if (RuleValidation.needsPattern(rule.match)) {
                    OutlinedTextField(
                        rule.pattern, { rule = rule.copy(pattern = it.filter { c -> c.isDigit() || c in "+ -()" }.take(32)) },
                        label = { Text(stringResource(R.string.rule_pattern)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        isError = showErrors && (error == RuleValidation.Error.PATTERN || error == RuleValidation.Error.COUNTRY),
                        supportingText = when {
                            showErrors && error == RuleValidation.Error.PATTERN -> ({ Text(stringResource(R.string.rule_invalid_pattern)) })
                            showErrors && error == RuleValidation.Error.COUNTRY -> ({ Text(stringResource(R.string.rule_invalid_country)) })
                            else -> null
                        },
                    )
                }
                Text(stringResource(R.string.rule_action), style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RuleAction.entries.forEach { a -> FilterChip(rule.action == a, { rule = rule.copy(action = a) }, { Text(actionLabel(a)) }) }
                }
                OutlinedTextField(rule.label.orEmpty(), { rule = rule.copy(label = it.take(40)) }, label = { Text(stringResource(R.string.rule_label)) }, singleLine = true)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.rule_schedule), Modifier.weight(1f))
                    Switch(rule.startMinute != null, { on -> rule = if (on) rule.copy(startMinute = 22 * 60, endMinute = 7 * 60) else rule.copy(startMinute = null, endMinute = null) })
                }
                val s = rule.startMinute
                val e = rule.endMinute
                if (s != null && e != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { timeFor = 0 }) { Text("${stringResource(R.string.quiet_from)} ${minuteLabel(s)}") }
                        TextButton(onClick = { timeFor = 1 }) { Text("${stringResource(R.string.quiet_to)} ${minuteLabel(e)}") }
                    }
                    if (showErrors && error == RuleValidation.Error.SCHEDULE) Text(stringResource(R.string.rule_invalid_schedule), color = DialerTheme.colors.danger, style = DialerTheme.typography.footnote)
                }
                if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = DialerTheme.colors.danger) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (error != null) showErrors = true else onSave(RuleValidation.normalize(rule))
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    timeFor?.let { which ->
        TimeDialog(if (which == 0) rule.startMinute ?: 0 else rule.endMinute ?: 0, { timeFor = null }) { m ->
            rule = if (which == 0) rule.copy(startMinute = m) else rule.copy(endMinute = m)
            timeFor = null
        }
    }
}

/** Three big tiles: Everyone, Focus, Sleep. The selected one glows; "Custom" when settings were changed by hand. */
@Composable
private fun FocusModePicker(current: FocusMode?, onPick: (FocusMode) -> Unit) {
    val colors = DialerTheme.colors
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FocusMode.entries.forEach { m ->
                val (icon, tint, title) = when (m) {
                    FocusMode.EVERYONE -> Triple(DialerIcons.Group, androidx.compose.ui.graphics.Color(0xFF34C759), R.string.focus_everyone)
                    FocusMode.FOCUS -> Triple(DialerIcons.Work, androidx.compose.ui.graphics.Color(0xFF5856D6), R.string.focus_focus)
                    FocusMode.SLEEP -> Triple(DialerIcons.Bell, androidx.compose.ui.graphics.Color(0xFFAF52DE), R.string.focus_sleep)
                }
                val on = current == m
                Column(
                    Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                        .background(if (on) tint.copy(alpha = 0.18f) else colors.surface)
                        .border(if (on) 2.dp else 0.dp, if (on) tint else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                        .clickable(role = Role.RadioButton) { onPick(m) }.padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon, null, tint = tint)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(title), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
                }
            }
        }
        Text(
            stringResource(when (current) {
                FocusMode.EVERYONE -> R.string.focus_everyone_desc
                FocusMode.FOCUS -> R.string.focus_focus_desc
                FocusMode.SLEEP -> R.string.focus_sleep_desc
                null -> R.string.focus_custom_desc
            }),
            style = DialerTheme.typography.footnote, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
        )
    }
}
