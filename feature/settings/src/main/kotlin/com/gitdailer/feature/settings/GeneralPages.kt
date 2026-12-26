package com.gitdailer.feature.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SegmentedControl
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.AccentPalettes
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.AccentColor
import com.gitdailer.core.model.HapticsLevel
import com.gitdailer.core.model.KeypadStyle
import com.gitdailer.core.model.QuickResponse
import com.gitdailer.core.model.ThemeMode

@Composable
internal fun Footnote(text: String) {
    Text(
        text, style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
    )
}

@Composable
internal fun Segmented(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    SectionHeader(title)
    SegmentedControl(options, selected, onSelect)
}

@Composable
internal fun AppearancePage(onBack: () -> Unit) {
    val vm: SettingsViewModel = hiltViewModel()
    val a by vm.appearance.collectAsStateWithLifecycle()
    SettingsPageFrame(stringResource(R.string.appearance), onBack) {
        item {
            Segmented(
                stringResource(R.string.theme),
                listOf(stringResource(R.string.theme_system), stringResource(R.string.theme_light), stringResource(R.string.theme_dark)),
                a.themeMode.ordinal,
            ) { i -> vm.appearance { it.copy(themeMode = ThemeMode.entries[i]) } }
        }
        item { SectionHeader(stringResource(R.string.accent)) }
        item {
            AccentPicker(a.accent) { c -> vm.appearance { it.copy(accent = c) } }
            if (Build.VERSION.SDK_INT < 31) Footnote(stringResource(R.string.accent_dynamic_unsupported))
        }
        item {
            Segmented(
                stringResource(R.string.keypad_style),
                listOf(stringResource(R.string.keypad_circle), stringResource(R.string.keypad_squircle)),
                a.keypadStyle.ordinal,
            ) { i -> vm.appearance { it.copy(keypadStyle = KeypadStyle.entries[i]) } }
        }
        item {
            Segmented(
                stringResource(R.string.one_handed),
                listOf(stringResource(R.string.one_handed_off), stringResource(R.string.one_handed_left), stringResource(R.string.one_handed_right)),
                a.oneHanded.ordinal,
            ) { i -> vm.appearance { it.copy(oneHanded = com.gitdailer.core.model.OneHanded.entries[i]) } }
        }
        item {
            Segmented(
                stringResource(R.string.haptics),
                listOf(stringResource(R.string.haptics_off), stringResource(R.string.haptics_subtle), stringResource(R.string.haptics_crisp)),
                a.haptics.ordinal,
            ) { i -> vm.appearance { it.copy(haptics = HapticsLevel.entries[i]) } }
        }
        item { Spacer(Modifier.height(20.dp)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.dtmf), a.dtmfTones, { v -> vm.appearance { it.copy(dtmfTones = v) } })
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.glass), a.glassEffects, { v -> vm.appearance { it.copy(glassEffects = v) } }, enabled = !a.highContrast)
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.high_contrast), a.highContrast, { v -> vm.appearance { it.copy(highContrast = v) } })
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.reduced_motion), a.reducedMotion, { v -> vm.appearance { it.copy(reducedMotion = v) } })
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.senior_mode), a.seniorMode, { v -> vm.appearance { it.copy(seniorMode = v) } })
            }
        }
    }
}

@Composable
private fun accentName(c: AccentColor): String = stringResource(
    when (c) {
        AccentColor.SIGNAL_GREEN -> R.string.accent_name_signal_green
        AccentColor.AZURE -> R.string.accent_name_azure
        AccentColor.INDIGO -> R.string.accent_name_indigo
        AccentColor.CORAL -> R.string.accent_name_coral
        AccentColor.AMBER -> R.string.accent_name_amber
        AccentColor.GRAPHITE -> R.string.accent_name_graphite
        AccentColor.ROSE -> R.string.accent_name_rose
        AccentColor.TEAL -> R.string.accent_name_teal
        AccentColor.DYNAMIC -> R.string.accent_dynamic
    },
)

