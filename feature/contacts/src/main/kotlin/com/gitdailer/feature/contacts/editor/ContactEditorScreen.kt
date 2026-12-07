package com.gitdailer.feature.contacts.editor

import android.Manifest
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.ui.ActionSheet
import com.gitdailer.core.ui.SheetAction
import com.gitdailer.core.ui.rememberPermissionAction
import com.gitdailer.data.contacts.DraftField
import com.gitdailer.feature.contacts.R
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun ContactEditorScreen(
    onClose: () -> Unit,
    onSaved: () -> Unit,
    onOpenContact: (String) -> Unit = {},
    vm: ContactEditorViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val colors = DialerTheme.colors
    var confirmDiscard by remember { mutableStateOf(false) }
    var photoSheet by remember { mutableStateOf(false) }
    var moreName by rememberSaveable { mutableStateOf(false) }
    var datePicker by rememberSaveable { mutableStateOf<String?>(null) } // "birthday" | "anniversary"
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::setPhoto) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp -> bmp?.let(vm::setPhoto) }
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            vm.setRingtone(r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI))
        }
    }
    val save = rememberPermissionAction(listOf(Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CONTACTS)) { granted -> if (granted) vm.save { onSaved() } }
    val d = s.draft
    BackHandler(enabled = s.dirty) { confirmDiscard = true }

    Column(Modifier.fillMaxSize().background(colors.background).imePadding()) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(52.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { if (s.dirty) confirmDiscard = true else onClose() }) { Text(stringResource(R.string.cancel), color = colors.accent) }
            Text(stringResource(if (s.isNew) R.string.new_contact else R.string.edit_contact), style = DialerTheme.typography.headline,
                color = colors.textPrimary, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            val canSave = !s.saving && !s.loading && !d.isEmpty
            Box(
                Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50)).background(if (canSave) colors.accent else colors.keypadKey)
                    .clickable(enabled = canSave, onClick = save).padding(horizontal = 16.dp, vertical = 7.dp),
            ) { Text(stringResource(R.string.editor_save), style = DialerTheme.typography.bodyStrong, color = if (canSave) colors.onAccent else colors.textTertiary) }
        }
        if (s.loading) return@Column
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Hero(s, onPhoto = { photoSheet = true })
            s.error?.let { e ->
                Text(stringResource(when (e) { EditorError.EMPTY -> R.string.empty_contact; EditorError.BIRTHDAY -> R.string.invalid_birthday; EditorError.SAVE_FAILED -> R.string.save_failed }),
                    color = colors.danger, style = DialerTheme.typography.footnote, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(8.dp))
            }
            AnimatedVisibility(s.duplicates.isNotEmpty()) {
                Column { s.duplicates.forEach { m -> DuplicateCard(m, onOpen = { onOpenContact(m.contact.lookupKey) }, onMerge = { vm.mergeInto(m) { key -> onOpenContact(key) } }) } }
            }

            SectionHeader(stringResource(R.string.editor_name))
            GroupedSection {
                CardField(d.givenName, { v -> vm.update { it.copy(givenName = v) } }, stringResource(R.string.first_name), words = true)
                Divider()
                CardField(d.familyName, { v -> vm.update { it.copy(familyName = v) } }, stringResource(R.string.last_name), words = true)
                if (moreName || d.middleName.isNotBlank() || d.prefix.isNotBlank() || d.suffix.isNotBlank() || d.nickname.isNotBlank()) {
                    Divider(); CardField(d.prefix, { v -> vm.update { it.copy(prefix = v) } }, stringResource(R.string.name_prefix), words = true)
                    Divider(); CardField(d.middleName, { v -> vm.update { it.copy(middleName = v) } }, stringResource(R.string.middle_name), words = true)
                    Divider(); CardField(d.suffix, { v -> vm.update { it.copy(suffix = v) } }, stringResource(R.string.name_suffix), words = true)
                    Divider(); CardField(d.nickname, { v -> vm.update { it.copy(nickname = v) } }, stringResource(R.string.nickname), words = true)
                } else {
                    Divider(); AddRow(stringResource(R.string.more_fields)) { moreName = true }
                }
            }

            SectionHeader(stringResource(R.string.phone))
            TypedFields(d.phones, PHONE_TYPES, KeyboardType.Phone, stringResource(R.string.phone), stringResource(R.string.add_phone),
                { list -> vm.update { it.copy(phones = list) } }, CommonDataKinds.Phone.TYPE_MOBILE, hint = vm::phoneHint)
            SectionHeader(stringResource(R.string.email))
            TypedFields(d.emails, EMAIL_TYPES, KeyboardType.Email, stringResource(R.string.email), stringResource(R.string.add_email),
                { list -> vm.update { it.copy(emails = list) } }, CommonDataKinds.Email.TYPE_HOME)

            SectionHeader(stringResource(R.string.editor_work))
            GroupedSection {
                CardField(d.company, { v -> vm.update { it.copy(company = v) } }, stringResource(R.string.company), words = true, icon = DialerIcons.Business)
                Divider()
                CardField(d.jobTitle, { v -> vm.update { it.copy(jobTitle = v) } }, stringResource(R.string.job_title), words = true)
            }

            SectionHeader(stringResource(R.string.editor_dates))
            GroupedSection {
                DateRow(DialerIcons.Cake, stringResource(R.string.editor_birthday), d.birthday, { datePicker = "birthday" }) { vm.update { it.copy(birthday = "") } }
                Divider()
                DateRow(DialerIcons.Event, stringResource(R.string.editor_anniversary), d.anniversary, { datePicker = "anniversary" }) { vm.update { it.copy(anniversary = "") } }
            }

            SectionHeader(stringResource(R.string.address))
            TypedFields(d.addresses, ADDRESS_TYPES, KeyboardType.Text, stringResource(R.string.address), stringResource(R.string.add_address),
                { list -> vm.update { it.copy(addresses = list) } }, CommonDataKinds.StructuredPostal.TYPE_HOME, multiline = true)

            SectionHeader(stringResource(R.string.more_info))
            GroupedSection {
                d.websites.forEachIndexed { i, w ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CardField(w, { v -> vm.update { it.copy(websites = it.websites.toMutableList().also { l -> l[i] = v }) } }, stringResource(R.string.website),
                            Modifier.weight(1f), keyboard = KeyboardType.Uri, icon = DialerIcons.Web)
                        BareIconButton(DialerIcons.Close, stringResource(R.string.remove), { vm.update { it.copy(websites = it.websites.filterIndexed { j, _ -> j != i }) } }, tint = colors.textTertiary)
                    }
                    Divider()
                }
                AddRow(stringResource(R.string.add_website)) { vm.update { it.copy(websites = it.websites + "") } }
                Divider()
                CardField(d.note, { v -> vm.update { it.copy(note = v) } }, stringResource(R.string.note), singleLine = false, icon = DialerIcons.Note)
            }

            SectionHeader(stringResource(R.string.editor_options))
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.editor_favourite), d.starred, { v -> vm.update { it.copy(starred = v) } }, icon = DialerIcons.Star, iconTint = colors.warning)
                SettingsNavRow(
                    stringResource(R.string.editor_ringtone), {
                        ringtonePicker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, d.ringtone?.let(Uri::parse)))
                    },
                    icon = DialerIcons.Bell, value = s.ringtoneTitle ?: stringResource(R.string.editor_ringtone_default),
                )
                SettingsToggleRow(stringResource(R.string.editor_voicemail), d.sendToVoicemail, { v -> vm.update { it.copy(sendToVoicemail = v) } },
                    icon = DialerIcons.Voicemail, iconTint = colors.danger)
            }

            if (s.isNew && s.accounts.size > 1) {
                SectionHeader(stringResource(R.string.save_to))
                GroupedSection {
                    val device = stringResource(R.string.device_account)
                    s.accounts.forEachIndexed { i, a ->
                        if (i > 0) Divider()
                        val selected = d.account == a
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.update { it.copy(account = a) } }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (a.isDeviceLocal) DialerIcons.Lock else DialerIcons.Backup, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.name ?: device, style = DialerTheme.typography.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(stringResource(if (a.isDeviceLocal) R.string.editor_account_device_sub else R.string.editor_account_sync_sub),
                                    style = DialerTheme.typography.footnote, color = colors.textSecondary)
                            }
                            if (selected) Icon(DialerIcons.Check, null, tint = colors.accent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
        }
    }

    if (photoSheet) {
        ActionSheet(stringResource(R.string.editor_photo), null, buildList {
            add(SheetAction(stringResource(R.string.editor_take_photo), DialerIcons.Add) { camera.launch(null) })
            add(SheetAction(stringResource(R.string.editor_choose_photo), DialerIcons.Person) { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
            if (s.hasPhoto) add(SheetAction(stringResource(R.string.remove_photo), DialerIcons.Delete, destructive = true) { vm.removePhoto() })
        }) { photoSheet = false }
    }
    datePicker?.let { which ->
        val current = if (which == "birthday") d.birthday else d.anniversary
        EventDatePicker(current, onDismiss = { datePicker = null }) { value ->
            datePicker = null
            vm.update { if (which == "birthday") it.copy(birthday = value) else it.copy(anniversary = value) }
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.discard_title)) },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onClose() }) { Text(stringResource(R.string.discard), color = colors.danger) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.keep_editing)) } },
        )
    }
}

