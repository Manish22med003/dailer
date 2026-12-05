package com.gitdailer.feature.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.CollapsingGlassBar
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.LargeTitle
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

@Composable
private fun Frame(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize().background(DialerTheme.colors.background)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(52.dp)) }
            item { LargeTitle(title) }
            content()
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) }
        }
        CollapsingGlassBar(title = title, listState = listState,
            navigation = { BareIconButton(DialerIcons.Back, stringResource(R.string.assistant_back), onBack) })
    }
}

private fun ForwardType.label(): Int = when (this) {
    ForwardType.NO_ANSWER -> R.string.assistant_no_answer
    ForwardType.BUSY -> R.string.assistant_busy
    ForwardType.UNREACHABLE -> R.string.assistant_unreachable
}

/** Settings → Call assistant. */
@Composable
fun CallAssistantScreen(onBack: () -> Unit, onOpenMessages: () -> Unit, onOpenPlans: () -> Unit = {}, vm: CallAssistantViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val config by vm.config.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var needBusy by remember { mutableStateOf(false) }
    val simList by vm.simList.collectAsStateWithLifecycle()
    var numberText by rememberSaveable(s.number) { mutableStateOf(s.number) }
    var numberError by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PendingChange?>(null) }
    var statusFor by remember { mutableStateOf<String?>(null) }
    var howItWorks by remember { mutableStateOf(false) }
    var needNumber by remember { mutableStateOf(false) }
    val oneTap by vm.oneTap.collectAsStateWithLifecycle()
    val colors = DialerTheme.colors
    val setupDone by vm.setupDone.collectAsStateWithLifecycle()

    // Premium onboarding: until the guided setup is finished, the page IS the setup.
    when (setupDone) {
        null -> return
        false -> { AssistantSetupWizard(vm, onClose = onBack); return }
        true -> Unit
    }

    var editOpen by rememberSaveable { mutableStateOf(false) }
    var moreOpen by rememberSaveable { mutableStateOf(false) }

    Frame(stringResource(R.string.assistant_title), onBack) {
        // 1. Hero: one glance tells you everything.
        item { AssistantHero(s, config, onToggle = { vm.setEnabled(it) }) }
        AssistantStatus.banner(config?.status)?.let { b -> item { StatusBannerCard(b, onBuy = onOpenPlans, onFixPayment = { openPlaySubscriptions(context) }) } }
        // 2. "Right now I'm…": one tap updates what callers hear.
        item { QuickStatus(s.profile) { a -> vm.saveProfile(s.profile.copy(availability = a)) {} } }
        // 3. Big tiles for the things people actually do.
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile(stringResource(R.string.assistant_messages), DialerIcons.Message, Modifier.weight(1f), onOpenMessages)
                    Tile(stringResource(R.string.dash_edit), DialerIcons.Note, Modifier.weight(1f)) { editOpen = !editOpen }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile(stringResource(R.string.setup_again), DialerIcons.Sparkle, Modifier.weight(1f)) { vm.runSetupAgain() }
                    if (AssistantStatus.plansVisible(config)) Tile(stringResource(R.string.assistant_plans), DialerIcons.Star, Modifier.weight(1f), onOpenPlans)
                    else Tile(stringResource(R.string.assistant_how), DialerIcons.Sparkle, Modifier.weight(1f)) { howItWorks = true }
                }
            }
        }
        if (editOpen) {
            item { SectionHeader(stringResource(R.string.assistant_you)) }
            item { ProfileCard(s.profile, vm) }
        }
        // 4. Everything else, tucked away.
        item {
            GroupedSection { SettingsNavRow(stringResource(if (moreOpen) R.string.dash_less else R.string.dash_more), { moreOpen = !moreOpen }) }
        }
        if (moreOpen) {
            item { SectionHeader(stringResource(R.string.assistant_number)) }
            item {
                val fromServer = config?.number
                Column(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedTextField(fromServer ?: numberText, { numberText = it; numberError = false }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("+91…") }, isError = numberError, readOnly = fromServer != null, enabled = fromServer == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                    if (numberError) Text(stringResource(R.string.assistant_number_invalid), color = colors.danger, style = DialerTheme.typography.footnote)
                    if (fromServer == null) {
                        Spacer(Modifier.height(8.dp))
                        PillButton(stringResource(R.string.assistant_save), { numberError = !vm.saveNumber(numberText) }, style = PillStyle.Soft)
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.assistant_send_to)) }
            item {
                val busy = s.busySims().isNotEmpty()
                fun route(r: AssistantRepository.Route, on: Boolean, needsBusy: Boolean = true) {
                    if (on && needsBusy && !busy) needBusy = true else vm.setRoute(r, on)
                }
                GroupedSection {
                    SettingsToggleRow(stringResource(R.string.assistant_put_through), s.transferUrgent, { vm.setTransfer(urgent = it) })
                    RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(R.string.assistant_put_through_vip), s.transferVip, { vm.setTransfer(vip = it) })
                    RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(R.string.assistant_route_waiting), s.routeWaiting, { route(AssistantRepository.Route.WAITING, it) })
                    RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(R.string.assistant_route_first_time), s.routeFirstTime, { route(AssistantRepository.Route.FIRST_TIME, it) })
                    RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(R.string.assistant_route_unknown), s.routeUnknown, { route(AssistantRepository.Route.UNKNOWN, it) })
                    RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(R.string.assistant_route_direct), s.routeAssistantNumber, { route(AssistantRepository.Route.ASSISTANT_NUMBER, it, needsBusy = false) })
                    RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(R.string.assistant_auto_save), s.autoSaveNotes, { vm.setAutoSave(it) })
                }
            }
            simList.ifEmpty { listOf(null) }.forEach { sim ->
                val key = sim?.key ?: ""
                item { SectionHeader(sim?.shortLabel() ?: stringResource(R.string.assistant_this_phone)) }
                item {
                    val allOn = ForwardType.entries.all { s.isOn(key, it) }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(stringResource(R.string.assistant_turn_on), { if (!vm.runOneTap(key, true)) needNumber = true },
                            style = if (allOn) PillStyle.Soft else PillStyle.Filled, icon = DialerIcons.Sparkle, enabled = oneTap == null)
                        PillButton(stringResource(R.string.assistant_turn_off), { vm.runOneTap(key, false) },
                            style = PillStyle.Plain, enabled = oneTap == null)
                    }
                }
                item {
                    GroupedSection {
                        ForwardType.entries.forEachIndexed { i, t ->
                            if (i > 0) RowSeparator(inset = 16.dp)
                            SettingsToggleRow(stringResource(t.label()), s.isOn(key, t), { on ->
                                val change = vm.requestChange(key, t, on)
                                if (change != null) pending = change else if (on) needNumber = true
                            })
                        }
                        RowSeparator(inset = 16.dp)
                        SettingsNavRow(stringResource(R.string.assistant_check_status), { statusFor = key })
                    }
                }
            }
        }
    }

    pending?.let { ch ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.assistant_confirm_title)) },
            text = { Text(stringResource(R.string.assistant_confirm_body)) },
            confirmButton = { TextButton(onClick = { vm.confirm(ch); pending = null }) { Text(stringResource(R.string.assistant_confirm_yes)) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.assistant_confirm_no)) } },
        )
    }
    statusFor?.let { key ->
        AlertDialog(
            onDismissRequest = { statusFor = null },
            title = { Text(stringResource(R.string.assistant_check_status)) },
            text = {
                Column {
                    ForwardType.entries.forEach { t ->
                        Text(stringResource(t.label()), color = colors.accent, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { vm.checkStatus(key, t); statusFor = null }.padding(vertical = 12.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { statusFor = null }) { Text(stringResource(R.string.assistant_close)) } },
        )
    }
    if (howItWorks) {
        AlertDialog(
            onDismissRequest = { howItWorks = false },
            title = { Text(stringResource(R.string.assistant_how)) },
            text = { Text(stringResource(R.string.assistant_explainer)) },
            confirmButton = { TextButton(onClick = { howItWorks = false }) { Text(stringResource(R.string.assistant_close)) } },
        )
    }
    if (needBusy) {
        AlertDialog(
            onDismissRequest = { needBusy = false },
            text = { Text(stringResource(R.string.assistant_needs_busy)) },
            confirmButton = { TextButton(onClick = { needBusy = false }) { Text(stringResource(R.string.assistant_close)) } },
        )
    }
    if (needNumber) {
        AlertDialog(
            onDismissRequest = { needNumber = false },
            text = { Text(stringResource(R.string.assistant_number_first)) },
            confirmButton = { TextButton(onClick = { needNumber = false }) { Text(stringResource(R.string.assistant_close)) } },
        )
    }
    oneTap?.let { run ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(if (run.on) R.string.assistant_turn_on else R.string.assistant_turn_off)) },
            text = {
                Text(when {
                    run.failed -> stringResource(R.string.assistant_one_tap_failed)
                    run.done -> stringResource(R.string.assistant_one_tap_done)
                    else -> stringResource(R.string.assistant_one_tap_progress, run.step, run.total)
                })
            },
            confirmButton = {
                if (run.done) TextButton(onClick = { vm.confirmOneTap(!run.failed) }) {
                    Text(stringResource(if (run.failed) R.string.assistant_close else R.string.assistant_confirm_yes))
                }
            },
            dismissButton = {
                if (run.done && !run.failed) TextButton(onClick = { vm.confirmOneTap(false) }) { Text(stringResource(R.string.assistant_confirm_no)) }
            },
        )
    }
}

