package com.gitdailer.feature.assistant

import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.common.AutoWish
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.data.local.AutoWishEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import javax.inject.Inject

internal fun formatWhen(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

/** Date then time, with the platform pickers. The time must fall between 9 am and 9 pm; [onPicked] gets the moment. */
internal fun pickDateTime(context: Context, initial: Long, onPicked: (Long) -> Unit) {
    val c = Calendar.getInstance().apply { timeInMillis = initial }
    android.app.DatePickerDialog(context, { _, y, m, d ->
        android.app.TimePickerDialog(context, { _, h, min ->
            val at = Calendar.getInstance().apply { set(y, m, d, h, min, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
            onPicked(at)
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), android.text.format.DateFormat.is24HourFormat(context)).show()
    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).apply {
        datePicker.minDate = System.currentTimeMillis() - 1_000
    }.show()
}

/** A sensible first suggestion: the next round half hour that is in hours (today, else tomorrow 10:00). */
internal fun defaultWhen(now: Long = System.currentTimeMillis()): Long {
    // India time: the 9 am to 9 pm window is the service's, wherever the phone is.
    val c = Calendar.getInstance(java.util.TimeZone.getTimeZone(ScheduleLogic.ZONE)).apply { timeInMillis = now + 30 * 60_000; set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    c.set(Calendar.MINUTE, if (c.get(Calendar.MINUTE) < 30) 30 else 0)
    if (c.get(Calendar.MINUTE) == 0) c.add(Calendar.HOUR_OF_DAY, 1)
    if (!CallHours.allowed(c.get(Calendar.HOUR_OF_DAY))) {
        if (c.get(Calendar.HOUR_OF_DAY) >= CallHours.END) c.add(Calendar.DAY_OF_MONTH, 1)
        c.set(Calendar.HOUR_OF_DAY, 10); c.set(Calendar.MINUTE, 0)
    }
    return c.timeInMillis
}

/** Reads the number and name of a contact phone row the system picker returned. */
internal fun readPicked(context: Context, uri: android.net.Uri?): CallPerson? = runCatching {
    uri ?: return null
    context.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) CallPerson(c.getString(0).orEmpty(), c.getString(1)) else null
    }
}.getOrNull()

internal fun pickContactIntent() = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)

@Composable
internal fun statusLabel(s: ScheduledCallStatus): String = stringResource(when (s) {
    ScheduledCallStatus.SCHEDULED -> R.string.sched_status_scheduled
    ScheduledCallStatus.CALLING -> R.string.sched_status_calling
    ScheduledCallStatus.PLACED -> R.string.sched_status_placed
    ScheduledCallStatus.DONE -> R.string.sched_status_done
    ScheduledCallStatus.NO_ANSWER -> R.string.sched_status_no_answer
    ScheduledCallStatus.FAILED -> R.string.sched_status_failed
    ScheduledCallStatus.CANCELLED -> R.string.sched_status_cancelled
})

// ------------------------------------------------------------------------------------------------ list

@HiltViewModel
class ScheduledCallsViewModel @Inject constructor(
    private val repo: ScheduledCallsRepository,
    private val assistant: AssistantRepository,
) : ViewModel() {
    val calls: StateFlow<List<ScheduledCall>> = repo.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _web = MutableStateFlow<List<ScheduledCall>>(emptyList())
    /** Calls scheduled on the web page (made by the server). */
    val web: StateFlow<List<ScheduledCall>> = _web

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        runCatching { assistant.refresh() } // brings replies in for placed calls
        _web.value = assistant.webScheduled().orEmpty()
        repo.arm()
    }

    fun cancel(c: ScheduledCall) = viewModelScope.launch {
        if (c.webId != null) { assistant.cancelWebScheduled(c.webId); _web.value = assistant.webScheduled().orEmpty() } else repo.cancel(c.id)
    }
    fun delete(c: ScheduledCall) = viewModelScope.launch {
        if (c.webId != null) { assistant.cancelWebScheduled(c.webId); _web.value = assistant.webScheduled().orEmpty() } else repo.delete(c.id)
    }
    fun reschedule(c: ScheduledCall, at: Long) = viewModelScope.launch { repo.reschedule(c.id, at) }
}

/** Call assistant → Scheduled calls: what's coming, what's waiting for an answer, and what happened (with the reply). */
@Composable
fun ScheduledCallsScreen(onBack: () -> Unit, onNew: () -> Unit, onEdit: (Long) -> Unit, onWishes: () -> Unit, vm: ScheduledCallsViewModel = hiltViewModel()) {
    val local by vm.calls.collectAsStateWithLifecycle()
    val web by vm.web.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var badTime by remember { mutableStateOf(false) }
    val all = (local + web)
    val upcoming = all.filter { it.status.upcoming }.sortedBy { it.dueAt }
    val waiting = all.filter { it.status == ScheduledCallStatus.PLACED }.sortedByDescending { it.placedAt ?: it.dueAt }
    val finished = all.filter { it.status.finished }.sortedByDescending { it.dueAt }
    val reschedule: (ScheduledCall) -> Unit = { c ->
        pickDateTime(context, maxOf(c.dueAt, defaultWhen())) { at ->
            if (at <= System.currentTimeMillis() || !ScheduleLogic.inHours(at)) badTime = true else vm.reschedule(c, at)
        }
    }
    Frame(stringResource(R.string.sched_title), onBack) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(stringResource(R.string.sched_new), onNew, Modifier.weight(1f), icon = DialerIcons.Add)
                PillButton(stringResource(R.string.sched_refresh), { vm.refresh() }, style = PillStyle.Soft)
            }
        }
        item { GroupedSection { SettingsNavRow(stringResource(R.string.wish_title), onWishes, DialerIcons.Cake, Color(0xFFFF2D55), subtitle = stringResource(R.string.wish_nav_sub)) } }
        if (all.isEmpty()) item {
            Text(stringResource(R.string.sched_empty), style = DialerTheme.typography.body, color = DialerTheme.colors.textSecondary,
                modifier = Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center)
        }
        if (upcoming.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.sched_upcoming)) }
            upcoming.forEach { c -> item(key = "u${c.webId ?: c.id}") {
                CallCard(c, actions = {
                    if (c.webId == null && c.status == ScheduledCallStatus.SCHEDULED) PillButton(stringResource(R.string.sched_edit), { onEdit(c.id) }, style = PillStyle.Soft, contentPadding = SmallPill)
                    PillButton(stringResource(R.string.sched_cancel), { vm.cancel(c) }, style = PillStyle.Plain, contentPadding = SmallPill)
                })
            } }
        }
        if (waiting.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.sched_waiting)) }
            waiting.forEach { c -> item(key = "w${c.webId ?: c.id}") { CallCard(c, actions = {}) } }
        }
        if (finished.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.sched_finished)) }
            finished.forEach { c -> item(key = "f${c.webId ?: c.id}") {
                CallCard(c, actions = {
                    if (c.webId == null) PillButton(stringResource(R.string.sched_reschedule), { reschedule(c) }, style = PillStyle.Soft, contentPadding = SmallPill)
                    PillButton(stringResource(R.string.sched_remove), { vm.delete(c) }, style = PillStyle.Plain, contentPadding = SmallPill)
                })
            } }
        }
        item {
            Text(stringResource(R.string.sched_footer), style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
        }
    }
    if (badTime) AlertDialog(onDismissRequest = { badTime = false }, text = { Text(stringResource(R.string.sched_bad_time)) },
        confirmButton = { TextButton(onClick = { badTime = false }) { Text(stringResource(R.string.sched_ok)) } })
}

