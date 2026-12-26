package com.gitdailer.feature.contacts.detail

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.width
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.CapsuleAction
import com.gitdailer.core.designsystem.component.CollapsingGlassBar
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.EmptyState
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.ContactNote
import com.gitdailer.core.ui.ActionSheet
import com.gitdailer.core.ui.CallRequest
import com.gitdailer.core.ui.Formatters
import com.gitdailer.core.ui.SheetAction
import com.gitdailer.core.ui.rememberCallLauncher
import com.gitdailer.feature.contacts.R

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onCallingCard: (String) -> Unit = {},
    onConversations: ((lookupKey: String, name: String) -> Unit)? = null,
    /** Shown only when the call assistant is on. */
    onAskAssistant: ((number: String, name: String) -> Unit)? = null,
    vm: ContactDetailViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val launcher = rememberCallLauncher()
    val listState = rememberLazyListState()
    val colors = DialerTheme.colors
    var simSheet by remember { mutableStateOf(false) }
    var scheduleSheet by remember { mutableStateOf(false) }
    var toneSheet by remember { mutableStateOf(false) }
    var keepSheet by remember { mutableStateOf(false) }
    val expiresAt by vm.expiresAt.collectAsStateWithLifecycle()
    val aiBrief by vm.aiBrief.collectAsStateWithLifecycle()
    val followUps by vm.followUps.collectAsStateWithLifecycle()
    var mediaSheet by remember { mutableStateOf(false) }
    val callerMedia by vm.callerMedia.collectAsStateWithLifecycle()
    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.setCallerMedia(uri) { r ->
            val msg = when (r) {
                is com.gitdailer.data.local.CallerMediaResult.Saved -> R.string.caller_media_saved
                com.gitdailer.data.local.CallerMediaResult.TooLarge -> R.string.caller_media_too_large
                com.gitdailer.data.local.CallerMediaResult.Unsupported -> R.string.caller_media_unsupported
                com.gitdailer.data.local.CallerMediaResult.Failed -> R.string.caller_media_failed
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var pickDateTime by remember { mutableStateOf(false) }
    var drafting by remember { mutableStateOf(false) }
    var noteEditor by remember { mutableStateOf<ContactNote?>(null) }
    var newNote by rememberSaveable { mutableStateOf(false) }
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = r.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            vm.setRingtone(uri?.toString())
        }
    }
    fun open(intent: Intent) = try { context.startActivity(intent) } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_app, Toast.LENGTH_SHORT).show()
    }
    fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("contact", text))
        Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    val c = s.contact
    val wishTo = c?.let { it.phones.firstOrNull { p -> p.isPrimary } ?: it.phones.firstOrNull() }
    val autoWish by vm.autoWish.collectAsStateWithLifecycle()
    val assistantOn by vm.assistantOn.collectAsStateWithLifecycle()
    val hasBirthday = c?.events?.any { it.type == android.provider.ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY } == true
    val sendWishes: () -> Unit = {
        if (c != null && wishTo != null && !drafting) {
            drafting = true
            vm.aiText(com.gitdailer.data.calllog.stats.AiWriter.birthdayPrompt(c.displayName), com.gitdailer.data.calllog.stats.AiWriter.birthday(c.displayName)) { text, _ ->
                drafting = false
                open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", wishTo.number, null)).putExtra("sms_body", text))
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (c == null) {
            if (!s.loading) {
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(top = 60.dp)) {
                    EmptyState(DialerIcons.Person, stringResource(R.string.contact_not_found), "")
                }
            }
        } else LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(56.dp)) }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    com.gitdailer.core.designsystem.component.TiltGlass { ContactAvatar(c.displayName, c.photoUri ?: c.thumbnailUri, c.lookupKey, 120.dp) }
                    TiltHint(show = (c.photoUri ?: c.thumbnailUri) != null)
                    Spacer(Modifier.height(14.dp))
                    Text(c.displayName, style = DialerTheme.typography.display, color = colors.textPrimary, textAlign = TextAlign.Center)
                    val org = listOfNotNull(c.organization?.title, c.organization?.company).filter { it.isNotBlank() }.joinToString(" · ")
                    if (org.isNotEmpty()) Text(org, style = DialerTheme.typography.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
                    c.nickname?.takeIf { it.isNotBlank() }?.let { Text("“$it”", style = DialerTheme.typography.footnote, color = colors.textSecondary) }
                }
            }
            item {
                val primary = c.phones.firstOrNull()
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CapsuleAction(DialerIcons.Call, stringResource(R.string.call), { primary?.let { launcher.call(CallRequest(it.number, c.lookupKey)) } }, Modifier.weight(1f), enabled = primary != null, highlight = true)
                    CapsuleAction(DialerIcons.Message, stringResource(R.string.message), { primary?.let { open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", it.number, null))) } }, Modifier.weight(1f), enabled = primary != null)
                    // WhatsApp (or another app's) voice and video calls, straight from the contact.
                    val appCalls = remember(c.thirdPartyActions) { com.gitdailer.core.ui.AppCalls.sorted(c.thirdPartyActions) }
                    appCalls.firstOrNull { it.kind == com.gitdailer.core.model.ThirdPartyAction.Kind.VOICE }?.let { a ->
                        CapsuleAction(DialerIcons.Phone, com.gitdailer.core.ui.AppCalls.label(context, a.packageName) ?: stringResource(R.string.contact_app_call),
                            { com.gitdailer.core.ui.AppCalls.launch(context, a) }, Modifier.weight(1f))
                    }
                    appCalls.firstOrNull { it.kind == com.gitdailer.core.model.ThirdPartyAction.Kind.VIDEO }?.let { a ->
                        CapsuleAction(DialerIcons.Video, stringResource(R.string.video), { com.gitdailer.core.ui.AppCalls.launch(context, a) }, Modifier.weight(1f))
                    }
                    // Mail only when there is an address (a faded, disabled button was hard to read). Favourite is the
                    // star in the top bar, so the row keeps at most five buttons and the labels fit.
                    c.emails.firstOrNull()?.let { email ->
                        CapsuleAction(DialerIcons.Mail, stringResource(R.string.mail), { open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", email.value, null))) }, Modifier.weight(1f))
                    }
                }
            }
            if (c.isReadOnly) item { Text(stringResource(R.string.read_only_contact), style = DialerTheme.typography.footnote, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 24.dp)) }
            if (c.phones.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.phone_numbers)) }
                item {
                    GroupedSection {
                        c.phones.forEachIndexed { i, p ->
                            val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(resources, p.type, p.label).toString()
                            InfoRow(
                                label = if (p.isPrimary && c.phones.size > 1) "$label · ${stringResource(R.string.primary)}" else label,
                                value = vm.format(p.number),
                                icon = DialerIcons.Call,
                                onClick = { launcher.call(CallRequest(p.number, c.lookupKey)) },
                                onLongClick = { copy(p.number) },
                                trailingIcon = DialerIcons.Message,
                                trailingLabel = stringResource(R.string.message),
                                onTrailing = { open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", p.number, null))) },
                            )
                            if (i < c.phones.lastIndex) RowSeparator(inset = 20.dp)
                        }
                    }
                }
            }
            if (c.emails.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.emails)) }
                item {
                    GroupedSection {
                        c.emails.forEachIndexed { i, e ->
                            InfoRow(ContactsContract.CommonDataKinds.Email.getTypeLabel(resources, e.type, e.label).toString(), e.value, DialerIcons.Mail,
                                { open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", e.value, null))) }, { copy(e.value) })
                            if (i < c.emails.lastIndex) RowSeparator(inset = 20.dp)
                        }
                    }
                }
            }
            if (c.addresses.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.addresses)) }
                item {
                    GroupedSection {
                        c.addresses.forEachIndexed { i, a ->
                            InfoRow(ContactsContract.CommonDataKinds.StructuredPostal.getTypeLabel(resources, a.type, a.label).toString(), a.value, DialerIcons.Location,
                                { open(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a.value)))) }, { copy(a.value) })
                            if (i < c.addresses.lastIndex) RowSeparator(inset = 20.dp)
                        }
                    }
                }
            }
            if (c.websites.isNotEmpty() || c.events.isNotEmpty() || c.relations.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.more_info)) }
                item {
                    GroupedSection {
                        c.websites.forEach { w ->
                            InfoRow(stringResource(R.string.websites), w, DialerIcons.Web, {
                                val url = if (w.startsWith("http", true)) w else "https://$w"
                                open(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }, { copy(w) })
                        }
                        c.events.forEach { e ->
                            val label = ContactsContract.CommonDataKinds.Event.getTypeLabel(resources, e.type, e.label).toString()
                            InfoRow(label, EventDates.display(e.startDate), if (e.type == ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY) DialerIcons.Cake else DialerIcons.Event, { copy(e.startDate) }, null)
                        }
                        c.relations.forEach { r ->
                            InfoRow(ContactsContract.CommonDataKinds.Relation.getTypeLabel(resources, r.type, r.label).toString(), r.value, DialerIcons.Person, { copy(r.value) }, null)
                        }
                    }
                }
            }
            if (!c.note.isNullOrBlank()) {
                item { SectionHeader(stringResource(R.string.notes)) }
                item { GroupedSection { Text(c.note.orEmpty(), style = DialerTheme.typography.body, color = colors.textPrimary, modifier = Modifier.padding(16.dp)) } }
            }
            if (followUps.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.followups)) }
                item {
                    GroupedSection {
                        followUps.forEachIndexed { i, r ->
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(DialerIcons.Bell, null, tint = colors.accent)
                                Spacer(Modifier.padding(start = 12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(r.note ?: stringResource(R.string.followup_call_back), style = DialerTheme.typography.body, color = colors.textPrimary)
                                    Text(
                                        android.text.format.DateUtils.formatDateTime(context, r.dueAt, android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY or android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME or android.text.format.DateUtils.FORMAT_ABBREV_ALL),
                                        style = DialerTheme.typography.caption, color = colors.textSecondary,
                                    )
                                }
                                BareIconButton(DialerIcons.Close, stringResource(R.string.followup_remove), { vm.removeFollowUp(r.id) })
                            }
                            if (i < followUps.lastIndex) RowSeparator(inset = 52.dp)
                        }
                    }
                }
            }
            // Birthday within 7 days (or today): a card with a drafted wish, sent from the user's own messaging app.
            val daysToBirthday = Birthdays.daysUntil(c.events.filter { it.type == android.provider.ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY }.map { it.startDate })
            if (daysToBirthday != null && daysToBirthday <= 7 && wishTo != null) item(key = "birthday") {
                com.gitdailer.core.designsystem.component.GroupedSection(Modifier.padding(vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(DialerIcons.Cake, null, tint = colors.accent)
                        Spacer(Modifier.width(12.dp))
                        Text(when (daysToBirthday) {
                            0 -> stringResource(R.string.birthday_today, c.displayName)
                            1 -> stringResource(R.string.birthday_tomorrow, c.displayName)
                            else -> stringResource(R.string.birthday_in_days, c.displayName, daysToBirthday)
                        }, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, modifier = Modifier.weight(1f))
                        com.gitdailer.core.designsystem.component.PillButton(stringResource(R.string.birthday_send), sendWishes,
                            enabled = !drafting, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
            }
            // 1.4: mark the contact so the call assistant wishes them automatically every year (only while the assistant is on).
            val hasBirthday = c.events.any { it.type == android.provider.ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY }
            val hasAnniversary = c.events.any { it.type == android.provider.ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY }
            if (assistantOn && wishTo != null && (hasBirthday || hasAnniversary)) item(key = "autoWish") {
                val w = autoWish ?: com.gitdailer.core.common.AutoWish(false, false)
                com.gitdailer.core.designsystem.component.GroupedSection(Modifier.padding(vertical = 8.dp)) {
                    if (hasBirthday) com.gitdailer.core.designsystem.component.SettingsToggleRow(stringResource(R.string.auto_wish_birthday), w.birthday,
                        { vm.setAutoWish(c.displayName, wishTo.number, w.copy(birthday = it)) }, icon = DialerIcons.Cake,
                        info = stringResource(R.string.auto_wish_sub))
                    if (hasBirthday && hasAnniversary) com.gitdailer.core.designsystem.component.RowSeparator(inset = 60.dp)
                    if (hasAnniversary) com.gitdailer.core.designsystem.component.SettingsToggleRow(stringResource(R.string.auto_wish_anniversary), w.anniversary,
                        { vm.setAutoWish(c.displayName, wishTo.number, w.copy(anniversary = it)) }, icon = DialerIcons.Event,
                        info = stringResource(R.string.auto_wish_sub))
                }
            }
            // Owner, 26 Dec 2026: the best time to call sits on top, by the summary, with something to do about it.
            s.bestTime?.let { b ->
                item(key = "best_time") {
                    val fmt = java.time.format.DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h a")
                    val from = fmt.format(java.time.LocalTime.of(b.startHour, 0)).replace('\u202F', ' ')
                    val to = fmt.format(java.time.LocalTime.of(b.endHour % 24, 0)).replace('\u202F', ' ')
                    val hourNow = java.time.LocalTime.now().hour
                    val now = if (b.startHour <= b.endHour) hourNow in b.startHour until b.endHour else hourNow >= b.startHour || hourNow < b.endHour
                    val green = androidx.compose.ui.graphics.Color(0xFF34C759)
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(0xFF0A84FF), androidx.compose.ui.graphics.Color(0xFF5E5CE6))))
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(DialerIcons.Recents, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.padding(start = 12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.best_time_title), style = DialerTheme.typography.footnote, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
                            Text("$from – $to", style = DialerTheme.typography.title, color = androidx.compose.ui.graphics.Color.White)
                            if (now) Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(green))
                                Text(stringResource(R.string.best_time_now), style = DialerTheme.typography.caption, color = androidx.compose.ui.graphics.Color.White, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                        // In the window: call now. Outside it: a reminder for when the window next opens.
                        val number = c.phones.firstOrNull()?.number
                        if (number != null) com.gitdailer.core.designsystem.component.PillButton(
                            stringResource(if (now) R.string.call else R.string.best_time_remind),
                            {
                                if (now) launcher.call(CallRequest(number, c.lookupKey)) else {
                                    val z = java.time.ZonedDateTime.now()
                                    val next = z.withHour(b.startHour).withMinute(0).withSecond(0).let { if (it.isAfter(z)) it else it.plusDays(1) }
                                    vm.scheduleCall(next.toInstant().toEpochMilli()) { android.widget.Toast.makeText(context, R.string.schedule_done, android.widget.Toast.LENGTH_SHORT).show() }
                                }
                            },
                            style = com.gitdailer.core.designsystem.component.PillStyle.Glass,
                            icon = if (now) DialerIcons.Call else DialerIcons.Bell,
                        )
                    }
                }
            }
            if (aiBrief != com.gitdailer.core.ui.AiBrief.Unavailable && (s.notes.isNotEmpty() || s.allCalls.isNotEmpty())) {
                item(key = "ai_brief") { com.gitdailer.core.ui.AiBriefCard(aiBrief, vm::summarise) }
                item(key = "ask") { AskCard(s.contact?.displayName.orEmpty(), vm::ask) }
            }
            val timeline = timelineOf(s.allCalls, s.notes, followUps)
            if (timeline.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.timeline)) }
                item(key = "timeline") { Timeline(timeline) }
            }
            item { SectionHeader(stringResource(R.string.private_notes)) { BareIconButton(DialerIcons.Add, stringResource(R.string.add_private_note), { newNote = true }) } }
            item {
                GroupedSection {
                    if (s.notes.isEmpty()) {
                        Text(stringResource(R.string.private_notes_hint), style = DialerTheme.typography.footnote, color = colors.textSecondary, modifier = Modifier.padding(16.dp))
                    }
                    s.notes.forEachIndexed { i, n ->
                        Column(Modifier.fillMaxWidth().combinedClickable(onClick = { noteEditor = n }).padding(16.dp)) {
                            Text(n.text, style = DialerTheme.typography.body, color = colors.textPrimary)
                            Text(Formatters.relativeDay(context, n.updatedAt), style = DialerTheme.typography.caption, color = colors.textSecondary)
                        }
                        if (i < s.notes.lastIndex) RowSeparator(inset = 16.dp)
                    }
                }
            }
            if (c.thirdPartyActions.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.connected_apps)) }
                item {
                    GroupedSection {
                        c.thirdPartyActions.forEach { a ->
                            InfoRow(a.detail ?: a.packageName.orEmpty(), a.summary, DialerIcons.Chevron, {
                                val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, a.dataId)
                                open(Intent(Intent.ACTION_VIEW).setDataAndType(uri, a.mimeType))
                            }, null)
                        }
                    }
                }
            }
            if (s.recentCalls.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.recent_calls)) }
                item {
                    GroupedSection {
                        s.recentCalls.forEach { e ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Formatters.typeIcon(e.type), null, tint = Formatters.typeTint(e.type))
                                Spacer(Modifier.padding(start = 12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(Formatters.typeLabel(context, e.type), style = DialerTheme.typography.callout, color = colors.textPrimary)
                                    Text(vm.format(e.number), style = DialerTheme.typography.caption, color = colors.textSecondary)
                                }
                                Text(Formatters.relativeDay(context, e.date), style = DialerTheme.typography.footnote, color = colors.textSecondary)
                            }
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.call_settings)) }
            item {
                GroupedSection {
                    if (onConversations != null) {
                        SettingsNavRow(stringResource(R.string.contact_conversations), { onConversations(vm.lookupKey, c.displayName) }, icon = DialerIcons.Mic)
                        RowSeparator(inset = 64.dp)
                    }
                    if (onAskAssistant != null && c.phones.isNotEmpty()) {
                        SettingsNavRow(stringResource(R.string.contact_ask_assistant), { onAskAssistant(c.phones.first().number, c.displayName) }, icon = DialerIcons.Sparkle)
                        RowSeparator(inset = 64.dp)
                    }
                    if (c.phones.isNotEmpty()) {
                        SettingsNavRow(stringResource(R.string.schedule_call), { scheduleSheet = true }, icon = DialerIcons.Bell)
                        RowSeparator(inset = 64.dp)
                    }
                    SettingsNavRow(stringResource(R.string.keep_contact), { keepSheet = true }, icon = DialerIcons.Calendar,
                        value = expiresAt?.let { stringResource(R.string.keep_until, android.text.format.DateUtils.formatDateTime(context, it, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_MONTH)) }
                            ?: stringResource(R.string.keep_always))
                    RowSeparator(inset = 64.dp)
                    if (s.sims.isNotEmpty()) {
                        SettingsNavRow(stringResource(R.string.sim_for_contact), { simSheet = true }, icon = DialerIcons.Sim,
                            value = s.sims.firstOrNull { it.key == s.simPreference }?.label ?: stringResource(R.string.contact_sim_auto))
                        RowSeparator(inset = 64.dp)
                    }
                    SettingsNavRow(
                        stringResource(R.string.caller_media), { onCallingCard(vm.lookupKey) }, icon = DialerIcons.Video,
                        value = stringResource(when (callerMedia?.kind) {
                            com.gitdailer.data.local.CallerMediaKind.VIDEO -> R.string.caller_media_video
                            com.gitdailer.data.local.CallerMediaKind.ANIMATED -> R.string.caller_media_gif
                            com.gitdailer.data.local.CallerMediaKind.IMAGE -> R.string.caller_media_photo
                            // No own video or picture: the card still shows the contact's photo, so it is not "Off".
                            null -> if (c.photoUri != null || c.thumbnailUri != null) R.string.card_contact_photo else R.string.caller_media_off
                        }),
                    )
                    RowSeparator(inset = 64.dp)
                    if (!c.isReadOnly) {
                        SettingsNavRow(stringResource(R.string.ringtone), { toneSheet = true}, icon = DialerIcons.Bell, value = if (c.customRingtone == null) stringResource(R.string.ringtone_default) else com.gitdailer.core.ui.AppTones.forUri(context, c.customRingtone)?.let { stringResource(it.name) })
                        RowSeparator(inset = 64.dp)
                        SettingsToggleRow(stringResource(R.string.send_to_voicemail), c.sendToVoicemail, { vm.setSendToVoicemail(it) }, icon = DialerIcons.Voicemail)
                        RowSeparator(inset = 64.dp)
                    }
                    SettingsNavRow(stringResource(R.string.share_contact), {
                        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, c.lookupKey)
                        open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(ContactsContract.Contacts.CONTENT_VCARD_TYPE)
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
                    }, icon = DialerIcons.Share)
                    if (s.canBlock && c.phones.isNotEmpty()) {
                        RowSeparator(inset = 64.dp)
                        val allBlocked = s.blockedCount == c.phones.size
                        SettingsNavRow(stringResource(if (allBlocked) R.string.unblock_contact else R.string.block_contact), {
                            vm.setBlocked(!allBlocked) { ok -> if (ok) Toast.makeText(context, if (allBlocked) R.string.contact_unblocked_done else R.string.contact_blocked_done, Toast.LENGTH_SHORT).show() }
                        }, icon = DialerIcons.Blocked, destructive = !allBlocked)
                    }
                    if (!c.isReadOnly) {
                        RowSeparator(inset = 64.dp)
                        SettingsNavRow(stringResource(R.string.delete_contact), { confirmDelete = true }, icon = DialerIcons.Delete, destructive = true)
                    }
                }
            }
            item {
                val deviceAccount = stringResource(R.string.device_account)
                val names = c.accounts.map { it.name ?: deviceAccount }.distinct().joinToString(", ")
                if (names.isNotEmpty()) Text(stringResource(R.string.accounts_label, names), style = DialerTheme.typography.caption, color = colors.textTertiary,
                    modifier = Modifier.fillMaxWidth().padding(20.dp), textAlign = TextAlign.Center)
            }
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) }
        }
        CollapsingGlassBar(
            title = c?.displayName.orEmpty(), listState = listState,
            navigation = { BareIconButton(DialerIcons.Back, stringResource(R.string.back), onBack) },
            actions = {
                if (c != null) BareIconButton(if (c.starred) DialerIcons.Star else DialerIcons.StarOutline,
                    stringResource(if (c.starred) R.string.favourite_remove else R.string.favourite_add), { vm.toggleStar() })
                if (c != null && !c.isReadOnly) BareIconButton(DialerIcons.Edit, stringResource(R.string.edit), { onEdit(c.lookupKey) })
                if (hasBirthday && wishTo != null) Box {
                    var menu by remember { mutableStateOf(false) }
                    BareIconButton(DialerIcons.MoreVert, stringResource(R.string.more_info), { menu = true })
                    androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
                        modifier = Modifier.background(colors.surfaceElevated)) {
                        androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.birthday_wishes)) },
                            leadingIcon = { Icon(DialerIcons.Cake, null) }, onClick = { menu = false; sendWishes() })
                    }
                }
            },
        )
    }

    if (mediaSheet) {
        ActionSheet(stringResource(R.string.caller_media), stringResource(R.string.caller_media_sub), buildList {
            add(SheetAction(stringResource(R.string.caller_media_choose), DialerIcons.Video) {
                mediaPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            })
            if (callerMedia != null) add(SheetAction(stringResource(R.string.caller_media_remove), DialerIcons.Delete, destructive = true) { vm.removeCallerMedia() })
        }) { mediaSheet = false }
    }
    if (toneSheet) {
        // The app's own ringtones first; the phone's list is one tap further.
        com.gitdailer.core.ui.RingtoneSheet(
            current = s.contact?.customRingtone, onPick = { vm.setRingtone(it) },
            onMore = {
                ringtonePicker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, s.contact?.customRingtone?.let(Uri::parse)))
            },
            onDismiss = { toneSheet = false },
        )
    }
    if (scheduleSheet) {
        val now = java.time.ZonedDateTime.now()
        fun at(t: java.time.ZonedDateTime) = t.toInstant().toEpochMilli()
        val tonight = now.withHour(20).withMinute(0).let { if (it.isAfter(now.plusMinutes(10))) it else null }
        val tomorrow = now.plusDays(1).withHour(10).withMinute(0)
        val done = { android.widget.Toast.makeText(context, R.string.schedule_done, android.widget.Toast.LENGTH_SHORT).show() }
        ActionSheet(stringResource(R.string.schedule_call), null, buildList {
            add(SheetAction(stringResource(R.string.schedule_1h), DialerIcons.Bell) { vm.scheduleCall(at(now.plusHours(1)), done) })
            tonight?.let { t -> add(SheetAction(stringResource(R.string.schedule_tonight), DialerIcons.Bell) { vm.scheduleCall(at(t), done) }) }
            add(SheetAction(stringResource(R.string.schedule_tomorrow), DialerIcons.Bell) { vm.scheduleCall(at(tomorrow), done) })
            add(SheetAction(stringResource(R.string.schedule_pick), DialerIcons.Calendar) { pickDateTime = true })
        }) { scheduleSheet = false }
    }
    if (pickDateTime) {
        val done = { android.widget.Toast.makeText(context, R.string.schedule_done, android.widget.Toast.LENGTH_SHORT).show() }
        FutureDateTimeDialog(onDismiss = { pickDateTime = false }) { t ->
            pickDateTime = false
            if (t.isAfter(java.time.ZonedDateTime.now())) vm.scheduleCall(t.toInstant().toEpochMilli(), done)
        }
    }
    if (keepSheet) {
        ActionSheet(stringResource(R.string.keep_contact), stringResource(R.string.keep_sub), listOf(
            SheetAction(stringResource(R.string.keep_always), DialerIcons.Calendar) { vm.keepFor(null) },
            SheetAction(stringResource(R.string.keep_7), DialerIcons.Calendar) { vm.keepFor(7) },
            SheetAction(stringResource(R.string.keep_30), DialerIcons.Calendar) { vm.keepFor(30) },
        )) { keepSheet = false }
    }
    if (simSheet) {
        ActionSheet(stringResource(R.string.sim_for_contact), null, buildList {
            add(SheetAction(stringResource(R.string.contact_sim_auto), DialerIcons.Sim) { vm.setSim(null) })
            s.sims.forEach { sim -> add(SheetAction(sim.label, DialerIcons.Sim) { vm.setSim(sim.key) }) }
        }) { simSheet = false }
    }
    if (confirmDelete && c != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.delete_contact_confirm, c.displayName)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete { if (it) onBack() } }) { Text(stringResource(R.string.delete), color = colors.danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (newNote || noteEditor != null) {
        val existing = noteEditor
        NoteDialog(
            initial = existing?.text.orEmpty(),
            // Each callback always calls set (with the old text when AI can't help), so the dialog never stays busy.
            onTidy = { t, set ->
                vm.aiText(com.gitdailer.data.calllog.stats.AiWriter.tidyPrompt(t), com.gitdailer.data.calllog.stats.AiWriter.tidy(t)) { r, byAi ->
                    set(r ?: t)
                    if (!byAi) Toast.makeText(context, R.string.ai_unavailable_plain, Toast.LENGTH_SHORT).show()
                }
            },
            onTranslate = { t, toHindi, set ->
                vm.aiText(com.gitdailer.data.calllog.stats.AiWriter.translatePrompt(t, toHindi), null) { r, _ ->
                    set(r ?: t)
                    if (r == null) Toast.makeText(context, R.string.note_translate_needs_ai, Toast.LENGTH_LONG).show()
                }
            },
            onSave = { vm.saveNote(it, existing?.id ?: 0); newNote = false; noteEditor = null },
            onDelete = existing?.let { n -> { vm.deleteNote(n.id); noteEditor = null } },
            onDismiss = { newNote = false; noteEditor = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InfoRow(
    label: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    trailingIcon: ImageVector? = null,
    trailingLabel: String? = null,
    onTrailing: (() -> Unit)? = null,
) {
    val colors = DialerTheme.colors
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = DialerTheme.typography.footnote, color = colors.textSecondary)
            Text(value, style = DialerTheme.typography.body, color = colors.accent)
        }
        if (trailingIcon != null && onTrailing != null) BareIconButton(trailingIcon, trailingLabel.orEmpty(), onTrailing)
        else Icon(icon, null, tint = colors.textTertiary)
    }
}

@Composable
private fun NoteDialog(
    initial: String,
    onTidy: (String, (String) -> Unit) -> Unit,
    onTranslate: (String, Boolean, (String) -> Unit) -> Unit,
    onSave: (String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var working by remember { mutableStateOf(false) }
    var pickLanguage by remember { mutableStateOf(false) }
    if (pickLanguage) {
        // Ask which language; the suggested one (opposite of the note's) comes first and is highlighted.
        val toHindiFirst = com.gitdailer.data.calllog.stats.AiWriter.defaultTargetHindi(text)
        val choices = if (toHindiFirst) listOf(true, false) else listOf(false, true)
        AlertDialog(
            onDismissRequest = { pickLanguage = false },
            title = { Text(stringResource(R.string.translate_to)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEachIndexed { i, toHindi ->
                        com.gitdailer.core.designsystem.component.PillButton(
                            stringResource(if (toHindi) R.string.lang_hindi else R.string.lang_english),
                            { pickLanguage = false; working = true; onTranslate(text, toHindi) { text = it; working = false } },
                            style = if (i == 0) com.gitdailer.core.designsystem.component.PillStyle.Filled else com.gitdailer.core.designsystem.component.PillStyle.Soft,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pickLanguage = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.private_notes)) },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, placeholder = { Text(stringResource(R.string.note_placeholder)) }, minLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth())
                // Tidy (spelling and grammar) and Translate (Hindi ⇄ English), written on the phone.
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.gitdailer.core.designsystem.component.PillButton(stringResource(R.string.c_note_tidy),
                        { working = true; onTidy(text) { text = it; working = false } }, enabled = text.isNotBlank() && !working,
                        style = com.gitdailer.core.designsystem.component.PillStyle.Soft, icon = DialerIcons.Sparkle,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp))
                    com.gitdailer.core.designsystem.component.PillButton(stringResource(R.string.note_translate),
                        { pickLanguage = true }, enabled = text.isNotBlank() && !working,
                        style = com.gitdailer.core.designsystem.component.PillStyle.Soft, icon = DialerIcons.Globe,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp))
                }
                if (working) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp), color = DialerTheme.colors.accent)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.private_notes_hint), style = DialerTheme.typography.caption, color = DialerTheme.colors.textSecondary)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = DialerTheme.colors.danger) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** Formats contact event dates ("1990-05-14" or "--05-14") for display. */
