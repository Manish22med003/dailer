package com.gitdailer.feature.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.EmptyState
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.PermissionPrompt
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.component.SubtitleText
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.ui.rememberPermissionAction
import com.gitdailer.data.contacts.DuplicateGroup
import java.time.LocalDate

@Composable
internal fun DuplicatesPage(onBack: () -> Unit) {
    val vm: DuplicatesViewModel = hiltViewModel()
    val s by vm.state.collectAsStateWithLifecycle()
    val dismissed by vm.dismissed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val askContacts = rememberPermissionAction(listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)) { }
    val visible = s.groups.filter { vm.keyOf(it) !in dismissed }

    SettingsPageFrame(stringResource(R.string.duplicates), onBack) {
        when {
            !s.hasPermission -> item {
                PermissionPrompt(DialerIcons.Contacts, stringResource(R.string.duplicates), stringResource(R.string.duplicates_permission), stringResource(R.string.allow), askContacts)
            }
            s.loading -> item { CircularProgressIndicator(Modifier.padding(32.dp)) }
            visible.isEmpty() -> item { EmptyState(DialerIcons.Contacts, stringResource(R.string.duplicates_none), stringResource(R.string.duplicates_sub)) }
            else -> {
                item { Footnote(stringResource(R.string.duplicates_sub)) }
                items(visible, key = { vm.keyOf(it) }) { g ->
                    SectionHeader(stringResource(if (g.reason == DuplicateGroup.Reason.SAME_NUMBER) R.string.reason_same_number else R.string.reason_same_name))
                    GroupedSection {
                        g.contacts.forEachIndexed { i, c ->
                            DialerRow(
                                title = c.displayName,
                                leading = { ContactAvatar(c.displayName, c.thumbnailUri, c.lookupKey, DialerTheme.dimens.avatarRow) },
                                subtitle = c.primaryPhone?.let { ph -> { SubtitleText(ph.number) } },
                            )
                            if (i < g.contacts.lastIndex) RowSeparator()
                        }
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton(stringResource(R.string.ignore), { vm.dismiss(g) }, Modifier.weight(1f), style = PillStyle.Soft)
                            PillButton(stringResource(R.string.link), {
                                vm.merge(g) { ok -> Toast.makeText(context, if (ok) R.string.link_done else R.string.link_failed, Toast.LENGTH_SHORT).show() }
                            }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RemindersPage(onBack: () -> Unit) {
    val vm: RemindersViewModel = hiltViewModel()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SettingsPageFrame(stringResource(R.string.reminders), onBack) {
        if (pending.isEmpty()) item { EmptyState(DialerIcons.Bell, stringResource(R.string.reminders), stringResource(R.string.reminders_empty)) }
        else item {
            GroupedSection {
                pending.forEachIndexed { i, r ->
                    val who = r.displayName ?: r.number.orEmpty()
                    val whenText = DateUtils.getRelativeDateTimeString(context, r.dueAt, DateUtils.MINUTE_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString()
                    DialerRow(
                        title = who,
                        leading = { ContactAvatar(r.displayName, null, r.lookupKey ?: r.number.orEmpty(), DialerTheme.dimens.avatarRow) },
                        subtitle = { SubtitleText(listOfNotNull(whenText, r.note).joinToString(" · ")) },
                        trailing = {
                            androidx.compose.material3.TextButton(onClick = { vm.cancel(r.id) }) {
                                androidx.compose.material3.Text(stringResource(R.string.reminder_cancel), color = DialerTheme.colors.danger)
                            }
                        },
                    )
                    if (i < pending.lastIndex) RowSeparator()
                }
            }
        }
    }
}

@Composable
internal fun BackupPage(onBack: () -> Unit, appVersion: String) {
    val vm: BackupViewModel = hiltViewModel()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val event by vm.event.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    var includeNotes by rememberSaveable { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { vm.export(it, includeNotes, appVersion) } }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.restore(it) } }
    val vcardLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-vcard")) { uri -> uri?.let { vm.exportVCards(it) } }
    val askContacts = rememberPermissionAction(listOf(Manifest.permission.READ_CONTACTS)) { granted -> if (granted) safeLaunch(context) { vcardLauncher.launch("contacts.vcf") } }

    LaunchedEffect(event) {
        val e = event ?: return@LaunchedEffect
        val msg = when (e) {
            BackupEvent.Exported -> resources.getString(R.string.backup_done)
            is BackupEvent.Restored -> resources.getString(R.string.restore_done, e.summary.rules, e.summary.notes, e.summary.reminders, e.summary.simPreferences)
            is BackupEvent.VCardsExported -> resources.getQuantityString(R.plurals.vcard_done, e.count, e.count)
            is BackupEvent.Failed -> e.reason?.let { resources.getString(R.string.backup_failed, it) } ?: resources.getString(R.string.backup_failed_generic)
        }
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        vm.consumeEvent()
    }

    SettingsPageFrame(stringResource(R.string.backup), onBack) {
        item { Footnote(stringResource(R.string.backup_intro)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.backup_include_notes), includeNotes, { includeNotes = it },
                    icon = DialerIcons.Note, iconTint = SettingsOrange, subtitle = stringResource(R.string.backup_include_notes_sub))
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.backup_export), {
                    if (!busy) safeLaunch(context) { exportLauncher.launch("git-dailer-backup-${LocalDate.now()}.json") }
                }, DialerIcons.Share, SettingsBlue)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.backup_restore), {
                    if (!busy) safeLaunch(context) { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                }, DialerIcons.Resume, SettingsGreen, subtitle = stringResource(R.string.backup_restore_sub))
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
        item {
            GroupedSection {
                SettingsNavRow(stringResource(R.string.vcard_export), {
                    if (busy) return@SettingsNavRow
                    if (vm.canReadContacts()) safeLaunch(context) { vcardLauncher.launch("contacts.vcf") } else askContacts()
                }, DialerIcons.Contacts, SettingsTeal, subtitle = stringResource(R.string.vcard_export_sub))
            }
        }
        if (busy) item { CircularProgressIndicator(Modifier.padding(24.dp)) }
    }
}

internal fun safeLaunch(context: android.content.Context, block: () -> Unit) {
    try { block() } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_file_app, Toast.LENGTH_SHORT).show()
    }
}
