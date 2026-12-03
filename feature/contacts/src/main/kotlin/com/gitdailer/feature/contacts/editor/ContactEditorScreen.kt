package com.gitdailer.feature.contacts.editor

import android.Manifest
import android.provider.ContactsContract.CommonDataKinds
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.ui.rememberPermissionAction
import com.gitdailer.data.contacts.DraftField
import com.gitdailer.feature.contacts.R

@Composable
fun ContactEditorScreen(
    onClose: () -> Unit,
    onSaved: () -> Unit,
    vm: ContactEditorViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = DialerTheme.colors
    var confirmDiscard by remember { mutableStateOf(false) }
    var moreFields by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::setPhoto) }
    val save = rememberPermissionAction(listOf(Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CONTACTS)) { granted -> if (granted) vm.save { onSaved() } }
    val d = s.draft
    BackHandler(enabled = s.dirty) { confirmDiscard = true }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { if (s.dirty) confirmDiscard = true else onClose() }) { Text(stringResource(R.string.cancel), color = colors.accent) }
            Text(stringResource(if (s.isNew) R.string.new_contact else R.string.edit_contact), style = DialerTheme.typography.headline,
                color = colors.textPrimary, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton(onClick = save, enabled = !s.saving && !s.loading) { Text(stringResource(R.string.done), color = colors.accent, style = DialerTheme.typography.headline) }
        }
        if (s.loading) return@Column
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(112.dp).clip(CircleShape).clickable {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    val preview = s.photoPreview
                    if (preview != null) Image(preview.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else ContactAvatar(d.displayNameForValidation.ifBlank { null }, s.existingPhotoUri, d.contactId?.toString() ?: "new", 112.dp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Text(stringResource(if (s.photoPreview != null || s.existingPhotoUri != null) R.string.change_photo else R.string.add_photo), color = colors.accent)
                    }
                    if (s.photoPreview != null || s.existingPhotoUri != null) TextButton(onClick = vm::removePhoto) { Text(stringResource(R.string.remove_photo), color = colors.danger) }
                }
            }
            s.error?.let { e ->
                Text(stringResource(when (e) { EditorError.EMPTY -> R.string.empty_contact; EditorError.BIRTHDAY -> R.string.invalid_birthday; EditorError.SAVE_FAILED -> R.string.save_failed }),
                    color = colors.danger, style = DialerTheme.typography.footnote, modifier = Modifier.padding(vertical = 6.dp))
            }
            if (s.isNew && s.accounts.size > 1) AccountPicker(s, vm)
            Field(d.givenName, { v -> vm.update { it.copy(givenName = v) } }, R.string.first_name, words = true)
            Field(d.familyName, { v -> vm.update { it.copy(familyName = v) } }, R.string.last_name, words = true)
            if (moreFields || d.middleName.isNotBlank() || d.prefix.isNotBlank() || d.suffix.isNotBlank() || d.nickname.isNotBlank()) {
                Field(d.prefix, { v -> vm.update { it.copy(prefix = v) } }, R.string.name_prefix, words = true)
                Field(d.middleName, { v -> vm.update { it.copy(middleName = v) } }, R.string.middle_name, words = true)
                Field(d.suffix, { v -> vm.update { it.copy(suffix = v) } }, R.string.name_suffix, words = true)
                Field(d.nickname, { v -> vm.update { it.copy(nickname = v) } }, R.string.nickname, words = true)
            }
            Field(d.company, { v -> vm.update { it.copy(company = v) } }, R.string.company, words = true)
            Field(d.jobTitle, { v -> vm.update { it.copy(jobTitle = v) } }, R.string.job_title, words = true)

            SectionHeader(stringResource(R.string.phone))
            MultiField(d.phones, PHONE_TYPES, KeyboardType.Phone, R.string.phone, R.string.add_phone,
                { list -> vm.update { it.copy(phones = list) } }, CommonDataKinds.Phone.TYPE_MOBILE)
            SectionHeader(stringResource(R.string.email))
            MultiField(d.emails, EMAIL_TYPES, KeyboardType.Email, R.string.email, R.string.add_email,
                { list -> vm.update { it.copy(emails = list) } }, CommonDataKinds.Email.TYPE_HOME)
            SectionHeader(stringResource(R.string.address))
            MultiField(d.addresses, ADDRESS_TYPES, KeyboardType.Text, R.string.address, R.string.add_address,
                { list -> vm.update { it.copy(addresses = list) } }, CommonDataKinds.StructuredPostal.TYPE_HOME)
            SectionHeader(stringResource(R.string.more_info))
            d.websites.forEachIndexed { i, w ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Field(w, { v -> vm.update { it.copy(websites = it.websites.toMutableList().also { l -> l[i] = v }) } }, R.string.website, Modifier.weight(1f), keyboard = KeyboardType.Uri)
                    BareIconButton(DialerIcons.Close, stringResource(R.string.remove), { vm.update { it.copy(websites = it.websites.filterIndexed { j, _ -> j != i }) } }, tint = colors.danger)
                }
            }
            TextButton(onClick = { vm.update { it.copy(websites = it.websites + "") } }) { Text(stringResource(R.string.add_website), color = colors.accent) }
            Field(d.birthday, { v -> vm.update { it.copy(birthday = v) } }, R.string.birthday_hint, keyboard = KeyboardType.Ascii)
            Field(d.note, { v -> vm.update { it.copy(note = v) } }, R.string.note, singleLine = false)
            if (!moreFields) TextButton(onClick = { moreFields = true }) { Text(stringResource(R.string.more_fields), color = colors.accent) }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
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
private fun AccountPicker(s: EditorUiState, vm: ContactEditorViewModel) {
    var open by remember { mutableStateOf(false) }
    val device = stringResource(R.string.device_account)
    Box(Modifier.padding(vertical = 6.dp)) {
        PillButton(stringResource(R.string.save_to) + ": " + (s.draft.account?.name ?: device), { open = true }, style = PillStyle.Soft)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            s.accounts.forEach { a ->
                DropdownMenuItem(text = { Text(a.name ?: device) }, onClick = { open = false; vm.update { it.copy(account = a) } })
            }
        }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: Int,
    modifier: Modifier = Modifier.fillMaxWidth(),
    words: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
) {
    val colors = DialerTheme.colors
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(stringResource(label)) },
        singleLine = singleLine, minLines = if (singleLine) 1 else 3,
        keyboardOptions = KeyboardOptions(capitalization = if (words) KeyboardCapitalization.Words else KeyboardCapitalization.Sentences, keyboardType = keyboard),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colors.accent, focusedLabelColor = colors.accent, cursorColor = colors.accent),
        modifier = modifier.padding(vertical = 4.dp),
    )
}

