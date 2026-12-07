package com.gitdailer.feature.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.remember
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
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
import com.gitdailer.core.designsystem.component.SegmentedControl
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
    var filter by rememberSaveable { mutableStateOf(0) }
    val open = s.groups.filter { vm.keyOf(it) !in dismissed }
    val visible = open.filter {
        when (filter) {
            1 -> it.reason == DuplicateGroup.Reason.NAME_AND_NUMBER || it.reason == DuplicateGroup.Reason.SAME_NUMBER
            2 -> it.reason == DuplicateGroup.Reason.SAME_NAME || it.reason == DuplicateGroup.Reason.SIMILAR_NAME
            else -> true
        }
    }
    val sure = open.filter { vm.isSure(it) }
    val toast: (Boolean) -> Unit = { ok -> Toast.makeText(context, if (ok) R.string.link_done else R.string.link_failed, Toast.LENGTH_SHORT).show() }

    SettingsPageFrame(stringResource(R.string.duplicates), onBack) {
        when {
            !s.hasPermission -> item {
                PermissionPrompt(DialerIcons.Contacts, stringResource(R.string.duplicates), stringResource(R.string.duplicates_permission), stringResource(R.string.allow), askContacts)
            }
            s.loading -> item { CircularProgressIndicator(Modifier.padding(32.dp)) }
            open.isEmpty() -> item { EmptyState(DialerIcons.Contacts, stringResource(R.string.duplicates_none), stringResource(R.string.duplicates_sub)) }
            else -> {
                item {
                    SegmentedControl(
                        listOf(stringResource(R.string.dup_filter_all, open.size), stringResource(R.string.dup_filter_number), stringResource(R.string.dup_filter_name)),
                        filter, { filter = it }, Modifier.padding(top = 4.dp, bottom = 8.dp),
                    )
                }
                if (sure.size > 1) item {
                    PillButton(
                        pluralStringResource(R.plurals.dup_link_all, sure.size, sure.size),
                        { vm.mergeAll(sure, toast) },
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                if (visible.isEmpty()) item { EmptyState(DialerIcons.Contacts, stringResource(R.string.duplicates_none), stringResource(R.string.dup_filter_empty)) }
                items(visible, key = { vm.keyOf(it) }) { g ->
                    SectionHeader(stringResource(when (g.reason) {
                        DuplicateGroup.Reason.NAME_AND_NUMBER -> R.string.reason_name_and_number
                        DuplicateGroup.Reason.SAME_NUMBER -> R.string.reason_same_number
                        DuplicateGroup.Reason.SAME_NAME -> R.string.reason_same_name
                        DuplicateGroup.Reason.SIMILAR_NAME -> R.string.reason_similar_name
                    }))
                    // The reason in plain words, so the choice is easy: who, what they share, how sure.
                    val names = g.contacts.map { it.displayName }.distinct()
                    val who = if (names.size == 1) stringResource(R.string.dup_plain_copies, g.contacts.size, names[0]) else names.take(3).joinToString(" · ")
                    Text(
                        when (g.reason) {
                            DuplicateGroup.Reason.NAME_AND_NUMBER -> stringResource(R.string.dup_plain_name_number, who, g.sharedNumber.orEmpty())
                            DuplicateGroup.Reason.SAME_NUMBER -> stringResource(R.string.dup_plain_number, who, g.sharedNumber.orEmpty())
                            DuplicateGroup.Reason.SAME_NAME -> stringResource(R.string.dup_plain_name, who)
                            DuplicateGroup.Reason.SIMILAR_NAME -> stringResource(R.string.dup_plain_similar, who)
                        } + " " + stringResource(R.string.dup_plain_sure, (g.confidence * 100).toInt()),
                        style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary,
                        modifier = Modifier.padding(start = 32.dp, end = 32.dp, bottom = 6.dp),
                    )
                    GroupedSection {
                        g.contacts.forEachIndexed { i, c ->
                            val phone = c.phones.firstOrNull { it.number == g.sharedNumber } ?: c.primaryPhone
                            DialerRow(
                                title = c.displayName,
                                leading = { ContactAvatar(c.displayName, c.thumbnailUri, c.lookupKey, DialerTheme.dimens.avatarRow) },
                                subtitle = phone?.let { ph -> { SubtitleText(ph.number) } },
                            )
                            if (i < g.contacts.lastIndex) RowSeparator()
                        }
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton(stringResource(R.string.ignore), { vm.dismiss(g) }, Modifier.weight(1f), style = PillStyle.Soft)
                            PillButton(stringResource(R.string.link), { vm.merge(g, toast) }, Modifier.weight(1f))
                        }
                    }
                }
                item { Footnote(stringResource(R.string.duplicates_sub)) }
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
    var moveDialog by remember { mutableStateOf(false) }
    if (moveDialog) MoveToGoogleDialog { moveDialog = false }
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

    val googleOn by vm.googleOn.collectAsStateWithLifecycle()
    val cloudConnected by vm.cloudConnected.collectAsStateWithLifecycle()
    val cloudLast by vm.cloudLast.collectAsStateWithLifecycle()
    val consent by vm.consent.collectAsStateWithLifecycle()
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r -> vm.consentResult(r.data) }
    LaunchedEffect(consent) {
        consent?.let { runCatching { consentLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(it).build()) } }
    }
    fun ago(t: Long?) = t?.let { DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString() }

    SettingsPageFrame(stringResource(R.string.backup), onBack) {
        item { SectionHeader(stringResource(R.string.backup_google_header)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.backup_google), googleOn, { vm.setGoogle(it, appVersion) },
                    icon = Icons.Rounded.CloudUpload, iconTint = SettingsBlue,
                    subtitle = if (googleOn) ago(vm.googleLastAt())?.let { stringResource(R.string.backup_google_ready, it) } else null)
                val cloud = vm.cloud
                if (cloud != null) {
                    RowSeparator(inset = 60.dp)
                    if (!cloudConnected) {
                        SettingsNavRow(stringResource(R.string.backup_drive_connect, cloud.displayName), {
                            (context as? android.app.Activity)?.let { vm.connectCloud(it) }
                        }, Icons.Rounded.CloudUpload, SettingsGreen)
                    } else {
                        SettingsNavRow(stringResource(R.string.backup_drive_now, cloud.displayName), { if (!busy) vm.cloudBackup(appVersion) },
                            Icons.Rounded.CloudUpload, SettingsGreen,
                            subtitle = ago(cloudLast)?.let { stringResource(R.string.backup_drive_last, it) } ?: stringResource(R.string.backup_drive_none))
                        RowSeparator(inset = 60.dp)
                        SettingsNavRow(stringResource(R.string.backup_drive_restore, cloud.displayName), { if (!busy) vm.cloudRestore() }, DialerIcons.Resume, SettingsGreen)
                        RowSeparator(inset = 60.dp)
                        SettingsNavRow(stringResource(R.string.backup_drive_vcf, cloud.displayName), { if (!busy) vm.cloudVcf() }, DialerIcons.Contacts, SettingsTeal)
                    }
                }
            }
        }
        item { Footnote(stringResource(R.string.backup_google_foot)) }
        item { SectionHeader(stringResource(R.string.backup_file_header)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.backup_include_notes), includeNotes, { includeNotes = it },
                    icon = DialerIcons.Note, iconTint = SettingsOrange)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.backup_export), {
                    if (!busy) safeLaunch(context) { exportLauncher.launch("git-dailer-backup-${LocalDate.now()}.json") }
                }, DialerIcons.Share, SettingsBlue)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.backup_restore), {
                    if (!busy) safeLaunch(context) { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                }, DialerIcons.Resume, SettingsGreen)
            }
        }
        item { Footnote(stringResource(R.string.backup_intro)) }
        item {
            GroupedSection {
                SettingsNavRow(stringResource(R.string.vcard_export), {
                    if (busy) return@SettingsNavRow
                    if (vm.canReadContacts()) safeLaunch(context) { vcardLauncher.launch("contacts.vcf") } else askContacts()
                }, DialerIcons.Contacts, SettingsTeal,
                    subtitle = vm.vcfLastAt()?.let { stringResource(R.string.vcard_export_last, ago(it).orEmpty()) })
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.move_google), { moveDialog = true }, DialerIcons.Contacts, SettingsBlue)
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