private val SmallPill = PaddingValues(horizontal = 14.dp, vertical = 8.dp)

@Composable
private fun CallCard(c: ScheduledCall, actions: @Composable () -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(22.dp)).background(colors.surface).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.gitdailer.core.designsystem.component.ContactAvatar(c.name ?: c.number, null, c.number, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(c.name ?: c.number, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, maxLines = 1)
                Text(formatWhen(c.dueAt) + (if (c.name != null) " · " + c.number else ""), style = DialerTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
            }
            val bad = c.status == ScheduledCallStatus.FAILED
            Text(statusLabel(c.status), style = DialerTheme.typography.caption, color = if (bad) colors.danger else colors.accent,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (bad) colors.danger.copy(alpha = 0.12f) else colors.accentSoft).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        val tags = listOfNotNull(
            stringResource(R.string.sched_tag_web).takeIf { c.webId != null },
            stringResource(R.string.sched_tag_birthday).takeIf { c.origin == ScheduledCallOrigin.BIRTHDAY },
            stringResource(R.string.sched_tag_anniversary).takeIf { c.origin == ScheduledCallOrigin.ANNIVERSARY },
        )
        if (tags.isNotEmpty()) Text(tags.joinToString(" · "), style = DialerTheme.typography.caption, color = colors.textTertiary, modifier = Modifier.padding(top = 6.dp))
        Text(c.message, style = DialerTheme.typography.callout, color = colors.textPrimary, modifier = Modifier.padding(top = 8.dp), maxLines = 4)
        if (c.status == ScheduledCallStatus.FAILED || (c.status == ScheduledCallStatus.SCHEDULED && c.failure != null)) c.failure?.let {
            Text(stringResource(if (c.status == ScheduledCallStatus.FAILED) R.string.sched_failed_why else R.string.sched_retrying, stringResource(ScheduledCallNotifications.failureText(it))),
                style = DialerTheme.typography.caption, color = colors.danger, modifier = Modifier.padding(top = 6.dp))
        }
        c.reply?.let { Text(stringResource(R.string.sched_reply, it), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, modifier = Modifier.padding(top = 8.dp)) }
        c.summary?.let { Text(it, style = DialerTheme.typography.caption, color = colors.textSecondary, modifier = Modifier.padding(top = 4.dp)) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) { actions() }
    }
}

