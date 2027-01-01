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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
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
    val toast: (Boolean) -> Unit = { ok -> Toast.makeText(context, if (ok) R.string.link_done else R.string.link_failed, Toast.LENGTH_SHORT).show() }

    // Owner, 26 Dec 2026: no paragraphs. One coloured reason per card, everything at once from the top,
    // and the explanation behind the info icon.
    var about by rememberSaveable { mutableStateOf(false) }
    var confirmAll by rememberSaveable { mutableStateOf(false) }
    if (about) androidx.compose.material3.AlertDialog(
        onDismissRequest = { about = false }, title = { Text(stringResource(R.string.duplicates)) },
        text = { Text(stringResource(R.string.duplicates_sub)) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { about = false }) { Text(stringResource(R.string.done)) } },
    )
    if (confirmAll) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmAll = false },
        title = { Text(pluralStringResource(R.plurals.dup_link_everything, visible.size, visible.size)) },
        text = { Text(stringResource(R.string.duplicates_sub)) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmAll = false; vm.mergeAll(visible, toast) }) { Text(stringResource(R.string.dup_link_all_yes)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmAll = false }) { Text(stringResource(R.string.cancel)) } },
    )
    SettingsPageFrame(stringResource(R.string.duplicates), onBack, actions = {
        com.gitdailer.core.designsystem.component.BareIconButton(DialerIcons.InfoOutline, stringResource(R.string.dup_about), { about = true })
    }) {
        when {
            !s.hasPermission -> item {
                PermissionPrompt(DialerIcons.Contacts, stringResource(R.string.duplicates), stringResource(R.string.duplicates_permission), stringResource(R.string.allow), askContacts)
            }
            s.loading -> item { CircularProgressIndicator(Modifier.padding(32.dp)) }
            open.isEmpty() -> item { EmptyState(DialerIcons.Contacts, stringResource(R.string.duplicates_none), "") }
            else -> {
                item {
                    SegmentedControl(
                        listOf(stringResource(R.string.dup_filter_all, open.size), stringResource(R.string.dup_filter_number), stringResource(R.string.dup_filter_name)),
                        filter, { filter = it }, Modifier.padding(top = 4.dp, bottom = 8.dp),
                    )
                }
                if (visible.isNotEmpty()) item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton(stringResource(R.string.dup_ignore_all), { vm.dismissAll(visible) }, Modifier.weight(1f), style = PillStyle.Soft)
                        PillButton(stringResource(R.string.dup_link_all_count, visible.size), { confirmAll = true }, Modifier.weight(1f))
                    }
                }
                if (visible.isEmpty()) item { EmptyState(DialerIcons.Contacts, stringResource(R.string.duplicates_none), stringResource(R.string.dup_filter_empty)) }
                items(visible, key = { vm.keyOf(it) }) { g ->
                    val byNumber = g.reason == DuplicateGroup.Reason.NAME_AND_NUMBER || g.reason == DuplicateGroup.Reason.SAME_NUMBER
                    // "Same name" only when the names really read the same; "Rajat" and "Rajat New" are similar.
                    val sameWords = g.contacts.map { it.displayName.trim().lowercase() }.distinct().size == 1
                    val label = when {
                        g.reason == DuplicateGroup.Reason.NAME_AND_NUMBER -> R.string.reason_name_and_number
                        g.reason == DuplicateGroup.Reason.SAME_NUMBER -> R.string.reason_same_number
                        g.reason == DuplicateGroup.Reason.SAME_NAME && sameWords -> R.string.reason_same_name
                        else -> R.string.reason_similar_name
                    }
                    val tint = if (byNumber) SettingsGreen else if (label == R.string.reason_same_name) SettingsOrange else SettingsGray
                    Spacer(Modifier.height(12.dp))
                    GroupedSection {
                        Row(Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).background(tint.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.Icon(if (byNumber) DialerIcons.Call else DialerIcons.Contacts, null, tint = tint, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(label), style = DialerTheme.typography.footnote, color = tint)
                            }
                        }
                        g.contacts.forEachIndexed { i, c ->
                            val shared = c.phones.firstOrNull { it.number == g.sharedNumber }
                            val shown = (listOfNotNull(shared) + c.phones).distinctBy { it.number }.take(2)
                                .joinToString(" · ") { android.telephony.PhoneNumberUtils.formatNumber(it.number, java.util.Locale.getDefault().country) ?: it.number }
                            DialerRow(
                                title = c.displayName,
                                leading = { ContactAvatar(c.displayName, c.thumbnailUri, c.lookupKey, DialerTheme.dimens.avatarRow) },
                                subtitle = shown.takeIf { it.isNotEmpty() }?.let { t -> { SubtitleText(t) } },
                            )
                            if (i < g.contacts.lastIndex) RowSeparator()
                        }
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton(stringResource(R.string.ignore), { vm.dismiss(g) }, Modifier.weight(1f), style = PillStyle.Soft)
                            PillButton(stringResource(R.string.link), { vm.merge(g, toast) }, Modifier.weight(1f))
                        }
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
internal fun RemindersPage(onBack: () -> Unit) {
    val vm: RemindersViewModel = hiltViewModel()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // "Add to Daysie": shown only when Daysie 1.5.4+ answers the INSERT intent. "Added" only after the user's Save there.
    val daysie = remember { com.gitdailer.data.local.DaysieEvents.available(context.packageManager) }
    val addToDaysie = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (com.gitdailer.data.local.DaysieEvents.saved(result.resultCode)) Toast.makeText(context, R.string.reminder_added_daysie, Toast.LENGTH_SHORT).show()
    }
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (daysie) {
                                    val title = stringResource(R.string.reminder_daysie_title, who)
                                    androidx.compose.material3.TextButton(onClick = {
                                        val event = com.gitdailer.data.local.DaysieEvents.forReminder(r, title)
                                        try { addToDaysie.launch(com.gitdailer.data.local.DaysieEvents.intent(event)) } catch (_: ActivityNotFoundException) {}
                                    }) {
                                        androidx.compose.material3.Text(stringResource(R.string.reminder_add_daysie), color = DialerTheme.colors.accent)
                                    }
                                }
                                androidx.compose.material3.TextButton(onClick = { vm.cancel(r.id) }) {
                                    androidx.compose.material3.Text(stringResource(R.string.reminder_cancel), color = DialerTheme.colors.danger)
                                }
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
    // Drive connects by itself while "Back up with Google" is on: silently when already allowed.
    var triedConnect by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(googleOn) {
        if (googleOn && !cloudConnected && !triedConnect && vm.cloud != null) { triedConnect = true; (context as? android.app.Activity)?.let { vm.connectCloud(it) } }
    }
    fun ago(t: Long?) = t?.let { DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString() }

    SettingsPageFrame(stringResource(R.string.backup), onBack) {
        item { SectionHeader(stringResource(R.string.backup_google_header)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.backup_google), googleOn, { on ->
                    vm.setGoogle(on, appVersion)
                    if (on && !cloudConnected) (context as? android.app.Activity)?.let { vm.connectCloud(it) }
                }, icon = Icons.Rounded.CloudUpload, iconTint = SettingsBlue,
                    info = listOfNotNull(stringResource(R.string.backup_google_foot),
                        if (googleOn) ago(vm.googleLastAt())?.let { stringResource(R.string.backup_google_ready, it) } else null).joinToString("\n\n"))
                val cloud = vm.cloud
                // Owner, 26 Dec 2026: no "Connect Google Drive" row. Drive connects by itself with the switch
                // (Google may ask once for permission); its rows appear when it is connected.
                if (cloud != null && googleOn && cloudConnected) {
                    RowSeparator(inset = 60.dp)
                    run {
                        SettingsNavRow(stringResource(R.string.backup_drive_now, cloud.displayName), { if (!busy) vm.cloudBackup(appVersion) },
                            Icons.Rounded.CloudUpload, SettingsGreen,
                            value = ago(cloudLast))
                        RowSeparator(inset = 60.dp)
                        SettingsNavRow(stringResource(R.string.backup_drive_restore, cloud.displayName), { if (!busy) vm.cloudRestore() }, DialerIcons.Resume, SettingsGreen)
                        RowSeparator(inset = 60.dp)
                        SettingsNavRow(stringResource(R.string.backup_drive_vcf, cloud.displayName), { if (!busy) vm.cloudVcf() }, DialerIcons.Contacts, SettingsTeal)
                    }
                }
            }
        }
        item { SectionHeader(stringResource(R.string.backup_file_header)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.backup_include_notes), includeNotes, { includeNotes = it },
                    icon = DialerIcons.Note, iconTint = SettingsOrange)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.backup_export), {
                    if (!busy) safeLaunch(context) { exportLauncher.launch("git-dailer-backup-${LocalDate.now()}.json") }
                }, DialerIcons.Share, SettingsBlue, info = stringResource(R.string.backup_intro))
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.backup_restore), {
                    if (!busy) safeLaunch(context) { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                }, DialerIcons.Resume, SettingsGreen)
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
        item {
            GroupedSection {
                SettingsNavRow(stringResource(R.string.vcard_export), {
                    if (busy) return@SettingsNavRow
                    if (vm.canReadContacts()) safeLaunch(context) { vcardLauncher.launch("contacts.vcf") } else askContacts()
                }, DialerIcons.Contacts, SettingsTeal,
                    value = vm.vcfLastAt()?.let { ago(it) })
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
