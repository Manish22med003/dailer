package com.gitdailer.feature.assistant

import android.content.Context
import android.provider.ContactsContract
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gitdailer.core.common.AccountProvider
import com.gitdailer.core.common.AssistantRoutingSource
import com.gitdailer.core.common.RoutingSwitches
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.NotesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.assistantStore by preferencesDataStore("call_assistant")

data class AssistantSettings(
    val enabled: Boolean = false,
    val number: String = "",
    /** "<simKey>|<type>" for each forwarding the operator confirmed. */
    val confirmed: Set<String> = emptySet(),
    val routeWaiting: Boolean = false,
    val routeFirstTime: Boolean = false,
    val routeUnknown: Boolean = false,
    val routeAssistantNumber: Boolean = false,
    val autoSaveNotes: Boolean = false,
    /** The user's details for the agent (B6.3 short wizard). */
    val profile: AssistantProfile = AssistantProfile(),
    /** Put urgent / VIP callers through to the user's own number (owner decision: on by default). */
    val transferUrgent: Boolean = true,
    val transferVip: Boolean = true,
    /** Numbers always put through, and numbers marked spam (also on the phone's block list). */
    val vip: Set<String> = emptySet(),
    val spam: Set<String> = emptySet(),
    /** "Follow my calendar": busy while a busy calendar event is on (times only, never titles). */
    val followCalendar: Boolean = false,
) {
    fun busySims(): Set<String> = confirmed.filter { it.endsWith("|" + ForwardType.BUSY.name) }.map { it.substringBefore('|') }.toSet()

    fun isOn(simKey: String, type: ForwardType) = "$simKey|${type.name}" in confirmed
}

/** What the messages screen shows. */
sealed interface MessagesState {
    data object Loading : MessagesState
    data class Shown(val messages: List<AssistantMessage>) : MessagesState
    data object NotSetUp : MessagesState
    data object SignInNeeded : MessagesState
}

/**
 * Call assistant state: settings and confirmed forwarding (DataStore), and the messages fetched from
 * GIANT ROCK's server. Nothing here touches calling; it only places operator codes when the user asks.
 */