// ------------------------------------------------------------------------------------------------ form

/** One person in the form: number, the name the assistant should say, and optionally their own message. */
data class PersonDraft(val number: String, val name: String, val own: String = "")

@HiltViewModel
class ScheduleCallViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: ScheduledCallsRepository,
) : ViewModel() {
    val editId: Long = savedState.get<String>("id")?.toLongOrNull() ?: 0L
    val prefillTo: String? = savedState.get<String>("to")?.takeIf { it.isNotBlank() }
    val prefillName: String? = savedState.get<String>("name")?.takeIf { it.isNotBlank() }
    private val _loaded = MutableStateFlow<ScheduledCall?>(null)
    val loaded: StateFlow<ScheduledCall?> = _loaded
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved

    init { if (editId != 0L) viewModelScope.launch { _loaded.value = repo.get(editId) } }

    fun save(people: List<PersonDraft>, at: Long, purpose: OutboundRequest.Purpose, values: Map<String, String>, reply: Boolean, hindi: Boolean) {
        val message = PurposeForm.message(purpose, values)
        val details = PurposeForm.details(purpose, values)
        viewModelScope.launch {
            if (editId != 0L) {
                val p = people.first()
                repo.update(editId, p.name, purpose, details, message, reply, hindi, at)
            } else {
                repo.schedule(people.map { CallPerson(it.number.trim(), it.name, it.own) }, at, purpose, details, message, reply, hindi)
            }
            _saved.value = true
        }
    }
}

/** True for something the server can call: a full international number or an Indian 10-digit one. */
internal fun callable(n: String): Boolean { val d = n.filter(Char::isDigit); return d.length in 10..15 }