/** Dashboard hero: on/off, the assistant number and plan state, readable at a glance. */
@Composable
private fun AssistantHero(s: AssistantSettings, config: AssistantConfig?, onToggle: (Boolean) -> Unit) {
    val colors = DialerTheme.colors
    val number = config?.number ?: s.number.takeIf { it.isNotBlank() }
    val fg = if (s.enabled) colors.onAccent else colors.textPrimary
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(24.dp))
        .background(if (s.enabled) colors.accent else colors.surface).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (s.enabled) R.string.dash_on else R.string.dash_off), style = DialerTheme.typography.title, color = fg)
                number?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(formatNumber(it), style = DialerTheme.typography.body, color = fg)
                }
            }
            androidx.compose.material3.Switch(checked = s.enabled, onCheckedChange = onToggle)
        }
        val left = config?.minutesLeft
        val sub = when {
            left != null && left >= 9999 -> config?.renewsAt?.let { stringResource(R.string.dash_free_until, it.take(10)) }
            left != null -> stringResource(R.string.assistant_minutes_left, left)
            else -> null
        }
        sub?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, style = DialerTheme.typography.footnote, color = fg)
        }
    }
}

/** "Right now I'm…": one tap changes what callers hear; saved at once. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun QuickStatus(profile: AssistantProfile, onPick: (Availability) -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(stringResource(R.string.assistant_right_now), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Availability.entries.forEach { a ->
                PillButton(stringResource(availabilityLabel(a)), { onPick(a) },
                    style = if (profile.availability == a) PillStyle.Filled else PillStyle.Soft,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}

/** A big, tappable square for the main actions. */
@Composable
private fun Tile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = DialerTheme.colors
    Column(modifier.height(96.dp).clip(RoundedCornerShape(20.dp)).background(colors.surface).clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        androidx.compose.material3.Icon(icon, null, Modifier.height(24.dp), tint = colors.accent)
        Text(label, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, maxLines = 2)
    }
}

