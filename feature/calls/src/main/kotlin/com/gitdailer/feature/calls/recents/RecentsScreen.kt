package com.gitdailer.feature.calls.recents

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.CollapsingGlassBar
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.EmptyState
import com.gitdailer.core.designsystem.component.LargeTitle
import com.gitdailer.core.designsystem.component.PermissionPrompt
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SearchField
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SegmentedControl
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.CallType
import com.gitdailer.core.ui.ActionSheet
import com.gitdailer.core.ui.CallRequest
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import com.gitdailer.core.ui.Formatters
import com.gitdailer.core.ui.SheetAction
import com.gitdailer.core.ui.SimBadge
import com.gitdailer.core.ui.rememberCallLauncher
import com.gitdailer.core.ui.rememberPermissionAction
import com.gitdailer.feature.calls.R

@Composable
fun RecentsScreen(
    contentPadding: PaddingValues,
    onOpenDetails: (List<Long>) -> Unit,
    onOpenContact: (String) -> Unit,
    onAddContact: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStats: () -> Unit = {},
    onOpenInsights: () -> Unit = {},
    onOpenConversations: (() -> Unit)? = null,
    /** Unread call-assistant messages; a chip opens them. */
    assistantUnread: Int = 0,
    onOpenAssistantMessages: () -> Unit = {},
    vm: RecentsViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val res = androidx.compose.ui.platform.LocalResources.current
    val launcher = rememberCallLauncher()
    val listState = rememberLazyListState()
    var menuFor by remember { mutableStateOf<RecentRow?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val requestPermission = com.gitdailer.core.ui.rememberCallLogAction { vm.refreshPermission() }

    LifecycleResumeEffect(Unit) { vm.onVisible(); onPauseOrDispose { } }

    // Voice commands: "call Mom", "text Rahul", "who should I call today", or a search like "missed calls yesterday".
    val scope = rememberCoroutineScope()
    val noMatch = stringResource(R.string.voice_no_match)
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val spoken = res.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return@rememberLauncherForActivityResult
        when (val cmd = com.gitdailer.data.calllog.stats.VoiceCommand.parse(spoken)) {
            is com.gitdailer.data.calllog.stats.VoiceCommand.Call -> scope.launch {
                vm.findContact(cmd.who)?.let { (n, k) -> launcher.call(CallRequest(n, k)) }
                    ?: android.widget.Toast.makeText(context, String.format(noMatch, cmd.who), android.widget.Toast.LENGTH_SHORT).show()
            }
            is com.gitdailer.data.calllog.stats.VoiceCommand.Message -> scope.launch {
                vm.findContact(cmd.who)?.let { (n, _) ->
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + android.net.Uri.encode(n)))) }
                } ?: android.widget.Toast.makeText(context, String.format(noMatch, cmd.who), android.widget.Toast.LENGTH_SHORT).show()
            }
            com.gitdailer.data.calllog.stats.VoiceCommand.Insights -> onOpenInsights()
            is com.gitdailer.data.calllog.stats.VoiceCommand.Search -> vm.setQuery(cmd.text)
        }
    }
    val voiceHint = stringResource(R.string.voice_prompt)
    val startVoice: () -> Unit = {
        runCatching {
            voice.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, voiceHint))
        }.onFailure { android.widget.Toast.makeText(context, R.string.voice_unavailable, android.widget.Toast.LENGTH_SHORT).show() }
    }

    val birthdays by vm.birthdays.collectAsStateWithLifecycle()
    val occasion by vm.occasion.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadBirthdays() }
    fun call(r: RecentRow) {
        when {
            r.isOtherApp -> when (vm.callBackOtherApp(r)) {
                com.gitdailer.data.local.AppCallLinks.CallBack.CALLED -> Unit
                com.gitdailer.data.local.AppCallLinks.CallBack.OPENED ->
                    Toast.makeText(context, res.getString(R.string.app_call_open_to_call_back, r.appLabel.orEmpty()), Toast.LENGTH_LONG).show()
                com.gitdailer.data.local.AppCallLinks.CallBack.FAILED -> Toast.makeText(context, R.string.app_call_open_failed, Toast.LENGTH_SHORT).show()
            }
            !r.isPrivate -> launcher.call(CallRequest(r.number, r.contact?.lookupKey))
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp)) {
            item(key = "top") { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(44.dp)) }
            item(key = "title") {
                LargeTitle(stringResource(R.string.recents_title)) {
                    // Owner, 26 Dec 2026: Insights and Call statistics are one screen (two tabs) behind this one icon.
                    if (state.hasPermission) BareIconButton(DialerIcons.Sparkle, stringResource(R.string.insights_open), onOpenInsights)
                    Box {
                        var menu by remember { mutableStateOf(false) }
                        BareIconButton(DialerIcons.MoreVert, stringResource(R.string.more_options), { menu = true })
                        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
                            modifier = Modifier.background(DialerTheme.colors.surfaceElevated)) {
                            @Composable fun item(label: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) =
                                androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(label)) }, leadingIcon = { Icon(icon, null) },
                                    onClick = { menu = false; onClick() })
                            // A switch, so the menu stays open while it is flipped.
                            if (state.hasPermission) androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.recents_numbers_toggle)) }, leadingIcon = { Icon(DialerIcons.Keypad, null) },
                                trailingIcon = { androidx.compose.material3.Switch(state.showNumbers, { vm.setShowNumbers(it) }) },
                                onClick = { vm.setShowNumbers(!state.showNumbers) })
                            onOpenConversations?.let { item(R.string.conversations_open, DialerIcons.Mic, it) }
                            if (state.hasPermission && state.rows.isNotEmpty()) item(R.string.clear_history, DialerIcons.Delete) { confirmClear = true }
                            item(R.string.settings, DialerIcons.Settings, onOpenSettings)
                        }
                    }
                }
            }
            if (!state.hasPermission) {
                item(key = "perm") {
                    PermissionPrompt(DialerIcons.Recents, stringResource(R.string.call_log_permission_title), stringResource(R.string.call_log_permission_body), stringResource(R.string.allow), requestPermission)
                }
                return@LazyColumn
            }
            item(key = "search") {
                SearchField(vm.queryText.value, vm::setQuery, stringResource(R.string.search_recents), Modifier.padding(vertical = 6.dp),
                    trailing = { com.gitdailer.core.designsystem.component.BareIconButton(DialerIcons.Mic, stringResource(R.string.voice_command), onClick = startVoice) })
            }
            item(key = "filters") {
                val options = buildList {
                    add(stringResource(R.string.filter_all)); add(stringResource(R.string.filter_missed)); add(stringResource(R.string.filter_unknown))
                    state.sims.forEach { add(it.shortLabel()) }
                }
                val selected = when (val f = state.filter) {
                    is RecentFilter.All -> 0
                    is RecentFilter.Missed -> 1
                    is RecentFilter.Unknown -> 2
                    is RecentFilter.Sim -> 3 + state.sims.indexOfFirst { it.key == f.key }.coerceAtLeast(0)
                }
                SegmentedControl(options, selected, { i ->
                    vm.setFilter(when (i) { 0 -> RecentFilter.All; 1 -> RecentFilter.Missed; 2 -> RecentFilter.Unknown; else -> RecentFilter.Sim(state.sims[i - 3].key) })
                }, Modifier.padding(vertical = 6.dp))
            }
            if (assistantUnread > 0) {
                item(key = "assistant") {
                    com.gitdailer.core.designsystem.component.PillButton(stringResource(R.string.assistant_unread, assistantUnread), onOpenAssistantMessages,
                        Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = com.gitdailer.core.designsystem.component.PillStyle.Soft, icon = DialerIcons.Sparkle)
                }
            }
            if (birthdays.isNotEmpty() && state.filter == RecentFilter.All && state.query.isBlank()) {
                item(key = "birthdays") {
                    com.gitdailer.core.designsystem.component.GroupedSection(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        birthdays.forEachIndexed { i, b ->
                            if (i > 0) RowSeparator(inset = 52.dp)
                            Row(Modifier.fillMaxWidth().clickable { onOpenContact(b.lookupKey) }.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(DialerIcons.Cake, null, tint = DialerTheme.colors.accent)
                                Spacer(Modifier.width(12.dp))
                                Text(when (b.inDays) {
                                    0 -> stringResource(R.string.bday_today, b.name)
                                    1 -> stringResource(R.string.bday_tomorrow, b.name)
                                    else -> stringResource(R.string.bday_in_days, b.name, b.inDays)
                                }, style = DialerTheme.typography.bodyStrong, color = DialerTheme.colors.textPrimary, modifier = Modifier.weight(1f))
                                b.number?.let { n ->
                                    PillButton(stringResource(R.string.bday_send), {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", n, null))
                                            .putExtra("sms_body", com.gitdailer.data.calllog.stats.AiWriter.birthday(b.name))) }
                                    }, style = PillStyle.Soft, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp))
                                }
                            }
                        }
                    }
                }
            }
            // Daysie: a birthday or anniversary today / tomorrow of someone in the phone's contacts. Tap = call.
            occasion?.takeIf { state.filter == RecentFilter.All && state.query.isBlank() }?.let { o ->
                item(key = "occasion") {
                    val birthday = o.kind == com.gitdailer.data.local.DaysieContract.BIRTHDAY
                    val today = o.inDays == 0
                    val years = o.years
                    val text = when {
                        birthday && years != null -> stringResource(if (today) R.string.occasion_turns_today else R.string.occasion_turns_tomorrow, o.name, years)
                        birthday -> stringResource(if (today) R.string.bday_today else R.string.bday_tomorrow, o.name)
                        else -> stringResource(if (today) R.string.occasion_anniversary_today else R.string.occasion_anniversary_tomorrow, o.name)
                    }
                    val callThem = { launcher.call(CallRequest(o.number, o.lookupKey)) }
                    com.gitdailer.core.designsystem.component.GroupedSection(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Row(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.call), onClick = callThem).padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (birthday) DialerIcons.Cake else DialerIcons.Star, null, tint = DialerTheme.colors.accent)
                            Spacer(Modifier.width(12.dp))
                            Text(text, style = DialerTheme.typography.bodyStrong, color = DialerTheme.colors.textPrimary, modifier = Modifier.weight(1f))
                            PillButton(stringResource(R.string.call), callThem, style = PillStyle.Soft, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp))
                        }
                    }
                }
            }
            if (state.callBack.isNotEmpty() && state.filter == RecentFilter.All && state.query.isBlank()) {
                item(key = "callback") {
                    SectionHeader(stringResource(R.string.call_back_title))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.callBack, key = { "cb" + it.key }) { r -> CallBackChip(r) { call(r) } }
                    }
                }
            }
            if (state.rows.isEmpty() && !state.loading) {
                item(key = "empty") {
                    if (state.query.isNotBlank()) EmptyState(DialerIcons.Search, stringResource(R.string.no_results), "")
                    else if (state.filter == RecentFilter.Missed) EmptyState(DialerIcons.Missed, stringResource(R.string.missed_empty_title), stringResource(R.string.missed_empty_body))
                    else if (state.filter == RecentFilter.Unknown) EmptyState(DialerIcons.Contacts, stringResource(R.string.unknown_empty_title), stringResource(R.string.unknown_empty_body))
                    else EmptyState(DialerIcons.Recents, stringResource(R.string.recents_empty_title), stringResource(R.string.recents_empty_body))
                }
            }
            items(state.rows, key = { it.key }) { r ->
                // Gesture dialling: swipe right to call, left to message.
                com.gitdailer.core.designsystem.component.SwipeActions(
                    DialerIcons.Call, stringResource(R.string.call), if (r.isPrivate) null else ({ call(r) }),
                    DialerIcons.Message, stringResource(R.string.swipe_message),
                    if (r.isPrivate || r.isOtherApp) null else ({ runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.fromParts("smsto", r.number, null))) } }),
                ) {
                    RecentRowItem(r, onCall = { call(r) }, onInfo = { onOpenDetails(r.ids) }, onLongPress = { menuFor = r })
                }
                RowSeparator()
            }
            if (state.canShowMore) {
                item(key = "more") {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        PillButton(stringResource(R.string.show_older), vm::showMore, style = PillStyle.Soft)
                    }
                }
            }
        }
        CollapsingGlassBar(stringResource(R.string.recents_title), listState)
    }

    menuFor?.takeIf { it.isOtherApp }?.let { r ->
        ActionSheet(r.title, r.appLabel, listOf(
            SheetAction(stringResource(R.string.app_call_open_in, r.appLabel.orEmpty()), DialerIcons.Phone) {
                if (!vm.openOtherApp(r)) Toast.makeText(context, R.string.app_call_open_failed, Toast.LENGTH_SHORT).show()
            },
            SheetAction(stringResource(R.string.delete_from_history), DialerIcons.Delete, destructive = true) { vm.removeOtherApp(r) },
        )) { menuFor = null }
    }
    menuFor?.takeIf { !it.isOtherApp }?.let { r ->
        val blocked = vm.isBlocked(r.number, state)
        var appActions by remember(r) { mutableStateOf(emptyList<com.gitdailer.core.model.ThirdPartyAction>()) }
        LaunchedEffect(r) { r.contact?.let { appActions = vm.appActions(it.id) } }
        val whatsApp = remember(r) { com.gitdailer.core.ui.AppCalls.whatsAppInstalled(context) }
        val actions = buildList {
            if (!r.isPrivate) {
                add(SheetAction(stringResource(R.string.call), DialerIcons.Call) { call(r) })
                appActions.filter { it.kind != com.gitdailer.core.model.ThirdPartyAction.Kind.CHAT }.take(2).forEach { a ->
                    val app = com.gitdailer.core.ui.AppCalls.label(context, a.packageName) ?: ""
                    val label = if (a.kind == com.gitdailer.core.model.ThirdPartyAction.Kind.VIDEO) stringResource(R.string.app_video_call, app) else stringResource(R.string.app_voice_call, app)
                    add(SheetAction(label, if (a.kind == com.gitdailer.core.model.ThirdPartyAction.Kind.VIDEO) DialerIcons.Video else DialerIcons.Phone) { com.gitdailer.core.ui.AppCalls.launch(context, a) })
                }
                if (whatsApp != null) vm.e164(r.number)?.let { e ->
                    add(SheetAction(stringResource(R.string.whatsapp_message), DialerIcons.Message) { com.gitdailer.core.ui.AppCalls.openWhatsAppChat(context, e) })
                }
                add(SheetAction(stringResource(R.string.message), DialerIcons.Message) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", r.number, null))) }
                })
                add(SheetAction(stringResource(R.string.copy_number), DialerIcons.Copy) {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("number", r.number))
                    Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
                })
                if (r.contact == null) add(SheetAction(stringResource(R.string.add_to_contacts), DialerIcons.PersonAdd) { onAddContact(r.number) })
                else add(SheetAction(stringResource(R.string.open_contact), DialerIcons.Person) { onOpenContact(r.contact.lookupKey) })
                if (state.canBlock) {
                    if (blocked) add(SheetAction(stringResource(R.string.unblock_number), DialerIcons.Blocked) {
                        vm.unblock(r.number) { ok -> if (ok) Toast.makeText(context, R.string.unblocked_done, Toast.LENGTH_SHORT).show() }
                    }) else {
                        add(SheetAction(stringResource(R.string.block_number), DialerIcons.Blocked, destructive = true) {
                            vm.block(r.number, report = false) { ok -> Toast.makeText(context, if (ok) R.string.blocked_done else R.string.block_unavailable, Toast.LENGTH_SHORT).show() }
                        })
                        if (r.contact == null) add(SheetAction(stringResource(R.string.report_spam), DialerIcons.Shield, destructive = true) {
                            vm.block(r.number, report = true) { ok -> Toast.makeText(context, if (ok) R.string.blocked_done else R.string.block_unavailable, Toast.LENGTH_SHORT).show() }
                        })
                    }
                }
            }
            add(SheetAction(stringResource(R.string.details), DialerIcons.Info) { onOpenDetails(r.ids) })
            add(SheetAction(stringResource(R.string.delete_from_history), DialerIcons.Delete, destructive = true) { vm.delete(r.ids) })
        }
        ActionSheet(r.title, r.subtitle, actions) { menuFor = null }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            text = { Text(stringResource(R.string.clear_history_confirm)) },
            confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearAll() }) { Text(stringResource(R.string.delete), color = DialerTheme.colors.danger) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun RecentRowItem(r: RecentRow, onCall: () -> Unit, onInfo: () -> Unit, onLongPress: () -> Unit) {
    val colors = DialerTheme.colors
    val context = LocalContext.current
    val missed = r.type == CallType.MISSED
    DialerRow(
        title = if (r.count > 1) r.title + " " + stringResource(R.string.count_suffix, r.count) else r.title,
        titleColor = if (missed) colors.missed else colors.textPrimary,
        leading = {
            Box {
                ContactAvatar(r.contact?.displayName ?: r.title.takeIf { r.isOtherApp }, r.contact?.thumbnailUri, r.colorKey, DialerTheme.dimens.avatarRow)
                r.appPackage?.let { AppBadge(it, Modifier.align(Alignment.BottomEnd)) }
            }
        },
        subtitle = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Formatters.typeIcon(r.type), Formatters.typeLabel(context, r.type), tint = Formatters.typeTint(r.type), modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                r.sim?.let { SimBadge(it, 14); Spacer(Modifier.width(4.dp)) }
                r.appLabel?.let {
                    Text(it, style = DialerTheme.typography.caption, color = colors.accent, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(colors.accentSoft).padding(horizontal = 5.dp, vertical = 1.dp))
                    Spacer(Modifier.width(5.dp))
                }
                Text(r.subtitle, style = DialerTheme.typography.footnote, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        trailing = {
            Text(r.time, style = DialerTheme.typography.footnote, color = colors.textSecondary)
            if (!r.isOtherApp) BareIconButton(DialerIcons.InfoOutline, stringResource(R.string.details), onInfo, tint = colors.textTertiary)
        },
        onClick = if (r.isPrivate) onInfo else onCall,
        onLongClick = onLongPress,
        onClickLabel = when {
            r.isOtherApp -> stringResource(R.string.app_call_back_on, r.appLabel.orEmpty())
            r.isPrivate -> stringResource(R.string.details)
            else -> stringResource(R.string.call_number, r.title)
        },
    )
}

/** The other app's own icon, small, on the corner of the avatar. */
@Composable
private fun AppBadge(pkg: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val icon = remember(pkg) {
        runCatching {
            val d = runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
                ?: com.gitdailer.core.common.ProfileApps.icon(context, pkg)!! // 1.4: work-profile-only apps
            val b = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 64, 64); d.draw(android.graphics.Canvas(b))
            b.asImageBitmap()
        }.getOrNull()
    }
    if (icon != null) androidx.compose.foundation.Image(icon, null, modifier.size(18.dp).clip(androidx.compose.foundation.shape.CircleShape)
        .background(DialerTheme.colors.background).padding(1.dp))
}

@Composable
private fun CallBackChip(r: RecentRow, onClick: () -> Unit) {
    val colors = DialerTheme.colors
    Column(
        Modifier.width(84.dp).clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClickLabel = stringResource(R.string.call_number, r.title), onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            ContactAvatar(r.contact?.displayName, r.contact?.thumbnailUri, r.colorKey, 56.dp)
            Icon(DialerIcons.Missed, null, tint = colors.missed, modifier = Modifier.align(Alignment.BottomEnd).size(18.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(r.title, style = DialerTheme.typography.caption, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(r.time, style = DialerTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
    }
}
