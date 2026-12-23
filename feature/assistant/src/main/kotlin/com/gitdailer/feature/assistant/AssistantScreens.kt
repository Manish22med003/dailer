package com.gitdailer.feature.assistant

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.core.animateFloat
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
internal fun Frame(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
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
fun CallAssistantScreen(onBack: () -> Unit, onOpenMessages: () -> Unit, onOpenPlans: () -> Unit = {}, onOpenScheduled: (() -> Unit)? = null,
                        onOpenWishes: (() -> Unit)? = null, vm: CallAssistantViewModel = hiltViewModel()) {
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
    val switching by vm.switching.collectAsStateWithLifecycle()
    val colors = DialerTheme.colors
    val setupDone by vm.setupDone.collectAsStateWithLifecycle()

    // Premium onboarding: until the guided setup is finished, the page IS the setup.
    when (setupDone) {
        null -> return
        false -> { AssistantSetupWizard(vm, onClose = onBack); return }
        true -> Unit
    }

    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    var moreOpen by rememberSaveable { mutableStateOf(false) }
    // "My details" is its own page (not a form under the dashboard); system back returns here.
    if (detailsOpen) {
        androidx.activity.compose.BackHandler { detailsOpen = false }
        AssistantDetailsPage(s.profile, vm, onBack = { detailsOpen = false })
        return
    }

    Frame(stringResource(R.string.assistant_title), onBack) {
        // 1. Hero: one glance tells you everything.
        item {
            AssistantHero(s, config, busy = switching, onToggle = { on ->
                vm.setEnabled(on)
                // Turning off cleared the forwards, so turning on sets them again (else it says "on" but no call arrives).
                if (on && s.confirmed.isEmpty()) {
                    if (simList.size <= 1) { if (!vm.runOneTap(simList.firstOrNull()?.key ?: "", true)) needNumber = true }
                    else moreOpen = true // two SIMs: the user picks which one with its own "Turn on"
                }
            })
        }
        MinutesView.of(config)?.let { mv -> item { MinutesCard(mv, onBuy = onOpenPlans) } }
        AssistantStatus.banner(config?.status)?.let { b -> item { StatusBannerCard(b, onBuy = onOpenPlans, onFixPayment = { openPlaySubscriptions(context) }) } }
        // 2. "Right now I'm…": one tap updates what callers hear.
        item { QuickStatus(s.profile) { a -> vm.saveProfile(s.profile.copy(availability = a), statusChosen = true) {} } }
        // 3. Big tiles for the things people actually do.
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile(stringResource(R.string.assistant_messages), DialerIcons.Message, Modifier.weight(1f), Color(0xFF34C759), stringResource(R.string.tile_messages_sub), onOpenMessages)
                    Tile(stringResource(R.string.dash_edit), DialerIcons.Person, Modifier.weight(1f), Color(0xFF007AFF), s.profile.ownerName.ifBlank { null }) { detailsOpen = true }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile(stringResource(R.string.setup_again), DialerIcons.Sparkle, Modifier.weight(1f), Color(0xFFAF52DE), stringResource(R.string.tile_setup_sub)) { vm.runSetupAgain() }
                    if (AssistantStatus.plansVisible(config)) Tile(stringResource(R.string.assistant_plans), DialerIcons.Star, Modifier.weight(1f), Color(0xFFFF9500), stringResource(R.string.tile_plans_sub), onOpenPlans)
                    else Tile(stringResource(R.string.assistant_how), DialerIcons.InfoOutline, Modifier.weight(1f), Color(0xFF8E8E93), stringResource(R.string.tile_how_sub)) { howItWorks = true }
                }
                // 1.4: calls the assistant makes later, and birthday / anniversary wishes.
                if (onOpenScheduled != null && onOpenWishes != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile(stringResource(R.string.sched_title), DialerIcons.Calendar, Modifier.weight(1f), Color(0xFFFF9500), stringResource(R.string.sched_tile_sub), onOpenScheduled)
                    Tile(stringResource(R.string.wish_tile), DialerIcons.Cake, Modifier.weight(1f), Color(0xFFFF2D55), stringResource(R.string.wish_tile_sub), onOpenWishes)
                }
            }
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

/** Dashboard hero: a gradient card with a live pulse when on, the number and minutes left. */
@Composable
private fun AssistantHero(s: AssistantSettings, config: AssistantConfig?, busy: Boolean = false, onToggle: (Boolean) -> Unit) {
    val colors = DialerTheme.colors
    val number = config?.number ?: s.number.takeIf { it.isNotBlank() }
    val on = s.enabled
    val fg = if (on) Color.White else colors.textPrimary
    val bg = if (on) androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF5E5CE6), Color(0xFF7D5BF0), Color(0xFFBF5AF2)))
    else androidx.compose.ui.graphics.SolidColor(colors.surface)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(28.dp)).background(bg).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LivePulse(on)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(if (busy && on) R.string.hero_turning_off else if (on) R.string.hero_live else R.string.hero_paused),
                style = DialerTheme.typography.footnote, color = fg.copy(alpha = 0.85f), modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(checked = on, onCheckedChange = onToggle, enabled = !busy,
                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White))
        }
        Spacer(Modifier.height(10.dp))
        Text(stringResource(if (on) R.string.dash_on else R.string.dash_off), style = DialerTheme.typography.display, color = fg)
        number?.let {
            Spacer(Modifier.height(2.dp))
            Text(formatNumber(it), style = DialerTheme.typography.callout, color = fg.copy(alpha = 0.9f))
        }
        // Minutes now have their own card under the hero; only the free period's end stays here.
        val left = config?.minutesLeft
        val sub = if (left != null && left >= 9999) config?.renewsAt?.let { stringResource(R.string.dash_free_until, it.take(10)) } else null
        sub?.let {
            Spacer(Modifier.height(14.dp))
            Text(it, style = DialerTheme.typography.footnote, color = fg,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(fg.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp))
        }
    }
}