/** "Your assistant": name, business, a note for callers and the voice (B6.3 short wizard, inline). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ProfileCard(saved: AssistantProfile, vm: CallAssistantViewModel) {
    val colors = DialerTheme.colors
    var name by rememberSaveable(saved.ownerName) { mutableStateOf(saved.ownerName) }
    var business by rememberSaveable(saved.businessName) { mutableStateOf(saved.businessName) }
    var note by rememberSaveable(saved.ownerNote) { mutableStateOf(saved.ownerNote) }
    var voice by rememberSaveable(saved.voice) { mutableStateOf(saved.voice) }
    var availability by rememberSaveable(saved.availability) { mutableStateOf(saved.availability) }
    var backOn by rememberSaveable(saved.backOn) { mutableStateOf(saved.backOn) }
    var shareable by rememberSaveable(saved.shareableInfo) { mutableStateOf(saved.shareableInfo) }
    var myNumber by rememberSaveable(saved.myNumber) { mutableStateOf(saved.myNumber) }
    var nameError by remember { mutableStateOf(false) }
    var savedOk by remember { mutableStateOf(false) }
    val notes = listOf(R.string.assistant_note_meeting, R.string.assistant_note_driving, R.string.assistant_note_busy)
    val noteTexts = notes.map { stringResource(it) }
    Column(Modifier.padding(horizontal = 16.dp)) {
        OutlinedTextField(name, { name = it.take(AssistantProfile.MAX_NAME); nameError = false; savedOk = false }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.assistant_your_name)) }, isError = nameError)
        if (nameError) Text(stringResource(R.string.assistant_name_needed), color = colors.danger, style = DialerTheme.typography.footnote)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(business, { business = it.take(AssistantProfile.MAX_BUSINESS); savedOk = false }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.assistant_business_name)) })
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(note, { note = it.take(AssistantProfile.MAX_NOTE); savedOk = false }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.assistant_caller_note)) })
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            noteTexts.forEach { t ->
                PillButton(t, { note = t; savedOk = false }, style = PillStyle.Plain, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp))
            }
        }
        Text(stringResource(R.string.assistant_voice), style = DialerTheme.typography.footnote, color = colors.textSecondary)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistantVoice.entries.forEach { v ->
                PillButton(stringResource(if (v == AssistantVoice.FEMALE) R.string.assistant_voice_female else R.string.assistant_voice_male),
                    { voice = v; savedOk = false }, style = if (voice == v) PillStyle.Filled else PillStyle.Soft)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.assistant_right_now), style = DialerTheme.typography.footnote, color = colors.textSecondary)
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Availability.entries.forEach { a ->
                PillButton(stringResource(availabilityLabel(a)), { availability = a; savedOk = false },
                    style = if (availability == a) PillStyle.Filled else PillStyle.Soft, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp))
            }
        }
        OutlinedTextField(backOn, { backOn = it.take(AssistantProfile.MAX_BACK_ON); savedOk = false }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.assistant_back_on)) })
        val backChips = listOf(R.string.assistant_back_today, R.string.assistant_back_tomorrow, R.string.assistant_back_monday).map { stringResource(it) }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            backChips.forEach { t -> PillButton(t, { backOn = t; savedOk = false }, style = PillStyle.Plain, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) }
        }
        OutlinedTextField(shareable, { shareable = it.take(AssistantProfile.MAX_SHAREABLE); savedOk = false }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.assistant_shareable)) }, minLines = 2)
        Text(stringResource(R.string.assistant_shareable_hint), style = DialerTheme.typography.footnote, color = colors.textTertiary)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(myNumber, { myNumber = it.take(16); savedOk = false }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.assistant_my_number)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        Spacer(Modifier.height(8.dp))
        PillButton(stringResource(R.string.assistant_save), {
            vm.saveProfile(AssistantProfile(name, business, note, voice, availability, backOn, shareable, myNumber)) { ok -> nameError = !ok; savedOk = ok }
        }, style = PillStyle.Soft)
        if (savedOk) Text(stringResource(R.string.assistant_profile_saved, AssistantProfile.cleanName(name).orEmpty()),
            style = DialerTheme.typography.footnote, color = colors.textSecondary)
    }
}

/** Messages the AI agent took. */
@Composable
fun AssistantMessagesScreen(onBack: () -> Unit, vm: AssistantMessagesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(NoteFilter.ALL) }
    val saved by vm.saved.collectAsStateWithLifecycle()
    Frame(stringResource(R.string.assistant_messages), onBack) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NoteFilter.entries.forEach { f ->
                    PillButton(stringResource(f.label), { filter = f }, style = if (f == filter) PillStyle.Filled else PillStyle.Soft,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp))
                }
            }
        }
        when (val s = state) {
            MessagesState.Loading -> item { Note(stringResource(R.string.assistant_loading)) }
            MessagesState.NotSetUp -> item { Note(stringResource(R.string.assistant_not_set_up)) }
            MessagesState.SignInNeeded -> item { Note(stringResource(R.string.assistant_sign_in)) }
            is MessagesState.Shown -> {
                if (s.messages.isEmpty()) item { Note(stringResource(R.string.assistant_empty)) }
                items(s.messages.filter(filter::matches), key = { it.id }) { m -> MessageCard(m, vm) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                PillButton(stringResource(R.string.assistant_refresh), { vm.refresh() }, style = PillStyle.Plain)
            }
        }
    }
    saved?.let { ok ->
        AlertDialog(
            onDismissRequest = vm::clearSaved,
            text = { Text(stringResource(if (ok) R.string.assistant_saved_to_contact else R.string.assistant_not_a_contact)) },
            confirmButton = { TextButton(onClick = vm::clearSaved) { Text(stringResource(R.string.assistant_close)) } },
        )
    }
}