@Composable
private fun AccentPicker(selected: AccentColor, onSelect: (AccentColor) -> Unit) {
    val dark = DialerTheme.colors.isDark
    val options = AccentColor.entries.filter { it != AccentColor.DYNAMIC || Build.VERSION.SDK_INT >= 31 }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        options.forEach { c ->
            val name = accentName(c)
            val color = AccentPalettes[c]?.let { if (dark) it.dark else it.light }
            val isSel = c == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .border(if (isSel) 3.dp else 0.dp, DialerTheme.colors.textPrimary, CircleShape)
                        .padding(if (isSel) 5.dp else 0.dp).clip(CircleShape)
                        .background(
                            if (color != null) androidx.compose.ui.graphics.SolidColor(color)
                            else androidx.compose.ui.graphics.Brush.sweepGradient(listOf(Color(0xFFE5484D), Color(0xFFFBBF24), Color(0xFF34D399), Color(0xFF4C9BFF), Color(0xFFE5484D))),
                        )
                        .clickable(role = Role.RadioButton) { onSelect(c) }
                        .semantics { contentDescription = name; this.selected = isSel },
                )
                Spacer(Modifier.height(4.dp))
                Text(name, style = DialerTheme.typography.caption, color = if (isSel) DialerTheme.colors.textPrimary else DialerTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
internal fun CallingPage(onBack: () -> Unit) {
    val vm: SettingsViewModel = hiltViewModel()
    val b by vm.behaviour.collectAsStateWithLifecycle()
    val speed by vm.speedDial.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val simVm: SimGroupsViewModel = hiltViewModel()
    val accounts by simVm.accounts.collectAsStateWithLifecycle()
    val groups by simVm.groupList.collectAsStateWithLifecycle()
    val groupSims by simVm.choices.collectAsStateWithLifecycle()
    var groupSheet by remember { mutableStateOf<com.gitdailer.data.contacts.ContactGroup?>(null) }
    groupSheet?.let { g ->
        com.gitdailer.core.ui.ActionSheet(g.title, stringResource(R.string.sim_group_sheet_sub),
            accounts.map { a -> com.gitdailer.core.ui.SheetAction(a.label, DialerIcons.Sim) { simVm.set(g.id, a.key) } } +
                com.gitdailer.core.ui.SheetAction(stringResource(R.string.sim_group_auto), DialerIcons.Recents) { simVm.set(g.id, null) },
        ) { groupSheet = null }
    }
    SettingsPageFrame(stringResource(R.string.settings_calling), onBack) {
        if (accounts.size > 1 && groups.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.sim_by_group)) }
            item {
                GroupedSection {
                    groups.forEachIndexed { i, g ->
                        if (i > 0) RowSeparator(inset = 16.dp)
                        SettingsNavRow("${g.title} (${g.members})", { groupSheet = g },
                            value = accounts.firstOrNull { it.key == groupSims[g.id] }?.shortLabel() ?: stringResource(R.string.sim_group_auto))
                    }
                }
            }
            item { Footnote(stringResource(R.string.sim_by_group_foot)) }
        }
        item { SectionHeader(stringResource(R.string.speed_dial)) }
        item {
            GroupedSection {
                if (speed.isEmpty()) Footnote(stringResource(R.string.speed_dial_empty))
                speed.values.sortedBy { it.digit }.forEachIndexed { i, s ->
                    if (i > 0) RowSeparator(inset = 16.dp)
                    SettingsNavRow("${s.digit}  ·  ${s.name ?: s.number}", { vm.removeSpeedDial(s.digit) },
                        value = stringResource(R.string.remove))
                }
            }
        }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.slide_to_answer_setting), b.slideToAnswer, { v -> vm.behaviour { it.copy(slideToAnswer = v) } },
                    icon = DialerIcons.Call, iconTint = SettingsGreen, info = stringResource(R.string.slide_to_answer_sub))
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.full_screen_photos), b.fullScreenPhotos, { v -> vm.behaviour { it.copy(fullScreenPhotos = v) } },
                    icon = DialerIcons.Contacts, iconTint = SettingsIndigo)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.show_saved_numbers), b.showSavedNumbers, { v -> vm.behaviour { it.copy(showSavedNumbers = v) } },
                    icon = DialerIcons.Keypad, iconTint = SettingsBlue)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.recents_show_numbers), b.recentsShowNumbers, { v -> vm.behaviour { it.copy(recentsShowNumbers = v) } },
                    icon = DialerIcons.Recents, iconTint = SettingsGreen)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.remember_last_sim), b.rememberLastSim, { v -> vm.behaviour { it.copy(rememberLastSim = v) } },
                    icon = DialerIcons.Sim, iconTint = SettingsGreen)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.roaming_warnings), b.roamingWarnings, { v -> vm.behaviour { it.copy(roamingWarnings = v) } },
                    icon = DialerIcons.Location, iconTint = SettingsOrange)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.international_warnings), b.internationalWarnings, { v -> vm.behaviour { it.copy(internationalWarnings = v) } },
                    icon = DialerIcons.Web, iconTint = SettingsBlue)
            }
        }
        item { Footnote(stringResource(R.string.sim_assignments)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.group_log), b.groupCallLog, { v -> vm.behaviour { it.copy(groupCallLog = v) } },
                    icon = DialerIcons.Recents, iconTint = SettingsIndigo)
                RowSeparator(inset = 60.dp)
                FloatingCallRow(b.floatingCall) { v -> vm.behaviour { it.copy(floatingCall = v) } }
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.private_lock), b.privateLockScreen, { v -> vm.behaviour { it.copy(privateLockScreen = v) } },
                    icon = DialerIcons.Lock, iconTint = SettingsGray)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.history_lock), b.historyLock, { v -> vm.behaviour { it.copy(historyLock = v) } },
                    icon = DialerIcons.Lock, iconTint = SettingsIndigo)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.announce_callers), b.announceCallers, { v -> vm.behaviour { it.copy(announceCallers = v) } },
                    icon = DialerIcons.Speaker, iconTint = SettingsTeal)
                if (b.announceCallers) {
                    RowSeparator(inset = 60.dp)
                    SettingsToggleRow(stringResource(R.string.announce_headphones), b.announceOnlyWithHeadphones, { v -> vm.behaviour { it.copy(announceOnlyWithHeadphones = v) } },
                        icon = DialerIcons.Headset, iconTint = SettingsGray)
                }
                RowSeparator(inset = 60.dp)
                VoiceAnswerRow(b.voiceAnswer) { v -> vm.behaviour { it.copy(voiceAnswer = v) } }
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.after_call_notes), b.afterCallNotes, { v -> vm.behaviour { it.copy(afterCallNotes = v) } },
                    icon = DialerIcons.Note, iconTint = SettingsOrange)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.birthday_reminders), b.birthdayReminders, { v -> vm.behaviour { it.copy(birthdayReminders = v) } },
                    icon = DialerIcons.Cake, iconTint = SettingsRed)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.missed_digest), b.missedDigest, { v -> vm.behaviour { it.copy(missedDigest = v) } },
                    icon = DialerIcons.Missed, iconTint = SettingsRed, info = stringResource(R.string.missed_digest_sub))
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
        item {
            GroupedSection {
                SettingsNavRow(stringResource(R.string.call_settings_system), {
                    try {
                        context.startActivity(Intent(TelecomManager.ACTION_SHOW_CALL_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, R.string.call_settings_unavailable, Toast.LENGTH_SHORT).show()
                    }
                }, DialerIcons.Settings, SettingsGray)
            }
        }
    }
}