@Singleton
class AssistantRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accounts: AccountProvider,
    private val notes: NotesRepository,
    private val contacts: ContactsRepository,
    private val reminders: com.gitdailer.telecom.ReminderScheduler,
    private val blocked: com.gitdailer.data.blocking.BlockedNumbersRepository,
    private val calendar: com.gitdailer.data.local.replies.CalendarBusyReader,
    private val appSettings: com.gitdailer.data.preferences.SettingsRepository,
    private val scheduled: dagger.Lazy<ScheduledCallsRepository>,
    private val daysie: com.gitdailer.data.local.DaysieReader,
) : AssistantRoutingSource, com.gitdailer.core.common.CallerContextSource, com.gitdailer.data.local.replies.ReplyStatusSource {
    private object K {
        val enabled = booleanPreferencesKey("enabled")
        val number = stringPreferencesKey("number")
        val confirmed = stringSetPreferencesKey("confirmed")
        val lastSeenId = stringPreferencesKey("last_seen_id")
        val hidden = stringSetPreferencesKey("hidden")
        val unread = stringSetPreferencesKey("unread")
        val waiting = booleanPreferencesKey("route_waiting")
        val firstTime = booleanPreferencesKey("route_first_time")
        val unknown = booleanPreferencesKey("route_unknown")
        val assistantNumber = booleanPreferencesKey("route_assistant_number")
        val autoSave = booleanPreferencesKey("auto_save_notes")
        val saved = stringSetPreferencesKey("saved_to_contacts")
        val ownerName = stringPreferencesKey("owner_name")
        val businessName = stringPreferencesKey("business_name")
        val ownerNote = stringPreferencesKey("owner_note")
        val voice = stringPreferencesKey("voice")
        val availability = stringPreferencesKey("availability")
        val backOn = stringPreferencesKey("back_on")
        val shareable = stringPreferencesKey("shareable_info")
        val setupDone = booleanPreferencesKey("setup_done")
        val myNumber = stringPreferencesKey("my_number")
        val transferUrgent = booleanPreferencesKey("transfer_urgent")
        val transferVip = booleanPreferencesKey("transfer_vip")
        val vip = stringSetPreferencesKey("vip")
        val spam = stringSetPreferencesKey("spam")
        val reminded = stringSetPreferencesKey("reminded")
        val followCalendar = booleanPreferencesKey("follow_calendar")
        val businessMode = booleanPreferencesKey("business_mode")
        val faq = stringPreferencesKey("faq")
        val bookingOn = booleanPreferencesKey("booking_on")
        val bookingInfo = stringPreferencesKey("booking_info")
        /** Set while the calendar put the status on; holds the user's own status to restore ("wire|backOn"). */
        val calendarRestore = stringPreferencesKey("calendar_restore")
        /** The owner picked a "Right now I'm..." status themselves at least once (the setup saves the default without asking). */
        val availabilityChosen = booleanPreferencesKey("availability_chosen")
    }

    /** True once the guided setup was finished; until then the Call assistant page shows the setup. */
    val setupDone: Flow<Boolean> = store.data.map { it[K.setupDone] ?: false }
    suspend fun setSetupDone(done: Boolean) = store.edit { it[K.setupDone] = done }

    /** Free numbers to choose from (null = the server can't offer any yet). */
    suspend fun availableNumbers(): List<String>? = withContext(Dispatchers.IO) { AssistantClient.numbers(token()) }

    /** Reserves [number] on the server, then remembers it. False if the server refused. */
    suspend fun claimNumber(number: String): Boolean = withContext(Dispatchers.IO) {
        AssistantClient.claimNumber(token(), number).also { ok -> if (ok) setNumber(number) }
    }

    private val store get() = context.assistantStore

    val settings: Flow<AssistantSettings> = store.data.map { p ->
        AssistantSettings(
            p[K.enabled] ?: false, p[K.number].orEmpty(), p[K.confirmed].orEmpty(),
            p[K.waiting] ?: false, p[K.firstTime] ?: false, p[K.unknown] ?: false, p[K.assistantNumber] ?: false, p[K.autoSave] ?: false,
            AssistantProfile(p[K.ownerName].orEmpty(), p[K.businessName].orEmpty(), p[K.ownerNote].orEmpty(), AssistantVoice.from(p[K.voice]),
                Availability.from(p[K.availability]), p[K.backOn].orEmpty(), p[K.shareable].orEmpty(), p[K.myNumber].orEmpty(),
                p[K.businessMode] ?: false, p[K.faq].orEmpty(), p[K.bookingOn] ?: false, p[K.bookingInfo].orEmpty()),
            p[K.transferUrgent] ?: true, p[K.transferVip] ?: true, p[K.vip].orEmpty(), p[K.spam].orEmpty(),
            p[K.followCalendar] ?: false,
        )
    }

    /** Saves the user's details on the phone, then tells the server (best effort; 404 is ignored). False if the name is missing. */
    suspend fun saveProfile(profile: AssistantProfile, statusChosen: Boolean = false): Boolean {
        if (!profile.isValid) return false
        val p = profile.cleaned()
        store.edit {
            if (statusChosen) it[K.availabilityChosen] = true
            it[K.ownerName] = p.ownerName; it[K.businessName] = p.businessName
            it[K.ownerNote] = p.ownerNote; it[K.voice] = p.voice.wire
            it[K.availability] = p.availability.wire; it[K.backOn] = p.backOn; it[K.shareable] = p.shareableInfo
            it[K.myNumber] = p.myNumber
            it[K.businessMode] = p.businessMode; it[K.faq] = p.faq; it[K.bookingOn] = p.bookingOn; it[K.bookingInfo] = p.bookingInfo
        }
        withContext(Dispatchers.IO) { AssistantClient.putProfile(token(), p.toJson()) }
        return true
    }

    /**
     * For the smart replies on the incoming screen: the "Right now I'm..." status as it is now, including one the
     * phone put on by itself (driving, busy, sleeping), which the 30-minute check takes off again. Read from the
     * phone, so it also works while the assistant is off. Calendar titles are never read.
     */
    override suspend fun replyStatus(): com.gitdailer.data.local.replies.ReplyStatus {
        val p = store.data.first()
        return replyStatusFor(p[K.availability], p[K.availabilityChosen] ?: false)
    }

    fun hasCalendarPermission() = calendar.hasPermission()

    suspend fun setFollowCalendar(on: Boolean) {
        store.edit { it[K.followCalendar] = on }
        applyCalendar()
    }

    /**
     * Puts an automatic status on and the user's own status back afterwards: "Driving" (car mode or car
     * Bluetooth), "On leave, back on Monday" (Daysie leave / holiday / travel, with Follow my calendar),
     * "Busy right now, back after 3:30 PM" (calendar) or "Sleeping" (sleep hours / night-time Do Not
     * Disturb), each only if switched on. Runs when the assistant page opens, with the 30-minute sync, when a
     * Bluetooth device connects and when Daysie says its status changed (the app's DaysieSync). The name is kept from 1.2 (calendar only).
     */
    suspend fun applyCalendar(now: Long = System.currentTimeMillis()) {
        val s = settings.first()
        val restore = store.data.first()[K.calendarRestore]
        val smart = runCatching { appSettings.smartNow() }.getOrDefault(com.gitdailer.core.model.SmartSettings())
        val until = if (s.followCalendar && s.enabled && calendar.hasPermission()) {
            val blocks = withContext(Dispatchers.IO) { calendar.around(now) }
                .map { CalendarStatus.Block(it.startsAt.toInstant().toEpochMilli(), it.endsAt.toInstant().toEpochMilli(), it.allDay) }
            CalendarStatus.busyUntil(blocks, now)
        } else null
        val signals = AutoSignals(context)
        val minute = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).let { it.hour * 60 + it.minute }
        val driving = s.enabled && smart.autoDriving && signals.driving()
        val sleeping = s.enabled && smart.autoSleeping && AutoStatus.sleeping(minute, smart.sleepStart, smart.sleepEnd, signals.dndOn())
        // Daysie (if installed and genuine): leave / holiday / travel today → "On leave, back on Monday". Under the
        // same "Follow my calendar" switch; state and dates only, never titles. No Daysie = no change.
        val away = if (s.followCalendar && s.enabled) {
            val status = withContext(Dispatchers.IO) { runCatching { daysie.status() }.getOrNull() }
            AutoStatus.away(status, java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        } else null
        val pick = AutoStatus.pick(driving, until, sleeping, smart.sleepEnd, now, away = away)
        val p = s.profile
        if (!p.isValid) return
        // "wire|backOn|autoWire": the user's own status, then the status the phone put on (1.2 stored only the first two = meeting).
        val autoSet = restore?.split('|')?.getOrNull(2)?.let(Availability::from) ?: Availability.IN_MEETING
        if (pick != null) {
            if (p.availability == pick.availability && p.backOn == pick.backOn) return
            // The user picked a status themselves while no automatic one was on: theirs is restored later.
            if (restore == null) store.edit { it[K.calendarRestore] = p.availability.wire + "|" + p.backOn + "|" + pick.availability.wire }
            else store.edit { it[K.calendarRestore] = restore.split('|').take(2).joinToString("|") + "|" + pick.availability.wire }
            saveProfile(p.copy(availability = pick.availability, backOn = pick.backOn))
        } else if (restore != null) {
            store.edit { it.remove(K.calendarRestore) }
            // Only undo what the phone set; if the user changed the status since, keep theirs.
            if (p.availability == autoSet) {
                val parts = restore.split('|')
                saveProfile(p.copy(availability = Availability.from(parts.getOrNull(0)), backOn = parts.getOrNull(1).orEmpty()))
            }
        }
    }

    /** Marks every conditional forward on [simKey] as on or off after the user confirms the operator's replies. */
    suspend fun setAllConfirmed(simKey: String, on: Boolean) = store.edit { p ->
        val keys = ForwardType.entries.map { "$simKey|${it.name}" }
        p[K.confirmed] = if (on) p[K.confirmed].orEmpty() + keys else p[K.confirmed].orEmpty() - keys.toSet()
    }

    /** For call screening. All off unless the user turned the feature and a switch on. */
    override suspend fun switchesNow(): RoutingSwitches = settings.first().let {
        RoutingSwitches(it.enabled, it.routeWaiting, it.routeFirstTime, it.routeUnknown, it.busySims())
    }

    private val _config = MutableStateFlow<AssistantConfig?>(null)
    /** What the server says about this user's assistant (number, status, minutes). Null = not known. */
    val config: StateFlow<AssistantConfig?> = _config.asStateFlow()

    suspend fun loadConfig(): AssistantConfig? = withContext(Dispatchers.IO) {
        AssistantClient.config(token())?.also { c ->
            _config.value = c
            c.number?.let { n -> store.edit { it[K.number] = n } }
        }
    }

    private suspend fun token(): String? = runCatching { accounts.idToken() }.getOrNull()

    enum class Route { WAITING, FIRST_TIME, UNKNOWN, ASSISTANT_NUMBER }

    suspend fun setRoute(route: Route, on: Boolean) {
        store.edit {
            it[when (route) { Route.WAITING -> K.waiting; Route.FIRST_TIME -> K.firstTime; Route.UNKNOWN -> K.unknown; Route.ASSISTANT_NUMBER -> K.assistantNumber }] = on
        }
        pushSettings()
    }

    suspend fun setAutoSave(on: Boolean) = store.edit { it[K.autoSave] = on }

    /** "Put urgent calls through to me" / "Put VIP calls through to me". */
    suspend fun setTransfer(urgent: Boolean? = null, vip: Boolean? = null) {
        store.edit { p -> urgent?.let { p[K.transferUrgent] = it }; vip?.let { p[K.transferVip] = it } }
        pushSettings()
    }

    /** VIP: always put through to the user. Removes the number from spam. */
    suspend fun markVip(number: String, on: Boolean) {
        val n = AssistantCodes.normalise(number) ?: return
        store.edit { p ->
            p[K.vip] = if (on) p[K.vip].orEmpty() + n else p[K.vip].orEmpty() - n
            if (on) p[K.spam] = p[K.spam].orEmpty() - n
        }
        pushLists()
    }

    /** Spam: blocked on the phone (declined automatically next time) and refused politely by the assistant. */
    suspend fun markSpam(number: String) {
        val n = AssistantCodes.normalise(number) ?: return
        store.edit { p -> p[K.spam] = p[K.spam].orEmpty() + n; p[K.vip] = p[K.vip].orEmpty() - n }
        runCatching { blocked.block(n) }
        pushLists()
    }

    /** Real: not spam after all. Unblocks it if it was blocked from here. */
    suspend fun markReal(number: String) {
        val n = AssistantCodes.normalise(number) ?: return
        val wasSpam = settings.first().spam.contains(n)
        store.edit { p -> p[K.spam] = p[K.spam].orEmpty() - n }
        if (wasSpam) runCatching { blocked.unblock(n) }
        pushLists()
    }

    private suspend fun pushLists() = withContext(Dispatchers.IO) {
        val s = settings.first()
        AssistantClient.putLists(token(), org.json.JSONObject()
            .put("vip", org.json.JSONArray(s.vip.toList())).put("spam", org.json.JSONArray(s.spam.toList())))
    }

    /** Registers this phone for instant note notifications (best effort). */
    suspend fun registerPushToken(fcm: String) = withContext(Dispatchers.IO) { AssistantClient.putFcmToken(token(), fcm) }

    /**
     * Turns a note's agreed callback into a normal Git Dailer call-back reminder (once per note).
     * "after one hour" / "Monday 11 am" are parsed on the phone; an urgent note with no time reminds in 10 minutes.
     */
    private suspend fun remindFor(m: AssistantMessage) {
        if (m.outbound) return
        val seen = store.data.first()[K.reminded].orEmpty()
        if (m.id in seen) return
        val due = m.callbackTime?.let { com.gitdailer.data.local.notes.NoteExtractor.extract("call back $it", java.time.ZonedDateTime.now())?.dueAt }
            ?: if (m.urgent) System.currentTimeMillis() + 10 * 60_000L else null
        store.edit { it[K.reminded] = (it[K.reminded].orEmpty() + m.id).toList().takeLast(500).toSet() }
        due ?: return
        val note = listOfNotNull(m.summary ?: m.reason, m.followUpAction).joinToString("\n").ifBlank { null }
        runCatching {
            reminders.add(com.gitdailer.core.model.Reminder(kind = com.gitdailer.core.model.ReminderKind.CALLBACK, number = m.caller,
                lookupKey = null, displayName = m.callerName ?: contactName(m.caller), note = note, dueAt = due, createdAt = System.currentTimeMillis()))
        }.onFailure { com.gitdailer.core.common.AppLog.w("assistant reminder", it) }
    }

    /** Best effort: tells the server which callers to expect. 404 is ignored. */
    private suspend fun pushSettings() = withContext(Dispatchers.IO) {
        val s = settings.first()
        AssistantClient.putSettings(token(), org.json.JSONObject()
            .put("waiting", s.routeWaiting).put("first_time", s.routeFirstTime).put("unknown", s.routeUnknown)
            .put("assistant_number", s.routeAssistantNumber)
            .put("transfer_urgent", s.transferUrgent).put("transfer_vip", s.transferVip))
    }

    suspend fun askToCall(req: OutboundRequest): CallResult = withContext(Dispatchers.IO) {
        val t = token()
        val first = AssistantClient.call(t, req.toJson())
        if (first != CallResult.NOT_ACTIVE && first != CallResult.NO_NUMBER) return@withContext first
        // A number typed in by hand was only saved on this phone, so the server has none and refuses every call.
        // Link it (as picking it from the list does) and try once more.
        val c = AssistantClient.config(t)
        val local = store.data.first()[K.number]?.takeIf { it.isNotBlank() }
        if (c?.status != "active" || c.number != null || local == null) return@withContext first
        if (!AssistantClient.claimNumber(t, local)) return@withContext CallResult.NO_NUMBER
        AssistantClient.call(t, req.toJson())
    }

    /** 1.4: calls scheduled on the web page (made by the server). Null when the server can't say (offline, not deployed). */
    suspend fun webScheduled(): List<ScheduledCall>? = withContext(Dispatchers.IO) {
        AssistantClient.scheduled(token())?.let { WebScheduledJson.parse(it) }
    }

    /** Cancels an upcoming web-scheduled call, or removes a finished one from the list. */
    suspend fun cancelWebScheduled(id: String): Boolean = withContext(Dispatchers.IO) {
        AssistantClient.delete(token(), "scheduled/" + java.net.URLEncoder.encode(id, "UTF-8"))
    }

    /** Adds the note's summary as a private note on the caller's contact. False if the number isn't a contact. */
    suspend fun saveToContact(m: AssistantMessage): Boolean = withContext(Dispatchers.IO) {
        val key = runCatching { contacts.lookupNumber(m.caller)?.lookupKey }.getOrNull() ?: return@withContext false
        val text = listOfNotNull(m.summary ?: m.reason, m.reply, m.callbackTime?.let { "Call back: $it" }).joinToString("\n")
            .ifBlank { return@withContext false }
        notes.save(key, context.getString(R.string.assistant_note_prefix) + " " + text)
        store.edit { it[K.saved] = it[K.saved].orEmpty() + m.id }
        true
    }

    /** Messages not opened yet (drives the Recents chip). */
    val unreadCount: Flow<Int> = store.data.map { p -> (p[K.unread].orEmpty() - p[K.hidden].orEmpty()).size }

    private val _messages = MutableStateFlow<MessagesState>(MessagesState.Loading)
    val messages: StateFlow<MessagesState> = _messages.asStateFlow()

    /**
     * True while the hero switch's turn-on / turn-off run is going (turning off dials the operator codes, which takes
     * a while). Kept here, not in the view model, so it also holds when the page is left and opened again.
     */
    val switching = MutableStateFlow(false)

    suspend fun setEnabled(on: Boolean) = store.edit { it[K.enabled] = on; if (!on) it[K.confirmed] = emptySet() }
    suspend fun setNumber(n: String) = store.edit { it[K.number] = n }
    suspend fun setConfirmed(simKey: String, type: ForwardType, on: Boolean) = store.edit { p ->
        val key = "$simKey|${type.name}"
        p[K.confirmed] = if (on) p[K.confirmed].orEmpty() + key else p[K.confirmed].orEmpty() - key
    }

    suspend fun hide(id: String) = store.edit { it[K.hidden] = it[K.hidden].orEmpty() + id }
    suspend fun markAllRead() = store.edit { it[K.unread] = emptySet() }

    /**
     * Fetches from the server. Returns the messages that are new since the last fetch (for notifications)
     * and updates [messages] for the screen. Never throws.
     */
    suspend fun refresh(): List<AssistantMessage> = withContext(Dispatchers.IO) {
        val result = AssistantClient.fetch(token(), since = null)
        val prefs: Preferences = store.data.first()
        when (result) {
            FetchResult.NotSetUp -> { _messages.value = MessagesState.NotSetUp; emptyList() }
            FetchResult.SignInNeeded -> { _messages.value = MessagesState.SignInNeeded; emptyList() }
            is FetchResult.Ok -> {
                val hidden = prefs[K.hidden].orEmpty()
                val list = result.messages.filter { it.id !in hidden }.map { m -> m.copy(callerName = m.callerName ?: contactName(m.caller)) }
                _messages.value = MessagesState.Shown(list)
                runCatching { callerCacheFile().writeText(CallerCache.encode(list)) }
                val lastSeen = prefs[K.lastSeenId]
                // The server lists newest first; everything before the last one we saw is new.
                // Worked out on the server's full list: a hidden (deleted) note still marks where "new" ends.
                val freshIds = NewNotes.freshIds(result.messages.map { it.id }, lastSeen, hidden)
                val fresh = list.filter { it.id in freshIds }
                store.edit { p ->
                    result.messages.firstOrNull()?.let { p[K.lastSeenId] = it.id }
                    p[K.unread] = (p[K.unread].orEmpty() + fresh.map { it.id }) - hidden
                }
                fresh.forEach { remindFor(it) }
                // 1.4: a scheduled call's note brings its reply to the scheduled calls list.
                runCatching { scheduled.get().matchNotes(list) }.onFailure { com.gitdailer.core.common.AppLog.w("scheduled notes", it) }
                if (prefs[K.autoSave] == true) {
                    val saved = prefs[K.saved].orEmpty()
                    fresh.filter { it.id !in saved }.forEach { saveToContact(it) }
                }
                fresh
            }
        }
    }

    /** The phone's own contact name for [number], if it has one. */
    fun contactName(number: String): String? = runCatching {
        val uri = android.net.Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, android.net.Uri.encode(number))
        context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun callerCacheFile() = java.io.File(context.noBackupFilesDir, "assistant_callers.json")

    /** The assistant's last call with [number]: from the messages on screen, else from the copy kept on the phone. */
    override suspend fun callerContext(number: String): com.gitdailer.core.common.CallerContext? = withContext(Dispatchers.IO) {
        (_messages.value as? MessagesState.Shown)?.let { CallerCache.find(it.messages, number) }
            ?: runCatching { callerCacheFile().takeIf { it.exists() }?.readText()?.let { CallerCache.decodeFind(it, number) } }.getOrNull()
    }

    fun dropFromScreen(id: String) {
        val s = _messages.value
        if (s is MessagesState.Shown) _messages.value = MessagesState.Shown(s.messages.filter { it.id != id })
    }
}