enum class NoteFilter(val label: Int) {
    ALL(R.string.assistant_filter_all), INBOUND(R.string.assistant_filter_in), OUTBOUND(R.string.assistant_filter_out), URGENT(R.string.assistant_urgent);

    fun matches(m: AssistantMessage): Boolean = when (this) {
        ALL -> true
        INBOUND -> !m.outbound
        OUTBOUND -> m.outbound
        URGENT -> m.urgent
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = DialerTheme.typography.body, color = DialerTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
}

@Composable
private fun MessageCard(m: AssistantMessage, vm: AssistantMessagesViewModel) {
    val colors = DialerTheme.colors
    var open by remember(m.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(colors.surface)
        .clickable { open = !open }.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (m.outbound) R.string.assistant_filter_out else R.string.assistant_filter_in),
                    style = DialerTheme.typography.footnote, color = colors.textTertiary)
                Text(m.callerName ?: m.caller, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
                if (m.callerName != null) Text(m.caller, style = DialerTheme.typography.footnote, color = colors.textSecondary)
            }
            if (m.urgent) Text(stringResource(R.string.assistant_urgent), color = colors.danger, style = DialerTheme.typography.footnote,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(colors.warningSoft).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        (m.summary ?: m.reason)?.let { Spacer(Modifier.height(6.dp)); Text(it, style = DialerTheme.typography.body, color = colors.textPrimary) }
        m.reply?.let { Text(stringResource(R.string.assistant_reply, it), style = DialerTheme.typography.body, color = colors.textPrimary) }
        m.followUpAction?.let { Text(stringResource(R.string.assistant_next, it), style = DialerTheme.typography.footnote, color = colors.accent) }
        if (m.outbound && m.reached == false) Text(stringResource(R.string.assistant_not_reached), style = DialerTheme.typography.footnote, color = colors.danger)
        m.callbackNumber?.let { Text(stringResource(R.string.assistant_callback_number, it), style = DialerTheme.typography.footnote, color = colors.textSecondary) }
        m.callbackTime?.let { Text(stringResource(R.string.assistant_callback, it), style = DialerTheme.typography.footnote, color = colors.accent) }
        m.startedAt?.let { Text(it.replace('T', ' ').take(16), style = DialerTheme.typography.footnote, color = colors.textTertiary) }
        if (open && m.transcript.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            m.transcript.forEach { t ->
                Text((if (t.fromAgent) stringResource(R.string.assistant_agent) else stringResource(R.string.assistant_caller)) + ": " + t.text,
                    style = DialerTheme.typography.footnote, color = colors.textSecondary, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(stringResource(R.string.assistant_call_back), { vm.callBack(m) }, style = PillStyle.Soft, icon = DialerIcons.Call)
            PillButton(stringResource(R.string.assistant_message), { vm.message(m) }, style = PillStyle.Soft, icon = DialerIcons.Message)
            PillButton(stringResource(R.string.assistant_delete), { vm.delete(m) }, style = PillStyle.Plain)
        }
        PillButton(stringResource(R.string.assistant_save_contact), { vm.saveToContact(m) }, style = PillStyle.Plain, icon = DialerIcons.Note)
        if (!m.outbound) {
            val lists by vm.lists.collectAsStateWithLifecycle()
            val n = AssistantCodes.normalise(m.caller)
            val isVip = n != null && n in lists.vip
            val isSpam = n != null && n in lists.spam
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(stringResource(if (isVip) R.string.assistant_unvip else R.string.assistant_vip), { vm.vip(m, !isVip) }, style = PillStyle.Plain, icon = DialerIcons.Star)
                PillButton(stringResource(if (isSpam) R.string.assistant_real else R.string.assistant_spam),
                    { if (isSpam) vm.real(m) else vm.spam(m) }, style = PillStyle.Plain)
            }
        }
    }
}

@Composable
private fun StatusBannerCard(b: StatusBanner, onBuy: () -> Unit, onFixPayment: () -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(18.dp)).background(colors.warningSoft).padding(16.dp)) {
        Text(stringResource(when (b) {
            StatusBanner.PAYMENT_FAILED -> R.string.assistant_banner_unpaid
            StatusBanner.OUT_OF_MINUTES -> R.string.assistant_banner_minutes
            StatusBanner.RELEASED -> R.string.assistant_banner_released
        }), style = DialerTheme.typography.body, color = colors.textPrimary)
        Spacer(Modifier.height(8.dp))
        when (b) {
            StatusBanner.PAYMENT_FAILED -> PillButton(stringResource(R.string.assistant_fix_payment), onFixPayment, style = PillStyle.Soft)
            StatusBanner.OUT_OF_MINUTES -> PillButton(stringResource(R.string.assistant_buy_minutes), onBuy, style = PillStyle.Soft)
            StatusBanner.RELEASED -> PillButton(stringResource(R.string.assistant_subscribe), onBuy, style = PillStyle.Soft)
        }
    }
}