/** "Minutes: 37 used of 130 · 93 left" with a bar; amber at 10 or fewer left, Buy minutes at 0. */
@Composable
private fun MinutesCard(v: MinutesView, onBuy: () -> Unit) {
    val colors = DialerTheme.colors
    val left = MinutesView.left(v)
    val amber = Color(0xFFFF9F0A)
    val low = left != null && left <= MinutesView.LOW
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(22.dp)).background(colors.surface).padding(18.dp)) {
        Text(when (v) {
            MinutesView.Unlimited -> stringResource(R.string.minutes_unlimited)
            is MinutesView.Detailed -> stringResource(R.string.minutes_used_of, v.used, v.total, v.left)
            is MinutesView.LeftOnly -> stringResource(R.string.assistant_minutes_left, v.left)
        }, style = DialerTheme.typography.bodyStrong, color = if (low) amber else colors.textPrimary)
        if (v is MinutesView.Detailed) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(colors.textSecondary.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(v.progress).height(8.dp).clip(RoundedCornerShape(4.dp)).background(if (low) amber else colors.accent))
            }
            if (v.included != null) {
                Spacer(Modifier.height(8.dp))
                Text(if ((v.bonus ?: 0) > 0) stringResource(R.string.minutes_split, v.included, v.bonus ?: 0)
                    else stringResource(R.string.minutes_this_month, v.included),
                    style = DialerTheme.typography.footnote, color = colors.textSecondary)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.minutes_how_counted), style = DialerTheme.typography.caption, color = colors.textSecondary)
        if (left == 0) {
            Spacer(Modifier.height(12.dp))
            PillButton(stringResource(R.string.assistant_buy_minutes), onBuy)
        }
    }
}

/** A green dot that breathes while the assistant is answering calls. */
@Composable
private fun LivePulse(on: Boolean) {
    val reduced = DialerTheme.motion.reduced
    val alpha = if (on && !reduced) androidx.compose.animation.core.rememberInfiniteTransition(label = "live").animateFloat(0.35f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1100), androidx.compose.animation.core.RepeatMode.Reverse), label = "a").value else 1f
    Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background((if (on) Color(0xFF34C759) else Color(0xFF8E8E93)).copy(alpha = alpha)))
}