@Composable
private fun Hero(s: EditorUiState, onPhoto: () -> Unit) {
    val colors = DialerTheme.colors
    val d = s.draft
    val photoLabel = stringResource(if (s.hasPhoto) R.string.change_photo else R.string.add_photo)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(108.dp).clickable(onClick = onPhoto).semantics { contentDescription = photoLabel }) {
            Box(Modifier.fillMaxSize().clip(CircleShape)) {
                val preview = s.photoPreview
                if (preview != null) Image(preview.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else ContactAvatar(d.displayNameForValidation.ifBlank { null }, s.existingPhotoUri, d.contactId?.toString() ?: "new", 108.dp)
            }
            Box(
                Modifier.align(Alignment.BottomEnd).offset((-2).dp, (-2).dp).size(32.dp).clip(CircleShape).background(colors.accent)
                    .border(2.dp, colors.background, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(if (s.hasPhoto) DialerIcons.Edit else DialerIcons.Add, null, tint = colors.onAccent, modifier = Modifier.size(16.dp)) }
        }
        Spacer(Modifier.height(10.dp))
        val name = d.displayNameForValidation
        Text(name.ifBlank { stringResource(R.string.new_contact) }, style = DialerTheme.typography.title,
            color = if (name.isBlank()) colors.textTertiary else colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp))
        val sub = listOf(d.jobTitle, d.company).filter { it.isNotBlank() }.joinToString(" · ")
        if (sub.isNotEmpty()) Text(sub, style = DialerTheme.typography.footnote, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(onClick = onPhoto) { Text(photoLabel, color = colors.accent, style = DialerTheme.typography.footnote) }
    }
}