/** "Schedule a call": one or more people, the name to say for each, what to say, and when. Also edits one scheduled call. */
@Composable
fun ScheduleCallScreen(onBack: () -> Unit, vm: ScheduleCallViewModel = hiltViewModel()) {
    val colors = DialerTheme.colors
    val context = LocalContext.current
    val editing = vm.editId != 0L
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    LaunchedEffect(saved) { if (saved) onBack() }
    // Saved across rotation (and the system reclaiming the app): each person as number, name, own message.
    val people = rememberSaveable(
        saver = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<PersonDraft>, String>(
            save = { l -> l.flatMap { p -> listOf(p.number, p.name, p.own) } },
            restore = { r -> mutableStateListOf<PersonDraft>().apply { r.chunked(3).forEach { c -> if (c.size == 3) add(PersonDraft(c[0], c[1], c[2])) } } },
        ),
    ) { mutableStateListOf<PersonDraft>().apply { vm.prefillTo?.let { add(PersonDraft(it, vm.prefillName.orEmpty())) } } }
    var purpose by rememberSaveable { mutableStateOf(OutboundRequest.Purpose.DELIVER_MESSAGE) }
    val values = rememberSaveable(
        saver = androidx.compose.runtime.saveable.mapSaver(
            save = { m -> m.toMap() },
            restore = { r -> mutableStateMapOf<String, String>().apply { r.forEach { (k, v) -> put(k, v as String) } } },
        ),
    ) { mutableStateMapOf<String, String>() }
    var reply by rememberSaveable { mutableStateOf(false) }
    var hindi by rememberSaveable { mutableStateOf(false) }
    var at by rememberSaveable { mutableStateOf(defaultWhen()) }
    var typed by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<Int?>(null) }
    // Saved too: after a rotation the loaded call must not overwrite what the user has typed since.
    var filled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        val c = loaded ?: return@LaunchedEffect
        if (filled) return@LaunchedEffect
        filled = true
        people.clear(); people.add(PersonDraft(c.number, c.name.orEmpty()))
        purpose = c.purpose; values.clear(); values.putAll(c.details); if (values.isEmpty()) values["message"] = c.message
        reply = c.replyNeeded; hindi = c.hindi; at = if (c.dueAt > System.currentTimeMillis()) c.dueAt else defaultWhen()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        readPicked(context, r.data?.data)?.let { p -> if (people.none { ScheduleLogic.samePerson(it.number, p.number) }) people.add(PersonDraft(p.number, p.name.orEmpty())) }
    }
    val ready = PurposeForm.ready(purpose, values) && people.isNotEmpty()
    val save = {
        problem = when {
            people.isEmpty() -> R.string.sched_need_person
            people.any { !callable(it.number) } -> R.string.ask_invalid_number
            at <= System.currentTimeMillis() || ScheduleLogic.stagger(at, people.size).any { !ScheduleLogic.inHours(it) } -> R.string.sched_bad_time
            !PurposeForm.ready(purpose, values) -> R.string.sched_need_message
            else -> null
        }
        if (problem == null) vm.save(people.toList(), at, purpose, values.toMap(), reply, hindi)
    }

    Frame(stringResource(if (editing) R.string.sched_edit_title else R.string.sched_new_title), onBack) {
        item { SectionHeader(stringResource(R.string.sched_people)) }
        people.forEachIndexed { i, p ->
            item(key = "p$i") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(colors.surface).padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.number, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, modifier = Modifier.weight(1f))
                        if (!editing) TextButton(onClick = { people.removeAt(i) }) { Text(stringResource(R.string.sched_remove)) }
                    }
                    // The owner's ask: say a chosen name, not whatever the contact is saved as ("SYK AO Amit kumar").
                    OutlinedTextField(p.name, { v -> people[i] = p.copy(name = v.take(60)) }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.name_to_use)) }, singleLine = true,
                        supportingText = { Text(stringResource(R.string.name_to_use_hint)) })
                    if (!editing && people.size > 1) OutlinedTextField(p.own, { v -> people[i] = p.copy(own = v.take(500)) }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.sched_own_message)) }, minLines = 1)
                }
            }
        }
        if (!editing) item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(typed, { typed = it.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' }.take(20) }, Modifier.weight(1f),
                        label = { Text(stringResource(R.string.sched_type_number)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                    PillButton(stringResource(R.string.sched_add), {
                        if (callable(typed)) { people.add(PersonDraft(typed.trim(), "")); typed = "" } else problem = R.string.ask_invalid_number
                    }, style = PillStyle.Soft, contentPadding = SmallPill)
                }
                Spacer(Modifier.padding(4.dp))
                PillButton(stringResource(R.string.sched_pick_contact), { runCatching { picker.launch(pickContactIntent()) } }, Modifier.fillMaxWidth(),
                    style = PillStyle.Soft, icon = DialerIcons.Contacts)
                if (people.size > 1) Text(stringResource(R.string.sched_gap_note), style = DialerTheme.typography.caption, color = colors.textSecondary,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
        item { SectionHeader(stringResource(R.string.sched_when)) }
        item {
            GroupedSection {
                SettingsNavRow(formatWhen(at), {
                    pickDateTime(context, at) { picked -> if (picked <= System.currentTimeMillis() || !ScheduleLogic.inHours(picked)) problem = R.string.sched_bad_time else at = picked }
                }, DialerIcons.Calendar, Color(0xFFFF9500), subtitle = stringResource(R.string.sched_hours_note))
            }
        }
        item { SectionHeader(stringResource(R.string.assistant_purpose)) }
        item {
            GroupedSection {
                OutboundRequest.Purpose.entries.forEachIndexed { i, p ->
                    if (i > 0) RowSeparator(inset = 16.dp)
                    SettingsToggleRow(stringResource(purposeLabel(p)), purpose == p, { if (it && purpose != p) { purpose = p; reply = PurposeForm.replyByDefault(p) } })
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
            Text(stringResource(R.string.assistant_will_say, PurposeForm.message(purpose, values)), style = DialerTheme.typography.caption,
                color = colors.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.assistant_need_reply), reply, { reply = it })
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.assistant_in_hindi), hindi, { hindi = it })
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PillButton(stringResource(if (editing) R.string.sched_save else R.string.sched_schedule_n, people.size.coerceAtLeast(1)), save,
                    Modifier.fillMaxWidth(), icon = DialerIcons.Calendar)
                problem?.let { Text(stringResource(it), style = DialerTheme.typography.footnote, color = colors.danger, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ wishes

@HiltViewModel
class WishesViewModel @Inject constructor(private val wishes: WishesRepository) : ViewModel() {
    val settings: StateFlow<WishSettings> = wishes.settings.stateIn(viewModelScope, SharingStarted.Eagerly, WishSettings())
    val auto: StateFlow<List<AutoWishEntity>> = wishes.autoList.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _upcoming = MutableStateFlow<List<Pair<UpcomingEvent, Boolean>>>(emptyList())
    /** Next 30 days, with whether a wish is already scheduled. */
    val upcoming: StateFlow<List<Pair<UpcomingEvent, Boolean>>> = _upcoming
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    init { load() }

    fun load() = viewModelScope.launch { _upcoming.value = wishes.upcoming(30).map { it to wishes.alreadyScheduled(it) } }
    fun save(s: WishSettings) = viewModelScope.launch { wishes.save(s); load() }
    fun defaultText(o: ScheduledCallOrigin) = wishes.defaultText(o)
    fun schedule(e: UpcomingEvent, name: String) = viewModelScope.launch {
        val at = wishes.scheduleWish(e, name)
        _message.value = at?.let { formatWhen(it) }
        if (at == null) _notScheduled.value = true
        load()
    }
    fun clearMessage() { _message.value = null; _notScheduled.value = false }
    private val _notScheduled = MutableStateFlow(false)
    /** The last "Schedule" couldn't be done (no number, or too late today); the screen says so. */
    val notScheduled: StateFlow<Boolean> = _notScheduled
    fun setAuto(e: UpcomingEvent, on: Boolean) = viewModelScope.launch {
        val cur = auto.value.firstOrNull { it.lookupKey == e.lookupKey }
        val b = if (e.origin == ScheduledCallOrigin.BIRTHDAY) on else cur?.birthday ?: false
        val a = if (e.origin == ScheduledCallOrigin.ANNIVERSARY) on else cur?.anniversary ?: false
        wishes.set(e.lookupKey, e.name, e.number ?: cur?.number ?: return@launch, AutoWish(b, a))
    }
    fun removeAuto(key: String) = viewModelScope.launch { wishes.set(key, "", "", AutoWish(false, false)) }
}

/** Call assistant → Birthday & anniversary wishes. */
@Composable
fun WishesScreen(onBack: () -> Unit, vm: WishesViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val auto by vm.auto.collectAsStateWithLifecycle()
    val upcoming by vm.upcoming.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val notScheduled by vm.notScheduled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = DialerTheme.colors
    var editText by remember { mutableStateOf<ScheduledCallOrigin?>(null) }
    var confirm by remember { mutableStateOf<UpcomingEvent?>(null) }
    Frame(stringResource(R.string.wish_title), onBack) {
        item {
            Text(stringResource(R.string.wish_intro), style = DialerTheme.typography.body, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.wish_suggest), s.suggest, { vm.save(s.copy(suggest = it)) }, subtitle = stringResource(R.string.wish_suggest_sub))
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.wish_birthdays), s.birthdays, { vm.save(s.copy(birthdays = it)) })
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.wish_anniversaries), s.anniversaries, { vm.save(s.copy(anniversaries = it)) })
                RowSeparator(inset = 16.dp)
                SettingsNavRow(stringResource(R.string.wish_time), {
                    android.app.TimePickerDialog(context, { _, h, m ->
                        if (CallHours.allowed(h) && h * 60 + m <= CallHours.END * 60 - 15) vm.save(s.copy(minute = h * 60 + m))
                        else android.widget.Toast.makeText(context, R.string.sched_bad_time, android.widget.Toast.LENGTH_LONG).show()
                    }, s.minute / 60, s.minute % 60, android.text.format.DateFormat.is24HourFormat(context)).show()
                }, value = "%02d:%02d".format(s.minute / 60, s.minute % 60))
                RowSeparator(inset = 16.dp)
                SettingsToggleRow(stringResource(R.string.assistant_in_hindi), s.hindi, { vm.save(s.copy(hindi = it)) })
                RowSeparator(inset = 16.dp)
                SettingsNavRow(stringResource(R.string.wish_text_birthday), { editText = ScheduledCallOrigin.BIRTHDAY })
                RowSeparator(inset = 16.dp)
                SettingsNavRow(stringResource(R.string.wish_text_anniversary), { editText = ScheduledCallOrigin.ANNIVERSARY })
            }
        }
        item { SectionHeader(stringResource(R.string.wish_upcoming)) }
        if (upcoming.isEmpty()) item {
            Text(stringResource(R.string.wish_none), style = DialerTheme.typography.callout, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        upcoming.forEach { (e, done) ->
            item(key = "e${e.lookupKey}${e.origin}") {
                val isAuto = auto.firstOrNull { it.lookupKey == e.lookupKey }?.let { if (e.origin == ScheduledCallOrigin.BIRTHDAY) it.birthday else it.anniversary } == true
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(colors.surface).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Icon(if (e.origin == ScheduledCallOrigin.BIRTHDAY) DialerIcons.Cake else DialerIcons.Event, null, tint = colors.accent)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.name, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
                            Text(stringResource(if (e.origin == ScheduledCallOrigin.BIRTHDAY) R.string.sched_tag_birthday else R.string.sched_tag_anniversary) + " · " +
                                e.date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)),
                                style = DialerTheme.typography.caption, color = colors.textSecondary)
                        }
                        when {
                            done -> Text(stringResource(R.string.wish_scheduled), style = DialerTheme.typography.caption, color = colors.accent)
                            e.number == null -> Text(stringResource(R.string.wish_no_number), style = DialerTheme.typography.caption, color = colors.textSecondary)
                            else -> PillButton(stringResource(R.string.wish_action_schedule), { confirm = e }, style = PillStyle.Soft, contentPadding = SmallPill)
                        }
                    }
                    if (e.number != null) SettingsToggleRow(stringResource(R.string.wish_every_year), isAuto, { vm.setAuto(e, it) })
                }
            }
        }
        item { SectionHeader(stringResource(R.string.wish_auto_list)) }
        if (auto.isEmpty()) item {
            Text(stringResource(R.string.wish_auto_none), style = DialerTheme.typography.callout, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        } else item {
            GroupedSection {
                auto.forEachIndexed { i, a ->
                    if (i > 0) RowSeparator(inset = 16.dp)
                    val what = listOfNotNull(stringResource(R.string.sched_tag_birthday).takeIf { a.birthday }, stringResource(R.string.sched_tag_anniversary).takeIf { a.anniversary }).joinToString(" · ")
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = DialerTheme.typography.body, color = colors.textPrimary)
                            Text(what, style = DialerTheme.typography.caption, color = colors.textSecondary)
                        }
                        TextButton(onClick = { vm.removeAuto(a.lookupKey) }) { Text(stringResource(R.string.sched_remove)) }
                    }
                }
            }
        }
        item {
            Text(stringResource(R.string.wish_footer), style = DialerTheme.typography.footnote, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
        }
    }
    confirm?.let { e ->
        var name by remember(e) { mutableStateOf(e.name) }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.wish_confirm_title, e.name)) },
            text = {
                Column {
                    Text(stringResource(R.string.wish_confirm_body))
                    OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                        label = { Text(stringResource(R.string.name_to_use)) })
                }
            },
            confirmButton = { TextButton(onClick = { confirm = null; vm.schedule(e, name) }) { Text(stringResource(R.string.wish_action_schedule)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.assistant_confirm_no)) } },
        )
    }
    message?.let { m ->
        AlertDialog(onDismissRequest = vm::clearMessage, text = { Text(stringResource(R.string.wish_scheduled_for, m)) },
            confirmButton = { TextButton(onClick = vm::clearMessage) { Text(stringResource(R.string.sched_ok)) } })
    }
    if (notScheduled && message == null) {
        AlertDialog(onDismissRequest = vm::clearMessage, text = { Text(stringResource(R.string.wish_not_scheduled)) },
            confirmButton = { TextButton(onClick = vm::clearMessage) { Text(stringResource(R.string.sched_ok)) } })
    }
    editText?.let { o ->
        val current = (if (o == ScheduledCallOrigin.ANNIVERSARY) s.anniversaryText else s.birthdayText) ?: vm.defaultText(o)
        var text by remember(o) { mutableStateOf(current) }
        AlertDialog(
            onDismissRequest = { editText = null },
            title = { Text(stringResource(if (o == ScheduledCallOrigin.ANNIVERSARY) R.string.wish_text_anniversary else R.string.wish_text_birthday)) },
            text = {
                Column {
                    OutlinedTextField(text, { text = it.take(400) }, Modifier.fillMaxWidth(), minLines = 3)
                    Text(stringResource(R.string.wish_text_hint), style = DialerTheme.typography.caption, color = colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    editText = null
                    vm.save(if (o == ScheduledCallOrigin.ANNIVERSARY) s.copy(anniversaryText = text) else s.copy(birthdayText = text))
                }) { Text(stringResource(R.string.sched_save)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    editText = null
                    vm.save(if (o == ScheduledCallOrigin.ANNIVERSARY) s.copy(anniversaryText = null) else s.copy(birthdayText = null))
                }) { Text(stringResource(R.string.wish_text_reset)) }
            },
        )
    }
}