private fun openPlaySubscriptions(context: android.content.Context) {
    val uri = android.net.Uri.parse("https://play.google.com/store/account/subscriptions?sku=${AssistantProducts.SUBSCRIPTION}&package=${context.packageName}")
    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Settings → Call assistant → Plans. Shown only when the server opened sales. */
@Composable
fun AssistantPlansScreen(onBack: () -> Unit, vm: AssistantPlansViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val config by vm.config.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val activity = androidx.activity.compose.LocalActivity.current
    val colors = DialerTheme.colors
    Frame(stringResource(R.string.assistant_plans), onBack) {
        config?.let { c ->
            item {
                GroupedSection {
                    c.minutesLeft?.let { SettingsNavRow(stringResource(R.string.assistant_minutes_left, it), {}) }
                    c.renewsAt?.let { RowSeparator(inset = 16.dp); SettingsNavRow(stringResource(R.string.assistant_renews, it.take(10)), {}) }
                }
            }
        }
        if (items.isEmpty()) item { Note(stringResource(R.string.assistant_loading)) }
        items(items, key = { it.productId }) { p ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(colors.surface).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(planTitle(p.productId)), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
                    Text(p.price, style = DialerTheme.typography.footnote, color = colors.textSecondary)
                }
                PillButton(stringResource(if (AssistantProducts.isSubscription(p.productId)) R.string.assistant_subscribe else R.string.assistant_buy),
                    { activity?.let { vm.buy(it, p) } }, style = PillStyle.Soft)
            }
        }
    }
    message?.let { m ->
        AlertDialog(onDismissRequest = vm::clearMessage, text = { Text(stringResource(m)) },
            confirmButton = { TextButton(onClick = vm::clearMessage) { Text(stringResource(R.string.assistant_close)) } })
    }
}