@Composable
private fun DuplicateCard(m: DuplicateMatch, onOpen: () -> Unit, onMerge: () -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(colors.warningSoft).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ContactAvatar(m.contact.displayName, m.contact.thumbnailUri, m.contact.lookupKey, 36.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                if (m.byPhone != null) stringResource(R.string.editor_duplicate_phone, m.contact.displayName) else stringResource(R.string.editor_duplicate_name, m.contact.displayName),
                style = DialerTheme.typography.callout, color = colors.textPrimary, modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onOpen) { Text(stringResource(R.string.editor_open), color = colors.accent) }
            TextButton(onClick = onMerge) { Text(stringResource(R.string.editor_merge, m.contact.displayName), color = colors.accent, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(0.5.dp).background(DialerTheme.colors.separator))

@Composable
private fun AddRow(label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(DialerTheme.colors.call), contentAlignment = Alignment.Center) {
            Icon(DialerIcons.Add, null, tint = DialerTheme.colors.onCall, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(label, style = DialerTheme.typography.body, color = DialerTheme.colors.accent)
    }
}

@Composable
private fun CardField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    words: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    icon: ImageVector? = null,
    supporting: String? = null,
) {
    val colors = DialerTheme.colors
    Row(modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = colors.textTertiary, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = singleLine, minLines = if (singleLine) 1 else 3,
                textStyle = DialerTheme.typography.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(capitalization = if (words) KeyboardCapitalization.Words else KeyboardCapitalization.Sentences, keyboardType = keyboard),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder },
                decorationBox = { inner ->
                    Box { if (value.isEmpty()) Text(placeholder, style = DialerTheme.typography.body, color = colors.textTertiary); inner() }
                },
            )
            if (supporting != null) Text(supporting, style = DialerTheme.typography.caption, color = colors.textSecondary, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

private data class TypeOption(val type: Int, val label: (android.content.res.Resources) -> String)

private val PHONE_TYPES = listOf(CommonDataKinds.Phone.TYPE_MOBILE, CommonDataKinds.Phone.TYPE_HOME, CommonDataKinds.Phone.TYPE_WORK,
    CommonDataKinds.Phone.TYPE_MAIN, CommonDataKinds.Phone.TYPE_OTHER).map { t -> TypeOption(t) { r -> CommonDataKinds.Phone.getTypeLabel(r, t, null).toString() } }
private val EMAIL_TYPES = listOf(CommonDataKinds.Email.TYPE_HOME, CommonDataKinds.Email.TYPE_WORK, CommonDataKinds.Email.TYPE_MOBILE, CommonDataKinds.Email.TYPE_OTHER)
    .map { t -> TypeOption(t) { r -> CommonDataKinds.Email.getTypeLabel(r, t, null).toString() } }
private val ADDRESS_TYPES = listOf(CommonDataKinds.StructuredPostal.TYPE_HOME, CommonDataKinds.StructuredPostal.TYPE_WORK, CommonDataKinds.StructuredPostal.TYPE_OTHER)
    .map { t -> TypeOption(t) { r -> CommonDataKinds.StructuredPostal.getTypeLabel(r, t, null).toString() } }

/** A card of label-typed values: a type chip, the value, a remove button, and an "add" row. */
@Composable
private fun TypedFields(
    values: List<DraftField>,
    types: List<TypeOption>,
    keyboard: KeyboardType,
    placeholder: String,
    addLabel: String,
    onChange: (List<DraftField>) -> Unit,
    defaultType: Int,
    multiline: Boolean = false,
    hint: ((String) -> String?)? = null,
) {
    val res = LocalResources.current
    val colors = DialerTheme.colors
    GroupedSection {
        values.forEachIndexed { i, f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                var open by remember { mutableStateOf(false) }
                Box(Modifier.padding(start = 12.dp)) {
                    val label = f.label ?: types.firstOrNull { it.type == f.type }?.label?.invoke(res) ?: types.first().label(res)
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(colors.accentSoft).clickable { open = true }.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label, style = DialerTheme.typography.footnote, color = colors.accent, maxLines = 1)
                    }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        types.forEach { t -> DropdownMenuItem(text = { Text(t.label(res)) }, onClick = { open = false; onChange(values.toMutableList().also { it[i] = f.copy(type = t.type, label = null) }) }) }
                    }
                }
                CardField(
                    f.value, { v -> onChange(values.toMutableList().also { it[i] = f.copy(value = v) }) }, placeholder, Modifier.weight(1f),
                    keyboard = keyboard, singleLine = !multiline, supporting = hint?.invoke(f.value),
                )
                BareIconButton(DialerIcons.Close, stringResource(R.string.remove), { onChange(values.filterIndexed { j, _ -> j != i }) }, tint = colors.textTertiary)
            }
            Divider()
        }
        AddRow(addLabel) { onChange(values + DraftField(type = defaultType)) }
    }
}