private data class TypeOption(val type: Int, val label: (android.content.res.Resources) -> String)

private val PHONE_TYPES = listOf(CommonDataKinds.Phone.TYPE_MOBILE, CommonDataKinds.Phone.TYPE_HOME, CommonDataKinds.Phone.TYPE_WORK,
    CommonDataKinds.Phone.TYPE_MAIN, CommonDataKinds.Phone.TYPE_OTHER).map { t -> TypeOption(t) { r -> CommonDataKinds.Phone.getTypeLabel(r, t, null).toString() } }
private val EMAIL_TYPES = listOf(CommonDataKinds.Email.TYPE_HOME, CommonDataKinds.Email.TYPE_WORK, CommonDataKinds.Email.TYPE_MOBILE, CommonDataKinds.Email.TYPE_OTHER)
    .map { t -> TypeOption(t) { r -> CommonDataKinds.Email.getTypeLabel(r, t, null).toString() } }
private val ADDRESS_TYPES = listOf(CommonDataKinds.StructuredPostal.TYPE_HOME, CommonDataKinds.StructuredPostal.TYPE_WORK, CommonDataKinds.StructuredPostal.TYPE_OTHER)
    .map { t -> TypeOption(t) { r -> CommonDataKinds.StructuredPostal.getTypeLabel(r, t, null).toString() } }

@Composable
private fun MultiField(
    values: List<DraftField>,
    types: List<TypeOption>,
    keyboard: KeyboardType,
    label: Int,
    addLabel: Int,
    onChange: (List<DraftField>) -> Unit,
    defaultType: Int,
) {
    val res = LocalResources.current
    val colors = DialerTheme.colors
    values.forEachIndexed { i, f ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            var open by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { open = true }, modifier = Modifier.width(96.dp)) {
                    Text(f.label ?: types.firstOrNull { it.type == f.type }?.label?.invoke(res) ?: types.first().label(res), color = colors.accent, maxLines = 1)
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    types.forEach { t -> DropdownMenuItem(text = { Text(t.label(res)) }, onClick = { open = false; onChange(values.toMutableList().also { it[i] = f.copy(type = t.type, label = null) }) }) }
                }
            }
            Field(f.value, { v -> onChange(values.toMutableList().also { it[i] = f.copy(value = v) }) }, label, Modifier.weight(1f), keyboard = keyboard, singleLine = keyboard != KeyboardType.Text)
            BareIconButton(DialerIcons.Close, stringResource(R.string.remove), { onChange(values.filterIndexed { j, _ -> j != i }) }, tint = colors.danger)
        }
    }
    TextButton(onClick = { onChange(values + DraftField(type = defaultType)) }) { Text(stringResource(addLabel), color = colors.accent) }
}