private fun planTitle(id: String): Int = when (id) {
    AssistantProducts.SUBSCRIPTION -> R.string.assistant_plan_monthly
    "minutes_30" -> R.string.assistant_pack_30
    "minutes_60" -> R.string.assistant_pack_60
    else -> R.string.assistant_pack_120
}

/** "Ask my assistant to call" this one number. */
@Composable
fun AskAssistantCallScreen(onBack: () -> Unit, vm: AskAssistantCallViewModel = hiltViewModel()) {
    val colors = DialerTheme.colors
    val result by vm.result.collectAsStateWithLifecycle()
    var purpose by rememberSaveable { mutableStateOf(OutboundRequest.Purpose.DELIVER_MESSAGE) }
    var message by rememberSaveable { mutableStateOf("") }
    var reply by rememberSaveable { mutableStateOf(false) }
    var hindi by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val who = vm.name ?: vm.to
    Frame(stringResource(R.string.assistant_ask_call), onBack) {
        item { Note(who) }
        item { SectionHeader(stringResource(R.string.assistant_purpose)) }
        item {
            GroupedSection {
                OutboundRequest.Purpose.entries.forEachIndexed { i, p ->
                    if (i > 0) RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(purposeLabel(p)), purpose == p, { if (it) purpose = p })
                }
            }
        }
        item { SectionHeader(stringResource(R.string.assistant_what_to_say)) }
        item {
            OutlinedTextField(message, { message = it.take(500) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), minLines = 3)
        }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.assistant_need_reply), reply, { reply = it })
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.assistant_in_hindi), hindi, { hindi = it })
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                PillButton(stringResource(R.string.assistant_confirm), { confirm = true }, enabled = message.isNotBlank() && result != AskState.SENDING, icon = DialerIcons.Call)
            }
        }
        result?.let { r ->
            item {
                Text(when (r) {
                    AskState.SENDING -> stringResource(R.string.assistant_loading)
                    AskState.CALLING -> stringResource(R.string.assistant_calling, who)
                    AskState.NOT_SET_UP -> stringResource(R.string.assistant_call_not_set_up)
                    AskState.SIGN_IN -> stringResource(R.string.assistant_sign_in)
                }, style = DialerTheme.typography.body, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(R.string.assistant_confirm_call, who)) },
            confirmButton = { TextButton(onClick = { confirm = false; vm.send(purpose, message, reply, hindi) }) { Text(stringResource(R.string.assistant_confirm)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.assistant_confirm_no)) } },
        )
    }
}

