package com.gitdailer.feature.assistant

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SegmentedControl
import com.gitdailer.core.designsystem.component.SettingsIcon
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

/**
 * Call assistant → My details, as its own page in the style of iOS Settings: grouped cards with
 * label-and-value rows, a segmented voice choice, a checkmark list for "Right now" and one Save button.
 */
@Composable
internal fun AssistantDetailsPage(saved: AssistantProfile, vm: CallAssistantViewModel, onBack: () -> Unit) {
    val colors = DialerTheme.colors
    var name by rememberSaveable(saved.ownerName) { mutableStateOf(saved.ownerName) }
    var business by rememberSaveable(saved.businessName) { mutableStateOf(saved.businessName) }
    var myNumber by rememberSaveable(saved.myNumber) { mutableStateOf(saved.myNumber) }
    var note by rememberSaveable(saved.ownerNote) { mutableStateOf(saved.ownerNote) }
    var voice by rememberSaveable(saved.voice) { mutableStateOf(saved.voice) }
    var availability by rememberSaveable(saved.availability) { mutableStateOf(saved.availability) }
    var backOn by rememberSaveable(saved.backOn) { mutableStateOf(saved.backOn) }
    var shareable by rememberSaveable(saved.shareableInfo) { mutableStateOf(saved.shareableInfo) }
    var businessMode by rememberSaveable(saved.businessMode) { mutableStateOf(saved.businessMode) }
    var faq by rememberSaveable(saved.faq) { mutableStateOf(saved.faq) }
    var bookingOn by rememberSaveable(saved.bookingOn) { mutableStateOf(saved.bookingOn) }
    var bookingInfo by rememberSaveable(saved.bookingInfo) { mutableStateOf(saved.bookingInfo) }
    var nameError by remember { mutableStateOf(false) }
    var savedOk by remember { mutableStateOf(false) }
    fun edited() { savedOk = false }

    val noteChips = listOf(R.string.assistant_note_meeting, R.string.assistant_note_driving, R.string.assistant_note_busy).map { stringResource(it) }
    val backChips = listOf(R.string.assistant_back_today, R.string.assistant_back_tomorrow, R.string.assistant_back_monday).map { stringResource(it) }

    Frame(stringResource(R.string.dash_edit), onBack) {
        // About you
        item { SectionHeader(stringResource(R.string.details_about)) }
        item {
            GroupedSection {
                FormRow(stringResource(R.string.details_name), name, { name = it.take(AssistantProfile.MAX_NAME); nameError = false; edited() },
                    stringResource(R.string.details_required), capitalization = KeyboardCapitalization.Words, error = nameError)
                RowSeparator(inset = 16.dp)
                FormRow(stringResource(R.string.details_business), business, { business = it.take(AssistantProfile.MAX_BUSINESS); edited() },
                    stringResource(R.string.details_optional), capitalization = KeyboardCapitalization.Words)
                RowSeparator(inset = 16.dp)
                FormRow(stringResource(R.string.details_mobile), myNumber, { myNumber = it.take(16); edited() },
                    "+91…", keyboardType = KeyboardType.Phone)
            }
        }
        item { Foot(if (nameError) stringResource(R.string.assistant_name_needed) else stringResource(R.string.details_about_foot), error = nameError) }

        // Voice
        item { SectionHeader(stringResource(R.string.details_voice)) }
        item {
            SegmentedControl(
                listOf(stringResource(R.string.assistant_voice_female), stringResource(R.string.assistant_voice_male)),
                if (voice == AssistantVoice.FEMALE) 0 else 1,
                { voice = if (it == 0) AssistantVoice.FEMALE else AssistantVoice.MALE; edited() },
                Modifier.padding(horizontal = 16.dp),
            )
        }
        item { Foot(stringResource(R.string.details_voice_foot)) }

        // What callers hear
        item { SectionHeader(stringResource(R.string.details_callers_hear)) }
        item {
            GroupedSection {
                MultiLineField(note, { note = it.take(AssistantProfile.MAX_NOTE); edited() }, stringResource(R.string.details_note_placeholder))
            }
        }
        item { Chips(noteChips) { note = it; edited() } }

        // Right now
        item { SectionHeader(stringResource(R.string.details_right_now)) }
        item {
            GroupedSection {
                Availability.entries.forEachIndexed { i, a ->
                    if (i > 0) RowSeparator(inset = 56.dp)
                    val (icon, tint) = availabilityStyle(a)
                    Row(
                        Modifier.fillMaxWidth().clickable { availability = a; edited() }.heightIn(min = 52.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsIcon(icon, tint)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(availabilityLabel(a)), style = DialerTheme.typography.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
                        if (availability == a) Icon(DialerIcons.Check, null, tint = colors.accent, modifier = Modifier.size(22.dp))
                    }
                }
                RowSeparator(inset = 16.dp)
                FormRow(stringResource(R.string.details_back_on), backOn, { backOn = it.take(AssistantProfile.MAX_BACK_ON); edited() },
                    stringResource(R.string.details_back_placeholder))
            }
        }
        item { Chips(backChips) { backOn = it; edited() } }
        item { CalendarToggle(vm) }

        // What it may share
        item { SectionHeader(stringResource(R.string.details_share)) }
        item {
            GroupedSection {
                MultiLineField(shareable, { shareable = it.take(AssistantProfile.MAX_SHAREABLE); edited() }, stringResource(R.string.details_share_placeholder))
            }
        }
        item { Foot(stringResource(R.string.assistant_shareable_hint)) }

        // 1.3 business mode: FAQ answers and call-and-book
        item { SectionHeader(stringResource(R.string.details_business_section)) }
        item {
            GroupedSection {
                com.gitdailer.core.designsystem.component.SettingsToggleRow(stringResource(R.string.details_business_mode), businessMode, { businessMode = it; edited() },
                    subtitle = stringResource(R.string.details_business_mode_sub))
                if (businessMode) {
                    RowSeparator(inset = 16.dp)
                    MultiLineField(faq, { faq = it.take(AssistantProfile.MAX_FAQ); edited() }, stringResource(R.string.details_faq_placeholder))
                    RowSeparator(inset = 16.dp)
                    com.gitdailer.core.designsystem.component.SettingsToggleRow(stringResource(R.string.details_booking), bookingOn, { bookingOn = it; edited() },
                        subtitle = stringResource(R.string.details_booking_sub))
                    if (bookingOn) {
                        RowSeparator(inset = 16.dp)
                        MultiLineField(bookingInfo, { bookingInfo = it.take(AssistantProfile.MAX_BOOKING); edited() }, stringResource(R.string.details_booking_placeholder))
                    }
                }
            }
        }

        // Save
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PillButton(stringResource(R.string.assistant_save), {
                    vm.saveProfile(AssistantProfile(name, business, note, voice, availability, backOn, shareable, myNumber, businessMode, faq, bookingOn, bookingInfo),
                        statusChosen = availability != saved.availability) { ok -> nameError = !ok; savedOk = ok }
                }, Modifier.fillMaxWidth(), icon = if (savedOk) DialerIcons.Check else null)
                AnimatedVisibility(savedOk) {
                    Text(stringResource(R.string.assistant_profile_saved, AssistantProfile.cleanName(name).orEmpty()),
                        style = DialerTheme.typography.footnote, color = colors.textSecondary, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

/** iOS-style form row: label on the left, the value typed in place on the right. */
@Composable
private fun FormRow(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    error: Boolean = false,
) {
    val colors = DialerTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = DialerTheme.typography.body, color = if (error) colors.danger else colors.textPrimary, modifier = Modifier.width(104.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, style = DialerTheme.typography.body, color = colors.textTertiary, maxLines = 1)
            BasicTextField(
                value, onChange, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = DialerTheme.typography.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(capitalization = capitalization, keyboardType = keyboardType),
            )
        }
    }
}

@Composable
private fun MultiLineField(value: String, onChange: (String) -> Unit, placeholder: String) {
    val colors = DialerTheme.colors
    Box(Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(16.dp)) {
        if (value.isEmpty()) Text(placeholder, style = DialerTheme.typography.body, color = colors.textTertiary)
        BasicTextField(
            value, onChange, Modifier.fillMaxWidth(),
            textStyle = DialerTheme.typography.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}

/** One-tap suggestions under a field, scrolling sideways so they never wrap or crowd. */
@Composable
private fun Chips(options: List<String>, onPick: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { t -> PillButton(t, { onPick(t) }, style = PillStyle.Soft, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) }
    }
}

@Composable
private fun Foot(text: String, error: Boolean = false) {
    Text(text, style = DialerTheme.typography.footnote, color = if (error) DialerTheme.colors.danger else DialerTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp))
}

/** A coloured icon square per status, like the rows in iOS Settings. */
internal fun availabilityStyle(a: Availability): Pair<ImageVector, Color> = when (a) {
    Availability.UNAVAILABLE -> DialerIcons.Close to Color(0xFF8E8E93)
    Availability.BUSY -> DialerIcons.Phone to Color(0xFFFF3B30)
    Availability.IN_MEETING -> DialerIcons.Group to Color(0xFF5856D6)
    Availability.DRIVING -> DialerIcons.Location to Color(0xFF007AFF)
    Availability.OUT_OF_OFFICE -> DialerIcons.Business to Color(0xFFFF9500)
    Availability.ON_HOLIDAY -> DialerIcons.Globe to Color(0xFF34C759)
    Availability.TRAVELLING -> DialerIcons.Roaming to Color(0xFF32ADE6)
    Availability.UNWELL -> DialerIcons.Warning to Color(0xFFFF2D55)
    Availability.SLEEPING -> DialerIcons.Bell to Color(0xFFAF52DE)
    Availability.AT_HOSPITAL -> DialerIcons.Add to Color(0xFFFF3B30)
    Availability.IN_PRAYER -> DialerIcons.Sparkle to Color(0xFFFFCC00)
    Availability.IN_CLASS -> DialerIcons.Note to Color(0xFF5AC8FA)
}

/** "Follow my calendar" switch; asks for calendar access the first time. */
@Composable
private fun CalendarToggle(vm: CallAssistantViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.setFollowCalendar(true)
    }
    Column(Modifier.padding(top = 8.dp)) {
        GroupedSection {
            com.gitdailer.core.designsystem.component.SettingsToggleRow(
                stringResource(R.string.details_calendar), settings.followCalendar,
                { on -> if (on && !vm.hasCalendarPermission()) launcher.launch(android.Manifest.permission.READ_CALENDAR) else vm.setFollowCalendar(on) },
                icon = DialerIcons.Calendar, iconTint = Color(0xFFFF3B30),
            )
        }
        Foot(stringResource(R.string.details_calendar_foot))
    }
}