@Composable
internal fun QuickResponsesPage(onBack: () -> Unit) {
    val vm: SettingsViewModel = hiltViewModel()
    val responses by vm.responses.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var about by rememberSaveable { mutableStateOf(false) }
    if (about) AlertDialog(
        onDismissRequest = { about = false }, title = { Text(stringResource(R.string.quick_responses)) },
        text = { Text(stringResource(R.string.quick_responses_sub) + "\n\n" + stringResource(R.string.responses_max)) },
        confirmButton = { TextButton(onClick = { about = false }) { Text(stringResource(R.string.done)) } },
    )
    SettingsPageFrame(stringResource(R.string.quick_responses), onBack, actions = {
        com.gitdailer.core.designsystem.component.BareIconButton(DialerIcons.InfoOutline, stringResource(R.string.quick_responses_about), { about = true })
    }) {
        item {
            GroupedSection {
                if (responses.isEmpty()) {
                    Footnote(stringResource(R.string.no_responses))
                }
                responses.forEachIndexed { i, r: QuickResponse ->
                    DialerRow(
                        title = r.text, titleMaxLines = 2,
                        onClick = { editing = r.id; text = r.text },
                        onClickLabel = stringResource(R.string.edit_response),
                        trailing = {
                            Icon(
                                DialerIcons.Delete, stringResource(R.string.delete), tint = DialerTheme.colors.danger,
                                modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { vm.deleteResponse(r.id) }.padding(8.dp),
                            )
                        },
                    )
                    if (i < responses.lastIndex) RowSeparator(inset = 16.dp)
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
        if (responses.size < com.gitdailer.data.local.QuickResponsesRepository.MAX) item {
            GroupedSection {
                SettingsNavRow(stringResource(R.string.add_response), { editing = 0L; text = "" }, DialerIcons.Add, SettingsBlue)
            }
        }
    }
    val id = editing
    if (id != null) {
        val suggestions by vm.responseSuggestions.collectAsStateWithLifecycle()
        ResponseEditorSheet(
            isNew = id == 0L, text = text, onText = { text = it.take(SettingsViewModel.MAX_RESPONSE) },
            suggestions = suggestions.filter { it != text },
            onSave = { vm.saveResponse(id, text); editing = null }, onDismiss = { editing = null },
        )
    }
}

/**
 * Owner, 26 Dec 2026: the editor is a sheet, not a plain dialog. It shows the message as the caller will get it
 * (a chat bubble, as in Kove), the text box, and ready-made messages in the user's reply language to tap.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ResponseEditorSheet(isNew: Boolean, text: String, onText: (String) -> Unit, suggestions: List<String>, onSave: () -> Unit, onDismiss: () -> Unit) {
    val colors = DialerTheme.colors
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceElevated,
    ) {
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
        ) {
            Text(stringResource(if (isNew) R.string.add_response else R.string.edit_response), style = DialerTheme.typography.title, color = colors.textPrimary)
            Spacer(Modifier.height(16.dp))
            // The message as it arrives: a sent bubble on the right.
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.CenterEnd) {
                Text(
                    text.ifBlank { stringResource(R.string.response_preview_empty) },
                    style = DialerTheme.typography.body, color = if (text.isBlank()) Color.White.copy(alpha = 0.7f) else Color.White,
                    modifier = Modifier.padding(start = 48.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                        .background(colors.accent).padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = text, onValueChange = onText, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.response_hint)) },
                supportingText = { Text("${text.length}/${SettingsViewModel.MAX_RESPONSE}", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End) },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), minLines = 2, maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            if (suggestions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Icon(DialerIcons.Sparkle, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.response_suggestions), style = DialerTheme.typography.footnote, color = colors.accent)
                }
                Spacer(Modifier.height(8.dp))
                suggestions.forEach { s ->
                    Text(
                        s, style = DialerTheme.typography.callout, color = colors.textPrimary,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                            .background(colors.accentSoft).clickable(role = Role.Button) { onText(s) }.padding(horizontal = 14.dp, vertical = 12.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            com.gitdailer.core.designsystem.component.PillButton(stringResource(R.string.save), onSave, Modifier.fillMaxWidth(), enabled = text.isNotBlank())
        }
    }
}

/**
 * The floating call pill needs Android's "Display over other apps" permission. The switch shows on only when
 * both the setting and the permission are on, and turning it on opens Android's page when permission is missing.
 */
@Composable
private fun FloatingCallRow(enabled: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        granted = android.provider.Settings.canDrawOverlays(context)
        onPauseOrDispose {}
    }
    SettingsToggleRow(stringResource(R.string.floating_call), enabled && granted, { v ->
        onChange(v)
        if (v && !granted) runCatching {
            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}")))
        }
    }, icon = com.gitdailer.core.designsystem.icon.DialerIcons.Call, iconTint = SettingsGreen)
}

/** "Answer by voice" needs the microphone; asks for it when switched on and stays off if refused. */
@Composable
private fun VoiceAnswerRow(enabled: Boolean, onChange: (Boolean) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val mic = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok -> onChange(ok) }
    SettingsToggleRow(stringResource(R.string.voice_answer), enabled, { v ->
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (v && !granted) mic.launch(android.Manifest.permission.RECORD_AUDIO) else onChange(v)
    }, icon = DialerIcons.Mic, iconTint = SettingsTeal)
}