private fun availabilityLabel(a: Availability): Int = when (a) {
    Availability.UNAVAILABLE -> R.string.assistant_av_unavailable
    Availability.BUSY -> R.string.assistant_av_busy
    Availability.IN_MEETING -> R.string.assistant_av_meeting
    Availability.DRIVING -> R.string.assistant_av_driving
    Availability.OUT_OF_OFFICE -> R.string.assistant_av_ooo
    Availability.ON_HOLIDAY -> R.string.assistant_av_holiday
    Availability.TRAVELLING -> R.string.assistant_av_travelling
    Availability.UNWELL -> R.string.assistant_av_unwell
    Availability.SLEEPING -> R.string.assistant_av_sleeping
}

private fun purposeLabel(p: OutboundRequest.Purpose): Int = when (p) {
    OutboundRequest.Purpose.DELIVER_MESSAGE -> R.string.assistant_p_deliver
    OutboundRequest.Purpose.ASK_QUESTION -> R.string.assistant_p_ask
    OutboundRequest.Purpose.CONFIRM_APPOINTMENT -> R.string.assistant_p_confirm
    OutboundRequest.Purpose.RESCHEDULE -> R.string.assistant_p_reschedule
    OutboundRequest.Purpose.RUNNING_LATE -> R.string.assistant_p_late
    OutboundRequest.Purpose.CUSTOM -> R.string.assistant_p_custom
}