@Composable
private fun DateRow(icon: ImageVector, label: String, value: String, onPick: () -> Unit, onClear: () -> Unit) {
    val colors = DialerTheme.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onPick).heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = colors.textTertiary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = DialerTheme.typography.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
        if (value.isBlank()) {
            Text(stringResource(R.string.editor_add_date), style = DialerTheme.typography.callout, color = colors.accent, modifier = Modifier.padding(end = 12.dp))
        } else {
            Text(formatEventDate(value), style = DialerTheme.typography.callout, color = colors.textSecondary)
            BareIconButton(DialerIcons.Close, stringResource(R.string.remove), onClear, tint = colors.textTertiary)
        }
    }
}

private fun formatEventDate(value: String): String = runCatching {
    val locale = Locale.getDefault()
    if (value.startsWith("--")) MonthDay.parse(value).atYear(2000).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale))
    else LocalDate.parse(value).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
}.getOrDefault(value)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventDatePicker(current: String, onDismiss: () -> Unit, onPicked: (String) -> Unit) {
    val colors = DialerTheme.colors
    val initial = runCatching {
        val date = if (current.startsWith("--")) MonthDay.parse(current).atYear(2000) else LocalDate.parse(current)
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }.getOrNull()
    val state = rememberDatePickerState(initialSelectedDateMillis = initial)
    var noYear by remember { mutableStateOf(current.startsWith("--")) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                val date = Instant.ofEpochMilli(state.selectedDateMillis ?: return@TextButton).atZone(ZoneOffset.UTC).toLocalDate()
                onPicked(if (noYear) "--%02d-%02d".format(Locale.ROOT, date.monthValue, date.dayOfMonth) else date.toString())
            }) { Text(stringResource(R.string.done), color = colors.accent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        com.gitdailer.feature.contacts.detail.CompactDatePicker(state, Modifier.weight(1f, fill = false)) {
            Row(Modifier.fillMaxWidth().clickable { noYear = !noYear }.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(noYear, { noYear = it }, colors = CheckboxDefaults.colors(checkedColor = colors.accent))
                Text(stringResource(R.string.editor_year_unknown), style = DialerTheme.typography.body, color = colors.textPrimary,
                    maxLines = 2, modifier = Modifier.weight(1f))
            }
        }
    }
}
