package com.gitdailer.feature.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.compose.foundation.background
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
                    icon = DialerIcons.Call, iconTint = SettingsGreen, subtitle = stringResource(R.string.slide_to_answer_sub))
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
                    icon = DialerIcons.Missed, iconTint = SettingsRed, subtitle = stringResource(R.string.missed_digest_sub))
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
    SettingsPageFrame(stringResource(R.string.quick_responses), onBack) {
        item { Footnote(stringResource(R.string.quick_responses_sub)) }
        item {
            GroupedSection {
                if (responses.isEmpty()) {
                    Footnote(stringResource(R.string.no_responses))
                }
                responses.forEachIndexed { i, r: QuickResponse ->
                    DialerRow(
                        title = r.text,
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
        } else item { Footnote(stringResource(R.string.responses_max)) }
    }
    val id = editing
    if (id != null) {
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (id == 0L) R.string.add_response else R.string.edit_response)) },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(SettingsViewModel.MAX_RESPONSE) },
                    label = { Text(stringResource(R.string.response_hint)) },
                    supportingText = { Text("${text.length}/${SettingsViewModel.MAX_RESPONSE}") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = { vm.saveResponse(id, text); editing = null }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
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
