package com.gitdailer.feature.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.model.FamilyUnknown
import com.gitdailer.core.model.ReplyGender
import com.gitdailer.core.model.ReplyLanguage
import com.gitdailer.core.model.SmartSettings
import com.gitdailer.data.preferences.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SafetyViewModel @Inject constructor(private val settings: SettingsRepository) : ViewModel() {
    val smart: StateFlow<SmartSettings> = settings.smart.stateIn(viewModelScope, SharingStarted.Eagerly, SmartSettings())
    val isPro: StateFlow<Boolean> = settings.isPro.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun update(t: (SmartSettings) -> SmartSettings) = viewModelScope.launch { settings.updateSmart(t) }

    /** Family mode also switches on the big-button layout; the user can turn that off again under Appearance. */
    fun setFamilyMode(on: Boolean) = viewModelScope.launch {
        settings.updateSmart { it.copy(familyMode = on) }
        if (on) settings.updateAppearance { it.copy(seniorMode = true) }
    }
}

/** 1.3: scam shield, calling-screen helpers, automatic status, family mode and the opt-in sharing switches. */
@Composable
internal fun SafetyPage(onBack: () -> Unit) {
    val vm: SafetyViewModel = hiltViewModel()
    val s by vm.smart.collectAsStateWithLifecycle()
    val pro by vm.isPro.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val gated: (() -> Unit) -> Unit = { action -> if (pro) action() else Toast.makeText(context, R.string.pro_feature, Toast.LENGTH_LONG).show() }
    var timeFor by remember { mutableStateOf<Int?>(null) }
    var consent by remember { mutableStateOf<String?>(null) }
    var familyEdit by remember { mutableStateOf(false) }
    var koveOff by remember { mutableStateOf(false) }
    val proLine = stringResource(R.string.safety_pro)

    SettingsPageFrame(stringResource(R.string.safety_title), onBack) {
        item { SectionHeader(stringResource(R.string.safety_scam_section)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.safety_scam_shield), s.scamShield, { on -> if (on) gated { vm.update { it.copy(scamShield = true) } } else vm.update { it.copy(scamShield = false) } },
                    icon = DialerIcons.Shield, iconTint = SettingsRed, info = stringResource(R.string.safety_scam_shield_sub) + " " + proLine)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.safety_shared_download), s.sharedSpamDownload, { on -> vm.update { it.copy(sharedSpamDownload = on) } },
                    icon = DialerIcons.Warning, iconTint = SettingsOrange, info = stringResource(R.string.safety_shared_download_sub))
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.safety_share_spam), s.shareSpam, { on -> if (on) consent = "spam" else vm.update { it.copy(shareSpam = false) } },
                    icon = DialerIcons.Shield, iconTint = SettingsBlue, info = stringResource(R.string.safety_share_spam_sub))
                RowSeparator(inset = 60.dp)
                // Kove contract v3. No line under the row: what it does is explained in the dialog when switching it off.
                SettingsToggleRow(stringResource(R.string.safety_kove_share), s.shareWithKove, { on -> if (on) vm.update { it.copy(shareWithKove = true) } else koveOff = true },
                    icon = DialerIcons.Message, iconTint = SettingsGreen)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.safety_daysie_share), s.shareWithDaysie, { on -> vm.update { it.copy(shareWithDaysie = on) } },
                    icon = DialerIcons.Bell, iconTint = SettingsOrange, info = stringResource(R.string.safety_daysie_share_info))
            }
        }
        item { SectionHeader(stringResource(R.string.safety_calls_section)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.safety_why_card), s.whyCard, { on -> if (on) gated { vm.update { it.copy(whyCard = true) } } else vm.update { it.copy(whyCard = false) } },
                    icon = DialerIcons.Info, iconTint = SettingsIndigo, info = stringResource(R.string.safety_why_card_sub) + " " + proLine)
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.safety_busy_replies), s.busyReplies, { on -> if (on) gated { vm.update { it.copy(busyReplies = true) } } else vm.update { it.copy(busyReplies = false) } },
                    icon = DialerIcons.Message, iconTint = SettingsBlue, info = stringResource(R.string.safety_busy_replies_sub) + " " + proLine)
            }
        }
        // Smart replies: the user picks the language and how they sound in Hindi; never guessed. Not Pro-gated.
        item {
            Segmented(
                stringResource(R.string.safety_reply_language),
                listOf(stringResource(R.string.safety_reply_language_english), stringResource(R.string.safety_reply_language_hinglish), stringResource(R.string.safety_reply_language_hindi)),
                s.replyLanguage.ordinal,
            ) { i -> vm.update { it.copy(replyLanguage = ReplyLanguage.entries[i]) } }
        }
        if (s.replyLanguage != ReplyLanguage.ENGLISH) item {
            Segmented(
                stringResource(R.string.safety_reply_gender),
                listOf(stringResource(R.string.safety_reply_gender_neutral), stringResource(R.string.safety_reply_gender_male), stringResource(R.string.safety_reply_gender_female)),
                s.replyGender.ordinal,
            ) { i -> vm.update { it.copy(replyGender = ReplyGender.entries[i]) } }
            Footnote(stringResource(R.string.safety_reply_gender_foot))
        }
        item { SectionHeader(stringResource(R.string.safety_status_section)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.safety_auto_driving), s.autoDriving, { on -> vm.update { it.copy(autoDriving = on) } },
                    icon = DialerIcons.Location, iconTint = SettingsBlue, info = stringResource(R.string.safety_auto_driving_sub))
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.safety_auto_sleeping), s.autoSleeping, { on -> vm.update { it.copy(autoSleeping = on) } },
                    icon = DialerIcons.Bell, iconTint = SettingsPurple, info = stringResource(R.string.safety_auto_sleeping_sub))
                if (s.autoSleeping) {
                    RowSeparator(inset = 16.dp)
                    SettingsNavRow(stringResource(R.string.safety_sleep_from), { timeFor = 0 }, value = minuteLabel(s.sleepStart))
                    RowSeparator(inset = 16.dp)
                    SettingsNavRow(stringResource(R.string.safety_sleep_until), { timeFor = 1 }, value = minuteLabel(s.sleepEnd))
                }
            }
        }
        item { SectionHeader(stringResource(R.string.safety_family_section)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.safety_family_mode), s.familyMode, { on -> if (on) gated { vm.setFamilyMode(true) } else vm.setFamilyMode(false) },
                    icon = DialerIcons.Contacts, iconTint = SettingsGreen, info = stringResource(R.string.safety_family_mode_sub) + " " + proLine)
                if (s.familyMode) {
                    RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(R.string.safety_family_to_assistant), s.familyUnknown == FamilyUnknown.ASSISTANT,
                        { on -> vm.update { it.copy(familyUnknown = if (on) FamilyUnknown.ASSISTANT else FamilyUnknown.SILENCE) } },
                        info = stringResource(R.string.safety_family_to_assistant_sub))
                    RowSeparator(inset = 16.dp)
                    SettingsNavRow(stringResource(R.string.safety_family_contact), { familyEdit = true },
                        value = s.familyContactName.ifBlank { s.familyContactNumber }.ifBlank { stringResource(R.string.safety_family_contact_none) })
                    RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(R.string.safety_family_alert), s.familyScamAlert, { on -> vm.update { it.copy(familyScamAlert = on) } },
                        info = stringResource(R.string.safety_family_alert_sub))
                }
            }
        }
        item { SectionHeader(stringResource(R.string.safety_web_section)) }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.safety_web_sync), s.webSync, { on -> if (on) consent = "web" else vm.update { it.copy(webSync = false) } },
                    icon = DialerIcons.Globe, iconTint = SettingsTeal, info = stringResource(R.string.safety_web_sync_sub))
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    timeFor?.let { which ->
        TimeDialog(initial = if (which == 0) s.sleepStart else s.sleepEnd, onDismiss = { timeFor = null }) { m ->
            vm.update { if (which == 0) it.copy(sleepStart = m) else it.copy(sleepEnd = m) }
            timeFor = null
        }
    }

    consent?.let { which ->
        val spam = which == "spam"
        AlertDialog(
            onDismissRequest = { consent = null },
            title = { Text(stringResource(if (spam) R.string.consent_spam_title else R.string.consent_web_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(if (spam) R.string.consent_spam_body else R.string.consent_web_body))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.update { if (spam) it.copy(shareSpam = true) else it.copy(webSync = true) }
                    consent = null
                }) { Text(stringResource(R.string.consent_agree)) }
            },
            dismissButton = { TextButton(onClick = { consent = null }) { Text(stringResource(R.string.consent_not_now)) } },
        )
    }

    if (koveOff) {
        AlertDialog(
            onDismissRequest = { koveOff = false },
            title = { Text(stringResource(R.string.safety_kove_share)) },
            text = { Text(stringResource(R.string.safety_kove_share_body)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.update { it.copy(shareWithKove = false) }
                    koveOff = false
                }) { Text(stringResource(R.string.safety_kove_share_turn_off)) }
            },
            dismissButton = { TextButton(onClick = { koveOff = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (familyEdit) {
        var name by remember { mutableStateOf(s.familyContactName) }
        var number by remember { mutableStateOf(s.familyContactNumber) }
        AlertDialog(
            onDismissRequest = { familyEdit = false },
            title = { Text(stringResource(R.string.safety_family_contact)) },
            text = {
                Column {
                    OutlinedTextField(name, { name = it.take(40) }, label = { Text(stringResource(R.string.safety_family_name)) }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(number, { number = it.filter { c -> c.isDigit() || c == '+' || c == ' ' }.take(20) },
                        label = { Text(stringResource(R.string.safety_family_number)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.update { it.copy(familyContactName = name.trim(), familyContactNumber = number.trim()) }
                    familyEdit = false
                }) { Text(stringResource(R.string.done)) }
            },
            dismissButton = { TextButton(onClick = { familyEdit = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