/** "Ask my assistant to call": what the owner wants said. One number, one call; never bulk. */
data class OutboundRequest(
    val to: String,
    val contactName: String?,
    val purpose: Purpose,
    val message: String,
    val replyNeeded: Boolean,
    val hindi: Boolean,
    /** The purpose's own fields (e.g. minutes, when, to) from [PurposeForm]; empty for a plain message. */
    val details: Map<String, String> = emptyMap(),
) {
    enum class Purpose(val wire: String) {
        DELIVER_MESSAGE("deliver_message"), ASK_QUESTION("ask_question"), CONFIRM_APPOINTMENT("confirm_appointment"),
        RESCHEDULE("reschedule"), RUNNING_LATE("running_late"), CUSTOM("custom"),
    }

    fun toJson(): org.json.JSONObject = org.json.JSONObject()
        .put("to", to).put("contact_name", contactName ?: org.json.JSONObject.NULL).put("purpose", purpose.wire)
        .put("message", message).put("reply_needed", replyNeeded).put("language", if (hindi) "hi" else "en")
        .put("details", org.json.JSONObject(details as Map<*, *>))
}

@dagger.Module
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
abstract class AssistantModule {
    @dagger.Binds abstract fun routing(repo: AssistantRepository): AssistantRoutingSource
    @dagger.Binds abstract fun callerContext(repo: AssistantRepository): com.gitdailer.core.common.CallerContextSource
    @dagger.Binds abstract fun replyStatus(repo: AssistantRepository): com.gitdailer.data.local.replies.ReplyStatusSource
}