/** "Right now I'm…": coloured status chips in a row; one tap changes what callers hear. */
@Composable
private fun QuickStatus(profile: AssistantProfile, onPick: (Availability) -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(stringResource(R.string.assistant_right_now), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Availability.entries.forEach { a ->
                val (icon, tint) = availabilityStyle(a)
                val sel = profile.availability == a
                Column(
                    Modifier.width(84.dp).clip(RoundedCornerShape(18.dp)).background(if (sel) tint.copy(alpha = 0.16f) else colors.surface)
                        .border(if (sel) 2.dp else 0.dp, if (sel) tint else Color.Transparent, RoundedCornerShape(18.dp))
                        .clickable { onPick(a) }.padding(vertical = 12.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tint), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(availabilityLabel(a)), style = DialerTheme.typography.caption, color = colors.textPrimary, maxLines = 2,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

/** A widget-style tile: a tinted icon square, a title and a short line under it. */
@Composable
private fun Tile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, tint: Color = Color(0xFF007AFF), sub: String? = null, onClick: () -> Unit) {
    val colors = DialerTheme.colors
    Column(modifier.height(112.dp).clip(RoundedCornerShape(22.dp)).background(colors.surface).clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(tint), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
        }
        Column {
            Text(label, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, maxLines = 1)
            sub?.let { Text(it, style = DialerTheme.typography.caption, color = colors.textSecondary, maxLines = 1) }
        }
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(22.dp)).background(colors.surface)
        .clickable { open = !open }.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.gitdailer.core.designsystem.component.ContactAvatar(m.callerName ?: m.caller, null, m.caller, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.callerName ?: m.caller, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, maxLines = 1)
                Text(
                    listOfNotNull(stringResource(if (m.outbound) R.string.assistant_filter_out else R.string.assistant_filter_in),
                        m.startedAt?.replace('T', ' ')?.take(16)).joinToString(" · "),
                    style = DialerTheme.typography.caption, color = colors.textSecondary,
                )
            }
            if (m.urgent) Text(stringResource(R.string.assistant_urgent), color = Color.White, style = DialerTheme.typography.caption,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFFFF3B30)).padding(horizontal = 8.dp, vertical = 3.dp))
        }
        // One line while collapsed (the summary, else the reason, else what the caller said first); all of it when open.
        (m.summary ?: m.reason ?: m.transcript.firstOrNull { !it.fromAgent }?.text)?.let { full ->
            Spacer(Modifier.height(10.dp))
            Text(if (open) full else oneLine(full), style = DialerTheme.typography.body, color = colors.textPrimary)
        }
        m.reply?.let { Text(stringResource(R.string.assistant_reply, it), style = DialerTheme.typography.body, color = colors.textPrimary, modifier = Modifier.padding(top = 4.dp)) }
        val chips = listOfNotNull(
            m.callbackTime?.let { stringResource(R.string.assistant_callback, it) to colors.accent },
            m.appointmentAt?.let { stringResource(R.string.assistant_appointment, it) to Color(0xFF34C759) },
            m.followUpAction?.let { stringResource(R.string.assistant_next, it) to Color(0xFFAF52DE) },
            m.callbackNumber?.let { stringResource(R.string.assistant_callback_number, it) to colors.textSecondary },
            if (m.outbound && m.reached == false) stringResource(R.string.assistant_not_reached) to colors.danger else null,
        )
        if (chips.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            chips.forEach { (t, c) ->
                Text(t, style = DialerTheme.typography.footnote, color = c,
                    modifier = Modifier.padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(c.copy(alpha = 0.1f)).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
        if (open && m.transcript.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            // The conversation as chat bubbles: the caller on the left, your assistant on the right.
            m.transcript.forEach { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = if (t.fromAgent) Arrangement.End else Arrangement.Start) {
                    Text(t.text, style = DialerTheme.typography.footnote, color = if (t.fromAgent) Color.White else colors.textPrimary,
                        modifier = Modifier.fillMaxWidth(0.8f).wrapContentWidth(if (t.fromAgent) Alignment.End else Alignment.Start)
                            .clip(RoundedCornerShape(16.dp)).background(if (t.fromAgent) Color(0xFF5E5CE6) else colors.background).padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val lists by vm.lists.collectAsStateWithLifecycle()
        val n = AssistantCodes.normalise(m.caller)
        val isVip = n != null && n in lists.vip
        val isSpam = n != null && n in lists.spam
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RoundAction(DialerIcons.Call, stringResource(R.string.assistant_call_back), Color(0xFF34C759)) { vm.callBack(m) }
            RoundAction(DialerIcons.Message, stringResource(R.string.assistant_message), Color(0xFF007AFF)) { vm.message(m) }
            RoundAction(DialerIcons.PersonAdd, stringResource(R.string.assistant_save_contact), Color(0xFFFF9500)) { vm.saveToContact(m) }
            if (!m.outbound) {
                RoundAction(if (isVip) DialerIcons.Star else DialerIcons.StarOutline, stringResource(if (isVip) R.string.assistant_unvip else R.string.assistant_vip), Color(0xFFFFCC00)) { vm.vip(m, !isVip) }
                RoundAction(DialerIcons.Shield, stringResource(if (isSpam) R.string.assistant_real else R.string.assistant_spam), if (isSpam) Color(0xFF8E8E93) else Color(0xFFFF3B30)) { if (isSpam) vm.real(m) else vm.spam(m) }
            }
            RoundAction(DialerIcons.Delete, stringResource(R.string.assistant_delete), Color(0xFF8E8E93)) { vm.delete(m) }
        }
    }
}

/** A round tinted icon with a tiny label under it, like the action row on an iOS contact card. */
@Composable
private fun RoundAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Column(Modifier.width(54.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Text(label, style = DialerTheme.typography.caption, color = DialerTheme.colors.textSecondary, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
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
    val state by vm.state.collectAsStateWithLifecycle()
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
        if (items.isEmpty()) item {
            if (state == PlansState.UNAVAILABLE) {
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.plans_unavailable), style = DialerTheme.typography.body, color = colors.danger,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                    PillButton(stringResource(R.string.setup_try_again), { vm.retry() }, style = PillStyle.Soft)
                }
            } else Note(stringResource(R.string.assistant_loading))
        }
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
fun AskAssistantCallScreen(onBack: () -> Unit, onSchedule: ((String, String?) -> Unit)? = null, vm: AskAssistantCallViewModel = hiltViewModel()) {
    val colors = DialerTheme.colors
    val result by vm.result.collectAsStateWithLifecycle()
    var purpose by rememberSaveable { mutableStateOf(OutboundRequest.Purpose.DELIVER_MESSAGE) }
    val values = androidx.compose.runtime.saveable.rememberSaveable(
        saver = androidx.compose.runtime.saveable.mapSaver(
            save = { m -> m.toMap() },
            restore = { r -> androidx.compose.runtime.mutableStateMapOf<String, String>().apply { r.forEach { (k, v) -> put(k, v as String) } } },
        ),
    ) { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    var reply by rememberSaveable { mutableStateOf(false) }
    var hindi by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    // 1.4: the name the assistant says for the person; starts as the saved contact name, the user can change it.
    var spoken by rememberSaveable { mutableStateOf(vm.name.orEmpty()) }
    val who = vm.name ?: vm.to
    val ready = PurposeForm.ready(purpose, values)
    // Re-checked every minute so Send greys out at 9 pm and comes back at 9 am while the page is open.
    val inHours by androidx.compose.runtime.produceState(CallHours.allowedNow()) {
        while (true) { value = CallHours.allowedNow(); kotlinx.coroutines.delay(60_000) }
    }
    Frame(stringResource(R.string.assistant_ask_call), onBack) {
        item { Note(who) }
        item {
            OutlinedTextField(spoken, { spoken = it.take(60) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                label = { Text(stringResource(R.string.name_to_use)) }, singleLine = true,
                supportingText = { Text(stringResource(R.string.name_to_use_hint)) })
        }
        item { SectionHeader(stringResource(R.string.assistant_purpose)) }
        item {
            GroupedSection {
                OutboundRequest.Purpose.entries.forEachIndexed { i, p ->
                    if (i > 0) RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(purposeLabel(p)), purpose == p, {
                        if (it && purpose != p) { purpose = p; reply = PurposeForm.replyByDefault(p) }
                    })
                }
            }
        }
        item { SectionHeader(stringResource(R.string.assistant_what_to_say)) }
        PurposeForm.fields(purpose).forEach { f ->
            item(key = "f_${purpose.name}_${f.key}") {
                OutlinedTextField(
                    values[f.key].orEmpty(), { v -> values[f.key] = if (f.numeric) v.filter(Char::isDigit).take(3) else v.take(500) },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    label = { Text(stringResource(fieldLabel(f)) + if (f.required) "" else stringResource(R.string.assistant_f_optional)) },
                    minLines = if (f == PurposeForm.Field.MESSAGE || f == PurposeForm.Field.INSTRUCTIONS || f == PurposeForm.Field.QUESTION) 3 else 1,
                    singleLine = f.numeric,
                    keyboardOptions = if (f.numeric) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                )
            }
        }
        if (ready) item {
            Text(stringResource(R.string.assistant_will_say, PurposeForm.message(purpose, values)),
                style = DialerTheme.typography.caption, color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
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
                PillButton(stringResource(R.string.assistant_confirm), { confirm = true }, enabled = ready && inHours && result != AskState.Sending, icon = DialerIcons.Call)
            }
        }
        if (onSchedule != null) item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.Center) {
                PillButton(stringResource(R.string.sched_later), { onSchedule(vm.to, spoken.trim().ifEmpty { null } ?: vm.name) }, style = PillStyle.Soft, icon = DialerIcons.Calendar)
            }
        }
        if (!inHours) item {
            Text(stringResource(R.string.ask_outside_hours), style = DialerTheme.typography.footnote, color = colors.textSecondary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        result?.let { r ->
            item {
                Text(when (r) {
                    AskState.Sending -> stringResource(R.string.assistant_loading)
                    is AskState.Done -> askResultText(r.result, who)
                }, style = DialerTheme.typography.body, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(R.string.assistant_confirm_call, who)) },
            confirmButton = { TextButton(onClick = { confirm = false; vm.send(purpose, values.toMap(), reply, hindi, spoken) }) { Text(stringResource(R.string.assistant_confirm)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.assistant_confirm_no)) } },
        )
    }
}

internal fun availabilityLabel(a: Availability): Int = when (a) {
    Availability.UNAVAILABLE -> R.string.assistant_av_unavailable
    Availability.BUSY -> R.string.assistant_av_busy
    Availability.IN_MEETING -> R.string.assistant_av_meeting
    Availability.DRIVING -> R.string.assistant_av_driving
    Availability.OUT_OF_OFFICE -> R.string.assistant_av_ooo
    Availability.ON_HOLIDAY -> R.string.assistant_av_holiday
    Availability.TRAVELLING -> R.string.assistant_av_travelling
    Availability.UNWELL -> R.string.assistant_av_unwell
    Availability.SLEEPING -> R.string.assistant_av_sleeping
    Availability.AT_HOSPITAL -> R.string.assistant_av_hospital
    Availability.IN_PRAYER -> R.string.assistant_av_prayer
    Availability.IN_CLASS -> R.string.assistant_av_class
}

internal fun purposeLabel(p: OutboundRequest.Purpose): Int = when (p) {
    OutboundRequest.Purpose.DELIVER_MESSAGE -> R.string.assistant_p_deliver
    OutboundRequest.Purpose.ASK_QUESTION -> R.string.assistant_p_ask
    OutboundRequest.Purpose.CONFIRM_APPOINTMENT -> R.string.assistant_p_confirm
    OutboundRequest.Purpose.RESCHEDULE -> R.string.assistant_p_reschedule
    OutboundRequest.Purpose.RUNNING_LATE -> R.string.assistant_p_late
    OutboundRequest.Purpose.CUSTOM -> R.string.assistant_p_custom
}

@Composable
private fun askResultText(r: CallResult, who: String): String = when (r) {
    CallResult.STARTED -> stringResource(R.string.assistant_calling, who)
    CallResult.NOT_SET_UP -> stringResource(R.string.assistant_call_not_set_up)
    CallResult.SIGN_IN_NEEDED -> stringResource(R.string.ask_sign_in)
    CallResult.OUTSIDE_HOURS -> stringResource(R.string.ask_outside_hours)
    CallResult.SPAM_NUMBER -> stringResource(R.string.ask_spam_number)
    CallResult.INVALID_NUMBER -> stringResource(R.string.ask_invalid_number)
    CallResult.NOT_ACTIVE -> stringResource(R.string.ask_not_active)
    CallResult.NO_MINUTES -> stringResource(R.string.ask_no_minutes)
    CallResult.TRY_AGAIN -> stringResource(R.string.ask_try_again)
    CallResult.NO_INTERNET -> stringResource(R.string.ask_no_internet)
    CallResult.NO_NUMBER -> stringResource(R.string.ask_no_number)
}

internal fun fieldLabel(f: PurposeForm.Field): Int = when (f) {
    PurposeForm.Field.MESSAGE -> R.string.assistant_f_message
    PurposeForm.Field.QUESTION -> R.string.assistant_f_question
    PurposeForm.Field.WHEN -> R.string.assistant_f_when
    PurposeForm.Field.PLACE -> R.string.assistant_f_place
    PurposeForm.Field.FROM -> R.string.assistant_f_from
    PurposeForm.Field.TO -> R.string.assistant_f_to
    PurposeForm.Field.MINUTES -> R.string.assistant_f_minutes
    PurposeForm.Field.NOTE -> R.string.assistant_f_note
    PurposeForm.Field.INSTRUCTIONS -> R.string.assistant_f_instructions
}

/** The first sentence, at most [max] characters, for the collapsed card. */
internal fun oneLine(text: String, max: Int = 90): String {
    val t = text.trim().replace(Regex("\\s+"), " ")
    val first = Regex("^(.+?[.!?])(\\s|$)").find(t)?.groupValues?.get(1) ?: t
    return if (first.length <= max) first else first.take(max - 1).trimEnd() + "…"
}