object EventDates {
    fun display(raw: String, locale: java.util.Locale = java.util.Locale.getDefault()): String {
        val noYear = Regex("""--(\d{2})-(\d{2})""").matchEntire(raw)
        // Some apps save custom dates (Wedding, Engagement, Bday) as plain digits: 20200210.
        val digits = Regex("""(\d{4})(\d{2})(\d{2})""").matchEntire(raw.trim())
        if (digits != null) return try {
            java.time.LocalDate.of(digits.groupValues[1].toInt(), digits.groupValues[2].toInt(), digits.groupValues[3].toInt())
                .format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG).withLocale(locale))
        } catch (_: Exception) { raw }
        return try {
            if (noYear != null) {
                val md = java.time.MonthDay.of(noYear.groupValues[1].toInt(), noYear.groupValues[2].toInt())
                md.format(java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "d MMMM"), locale))
            } else {
                java.time.LocalDate.parse(raw.take(10)).format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG).withLocale(locale))
            }
        } catch (_: Exception) { raw }
    }
}


/** "Ask about Mom": a question box with a few starters; plain-code answers, AI only for notes. */
@Composable
private fun AskCard(name: String, onAsk: (String, (String?, Boolean) -> Unit) -> Unit) {
    val colors = DialerTheme.colors
    var question by rememberSaveable { mutableStateOf("") }
    var answer by remember { mutableStateOf<Pair<String?, Boolean>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val notUnderstood = stringResource(R.string.c_ask_not_understood)
    fun go(q: String) {
        if (q.isBlank() || busy) return
        question = q; busy = true; answer = null
        onAsk(q.trim()) { a, ai -> answer = (a ?: notUnderstood) to ai; busy = false }
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        GroupedSection {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(DialerIcons.Search, null, tint = colors.accent)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.ask_title, name), style = DialerTheme.typography.bodyStrong, color = colors.accent)
                }
                OutlinedTextField(
                    question, { question = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.c_ask_hint)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { go(question) }),
                    trailingIcon = { BareIconButton(DialerIcons.Sparkle, stringResource(R.string.ask_go), onClick = { go(question) }) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(R.string.ask_s_last, R.string.ask_s_time, R.string.ask_s_missed, R.string.ask_s_notes).forEach { id ->
                        val t = stringResource(id)
                        com.gitdailer.core.designsystem.component.PillButton(t, { go(t) },
                            style = com.gitdailer.core.designsystem.component.PillStyle.Soft,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
                if (busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp), color = colors.accent)
                answer?.let { (text, ai) ->
                    Text(text.orEmpty(), style = DialerTheme.typography.body, color = colors.textPrimary, modifier = Modifier.padding(top = 10.dp))
                    Text(stringResource(if (ai) R.string.ask_foot_ai else R.string.ask_foot_basic), style = DialerTheme.typography.caption, color = colors.textSecondary, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

/** One moment with this person: a call, a note or a follow-up. */
internal data class Moment(val at: Long, val kind: Kind, val text: String, val seconds: Long = 0) {
    enum class Kind { INCOMING, OUTGOING, MISSED, NOTE, FOLLOW_UP }
}

/** Calls, notes and follow-ups with this person, newest first. Pure, so it is tested. */
internal fun timelineOf(calls: List<com.gitdailer.core.model.CallLogEntry>, notes: List<com.gitdailer.core.model.ContactNote>, followUps: List<com.gitdailer.core.model.Reminder>): List<Moment> = buildList {
    calls.forEach { c ->
        val kind = when (c.type) {
            com.gitdailer.core.model.CallType.OUTGOING -> Moment.Kind.OUTGOING
            com.gitdailer.core.model.CallType.INCOMING, com.gitdailer.core.model.CallType.ANSWERED_EXTERNALLY -> if (c.durationSeconds > 0) Moment.Kind.INCOMING else Moment.Kind.MISSED
            else -> Moment.Kind.MISSED
        }
        add(Moment(c.date, kind, "", c.durationSeconds))
    }
    notes.forEach { add(Moment(it.updatedAt, Moment.Kind.NOTE, it.text)) }
    followUps.forEach { add(Moment(it.dueAt, Moment.Kind.FOLLOW_UP, it.note.orEmpty())) }
}.sortedByDescending { it.at }

/** A vertical timeline with coloured dots, the 8 latest moments first and the rest on demand. */
@Composable
private fun Timeline(moments: List<Moment>) {
    val colors = DialerTheme.colors
    val context = LocalContext.current
    var all by rememberSaveable { mutableStateOf(false) }
    val shown = if (all) moments.take(200) else moments.take(8)
    GroupedSection {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            shown.forEachIndexed { i, m ->
                val (tint, label) = when (m.kind) {
                    Moment.Kind.INCOMING -> colors.accent to stringResource(R.string.tl_incoming, minutesText(m.seconds))
                    Moment.Kind.OUTGOING -> colors.call to stringResource(R.string.tl_outgoing, minutesText(m.seconds))
                    Moment.Kind.MISSED -> colors.missed to stringResource(R.string.tl_missed)
                    Moment.Kind.NOTE -> androidx.compose.ui.graphics.Color(0xFFFF9500) to m.text
                    Moment.Kind.FOLLOW_UP -> androidx.compose.ui.graphics.Color(0xFFAF52DE) to (m.text.ifBlank { stringResource(R.string.followup_call_back) })
                }
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).padding(horizontal = 16.dp)) {
                    // Rail: a line through every dot, the dot coloured by kind.
                    Box(Modifier.width(20.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.width(2.dp).fillMaxHeight().padding(top = if (i == 0) 14.dp else 0.dp, bottom = if (i == shown.lastIndex) 0.dp else 0.dp)
                            .background(if (i == shown.lastIndex && !(moments.size > shown.size)) androidx.compose.ui.graphics.Color.Transparent else colors.separator))
                        Box(Modifier.padding(top = 10.dp).size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tint))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(label, style = DialerTheme.typography.body, color = colors.textPrimary, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(android.text.format.DateUtils.formatDateTime(context, m.at,
                            android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME or android.text.format.DateUtils.FORMAT_ABBREV_ALL),
                            style = DialerTheme.typography.caption, color = colors.textSecondary)
                    }
                }
            }
            if (moments.size > 8) {
                Text(stringResource(if (all) R.string.tl_less else R.string.tl_more, moments.size),
                    style = DialerTheme.typography.bodyStrong, color = colors.accent,
                    modifier = Modifier.fillMaxWidth().clickable { all = !all }.padding(horizontal = 16.dp, vertical = 12.dp))
            }
        }
    }
}

private fun minutesText(s: Long): String = if (s < 60) "${s}s" else "${s / 60} min"


/** One-time "tilt your phone" hint under a contact photo; fades out after a few seconds and never shows again. */
@Composable
private fun TiltHint(show: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (!show || DialerTheme.motion.reduced) return
    val prefs = remember { context.getSharedPreferences("ui_hints", android.content.Context.MODE_PRIVATE) }
    var visible by remember { mutableStateOf(!prefs.getBoolean("tilt_hint_shown", false)) }
    LaunchedEffect(visible) {
        if (visible) { prefs.edit().putBoolean("tilt_hint_shown", true).apply(); kotlinx.coroutines.delay(4_000); visible = false }
    }
    androidx.compose.animation.AnimatedVisibility(visible, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(DialerIcons.Sparkle, null, tint = DialerTheme.colors.accent, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.tilt_hint), style = DialerTheme.typography.caption, color = DialerTheme.colors.textSecondary)
        }
    }
}