@Composable
private fun MoveToGoogleDialog(onDismiss: () -> Unit) {
    val vm: MoveToGoogleViewModel = hiltViewModel()
    val s by vm.state.collectAsStateWithLifecycle()
    val colors = DialerTheme.colors
    val askWrite = rememberPermissionAction(listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)) { ok -> if (ok) vm.load() }
    LaunchedEffect(Unit) { askWrite() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (!s.moving) onDismiss() },
        title = { Text(stringResource(R.string.move_google)) },
        text = {
            Column {
                when {
                    s.loading -> CircularProgressIndicator()
                    s.result != null -> Text(stringResource(R.string.move_google_done, s.result!!.moved) +
                        if (s.result!!.failed > 0) " " + stringResource(R.string.move_google_failed, s.result!!.failed) else "")
                    s.accounts.isEmpty() -> Text(stringResource(R.string.move_google_no_account))
                    s.phoneOnly.isEmpty() -> Text(stringResource(R.string.move_google_none))
                    else -> {
                        Text(pluralStringResource(R.plurals.move_google_count, s.phoneOnly.size, s.phoneOnly.size))
                        Spacer(Modifier.height(8.dp))
                        Text(s.phoneOnly.take(8).joinToString(", ") { it.name } + if (s.phoneOnly.size > 8) "…" else "",
                            style = DialerTheme.typography.footnote, color = colors.textSecondary)
                        Spacer(Modifier.height(12.dp))
                        s.accounts.forEach { a ->
                            Row(Modifier.fillMaxWidth().clickable { vm.choose(a) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.RadioButton(selected = s.chosen == a, onClick = { vm.choose(a) })
                                Text(a.name.orEmpty(), style = DialerTheme.typography.body, color = colors.textPrimary)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.move_google_note), style = DialerTheme.typography.footnote, color = colors.textSecondary)
                        if (s.moving) { Spacer(Modifier.height(8.dp)); androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    }
                }
            }
        },
        confirmButton = {
            if (s.result == null && s.phoneOnly.isNotEmpty() && s.accounts.isNotEmpty() && !s.loading) {
                androidx.compose.material3.TextButton(onClick = vm::move, enabled = !s.moving && s.chosen != null) { Text(stringResource(R.string.move_google_action)) }
            } else androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        },
        dismissButton = {
            if (s.result == null && !s.moving) androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
