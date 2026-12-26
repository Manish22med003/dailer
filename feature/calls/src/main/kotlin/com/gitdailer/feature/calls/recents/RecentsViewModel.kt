package com.gitdailer.feature.calls.recents

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.common.di.DefaultDispatcher
import com.gitdailer.core.model.CallGroup
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.core.model.SimAccount
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.core.ui.Formatters
import com.gitdailer.feature.calls.R
import com.gitdailer.data.blocking.BlockedNumbersRepository
import com.gitdailer.data.calllog.CallLogGrouper
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.RulesRepository
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.data.sim.SimRepository
import com.gitdailer.telecom.CallNotifications
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

data class RecentRow(
    val key: String,
    val ids: List<Long>,
    val title: String,
    val number: String,
    val isPrivate: Boolean,
    val type: CallType,
    val count: Int,
    val subtitle: String,
    val time: String,
    val sim: SimAccount?,
    val contact: ContactSummary?,
    val colorKey: String,
    val isVideo: Boolean,
    val date: Long,
    /** Name of the calling app ("WhatsApp") when the call didn't go through a SIM. */
    val appLabel: String? = null,
    /** Talk time across the group, for searches like "longer than 10 min". */
    val talkSeconds: Long = 0,
    /** Set for a WhatsApp / Teams / Meet / Signal / Telegram call seen in that app's notification. */
    val appPackage: String? = null,
    val appCallId: Long = 0,
    val appNotificationKey: String? = null,
) {
    val isOtherApp: Boolean get() = appPackage != null
}

sealed interface RecentFilter {
    data object All : RecentFilter
    data object Missed : RecentFilter
    /** Numbers that aren't saved contacts (private numbers included): the calls you most often need to sort out. */
    data object Unknown : RecentFilter
    data class Sim(val key: String) : RecentFilter
}

data class RecentsUiState(
    val loading: Boolean = true,
    val hasPermission: Boolean = true,
    val rows: List<RecentRow> = emptyList(),
    val callBack: List<RecentRow> = emptyList(),
    val sims: List<SimAccount> = emptyList(),
    val filter: RecentFilter = RecentFilter.All,
    val query: String = "",
    val canShowMore: Boolean = false,
    val canBlock: Boolean = false,
    val blockedNumbers: Set<String> = emptySet(),
    /** Saved contacts show their number under the name too (Settings, or the Recents menu). */
    val showNumbers: Boolean = false,
)

/** A saved contact's second line: "Mobile", or "98765 43210 · Mobile" when numbers are shown. */
internal fun contactSubtitle(label: String, number: String, showNumber: Boolean): String =
    if (showNumber && number.isNotBlank()) "$number · $label" else label

@HiltViewModel
class RecentsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    @DefaultDispatcher private val default: CoroutineDispatcher,
    private val callLog: CallLogRepository,
    private val contacts: ContactsRepository,
    private val sims: SimRepository,
    private val settings: SettingsRepository,
    private val blocked: BlockedNumbersRepository,
    private val rules: RulesRepository,
    private val numbers: PhoneNumbers,
    private val notifications: CallNotifications,
    private val sources: com.gitdailer.data.sim.CallSourceResolver,
    private val appCalls: com.gitdailer.data.local.AppCallsRepository,
    private val daysie: com.gitdailer.data.local.DaysieReader,
    @com.gitdailer.core.common.di.IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val limit = MutableStateFlow(CallLogRepository.DEFAULT_LIMIT)
    private val filter = MutableStateFlow<RecentFilter>(RecentFilter.All)
    private val query = MutableStateFlow("")
    private val permission = MutableStateFlow(callLog.hasReadPermission())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val entries = combine(limit, permission) { l, _ -> l }.flatMapLatest { callLog.recent(it) }

    private val blockedKeys = blocked.blocked

    val state: StateFlow<RecentsUiState> = combine(
        combine(entries, contacts.contacts, appCalls.observe(System.currentTimeMillis() - com.gitdailer.data.local.AppCallsRepository.KEEP_MS)) { e, c, a -> Triple(e, c, a) },
        sims.accounts,
        combine(filter, query) { f, q -> f to q },
        settings.behaviour,
        blockedKeys,
    ) { (log, contactList, otherApps), accounts, (f, q), behaviour, blockedList ->
        val region = sims.regionIso(null)
        val byKey = HashMap<String, ContactSummary>()
        contactList.forEach { c -> c.phones.forEach { p -> byKey.putIfAbsent(key(p.normalizedNumber ?: p.number), c) } }
        val groups = if (behaviour.groupCallLog) CallLogGrouper.group(log, ZoneId.systemDefault()) else log.map { CallGroup(listOf(it)) }
        val multiSim = accounts.size > 1
        val phoneRows = groups.map { g -> row(g, byKey, accounts, multiSim, region, behaviour.recentsShowNumbers) }
        // Calls from other apps join the list by time (only those not switched off, and within the loaded window).
        val oldest = if (log.size >= limit.value) log.minOfOrNull { it.date } ?: 0L else 0L
        val byName = contactList.associateBy { it.displayName.lowercase() }
        val appRows = if (!behaviour.appCalls) emptyList() else otherApps
            .filter { it.app !in behaviour.appCallsOff && it.at >= oldest }
            .map { a -> appRow(a, byName[a.title.lowercase()]) }
        val all = (phoneRows + appRows).sortedByDescending { it.date }
        val filtered = all.filter { r ->
            when (f) {
                RecentFilter.All -> true
                RecentFilter.Missed -> r.type == CallType.MISSED
                RecentFilter.Unknown -> r.contact == null && r.appLabel == null
                is RecentFilter.Sim -> r.sim?.key == f.key
            }
        }.let { rows ->
            val smart = com.gitdailer.data.calllog.stats.RecentsSearch.parse(q, System.currentTimeMillis())
            if (smart != null) rows.filter { r -> smart.matches(r.title, r.number, r.type, r.date, r.talkSeconds, r.contact != null) }
            else rows.filter { r -> q.isBlank() || r.title.contains(q, ignoreCase = true) || com.gitdailer.core.common.NameMatch.matches(r.title, q) || r.number.filter(Char::isDigit).contains(q.filter(Char::isDigit).ifEmpty { "\u0000" }) }
        }
        RecentsUiState(
            loading = false,
            hasPermission = callLog.hasReadPermission(),
            rows = filtered,
            callBack = callBackCandidates(all),
            sims = if (multiSim) accounts else emptyList(),
            filter = f,
            query = q,
            canShowMore = log.size >= limit.value,
            canBlock = blocked.canBlock(),
            blockedNumbers = blockedList.map { key(it.e164 ?: it.number) }.toSet(),
            showNumbers = behaviour.recentsShowNumbers,
        )
    }.flowOn(default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecentsUiState())

    /** Missed calls from the last 24 h that were not returned or answered afterwards (max 3). */
    private fun callBackCandidates(rows: List<RecentRow>): List<RecentRow> {
        val seen = HashSet<String>()
        val result = ArrayList<RecentRow>()
        val cutoff = System.currentTimeMillis() - 86_400_000L
        for (r in rows) {
            if (r.isPrivate || r.isOtherApp) continue
            val k = key(r.number)
            if (!seen.add(k)) continue // a newer row for this number exists → only the newest counts
            if (r.type == CallType.MISSED && r.date > cutoff) result += r
            if (result.size == 3) break
        }
        return result
    }

    private fun row(g: CallGroup, byKey: Map<String, ContactSummary>, accounts: List<SimAccount>, multiSim: Boolean, region: String, showNumbers: Boolean): RecentRow {
        val e = g.latest
        val contact = if (e.isPrivate) null else byKey[key(e.normalizedNumber ?: e.number)]
        val title = Formatters.entryTitle(context, e, contact?.displayName) { numbers.format(it, region) }
        val label = contact?.phones?.firstOrNull { numbers.isSameNumber(it.number, e.number, region) }?.let { p ->
            android.provider.ContactsContract.CommonDataKinds.Phone.getTypeLabel(context.resources, p.type, p.label).toString()
        }
        val subtitle = when {
            e.isPrivate -> Formatters.typeLabel(context, e.type)
            label != null -> contactSubtitle(label, numbers.format(e.number, region), showNumbers)
            contact == null && com.gitdailer.core.phonenumber.IndiaCallerSeries.classify(e.number) != null ->
                context.getString(
                    if (com.gitdailer.core.phonenumber.IndiaCallerSeries.classify(e.number) == com.gitdailer.core.phonenumber.IndiaCallerSeries.Kind.TELEMARKETING) R.string.series_telemarketing_short
                    else R.string.series_service_short,
                )
            contact == null -> e.geocodedLocation?.takeIf { it.isNotBlank() } ?: numbers.describeLocation(e.number, region) ?: Formatters.typeLabel(context, e.type)
            else -> contactSubtitle(Formatters.typeLabel(context, e.type), numbers.format(e.number, region), showNumbers)
        }
        val sim = if (multiSim) accounts.firstOrNull { it.key == e.simKey } else null
        return RecentRow(
            key = "g" + e.id, ids = g.ids, title = title, number = e.number, isPrivate = e.isPrivate,
            type = e.type, count = g.count, subtitle = subtitle, time = Formatters.relativeDay(context, e.date),
            sim = sim, contact = contact, colorKey = contact?.lookupKey ?: e.number, isVideo = e.isVideo, date = e.date,
            talkSeconds = g.entries.sumOf { it.durationSeconds },
            appLabel = if (sim == null) (sources.sourceOf(e.phoneAccountComponent, e.phoneAccountId) as? com.gitdailer.data.sim.CallSource.App)?.label else null,
        )
    }

    private fun appRow(a: com.gitdailer.core.model.AppCall, contact: ContactSummary?): RecentRow {
        val label = com.gitdailer.core.ui.AppCalls.label(context, a.app) ?: com.gitdailer.data.local.AppCallDetector.APPS[a.app] ?: a.app
        val type = when { a.missed -> CallType.MISSED; a.outgoing -> CallType.OUTGOING; else -> CallType.INCOMING }
        return RecentRow(
            key = "a" + a.id, ids = emptyList(), title = contact?.displayName ?: a.title, number = "", isPrivate = false,
            type = type, count = 1, subtitle = Formatters.typeLabel(context, type), time = Formatters.relativeDay(context, a.at),
            sim = null, contact = contact, colorKey = contact?.lookupKey ?: a.title, isVideo = false, date = a.at,
            appLabel = label, appPackage = a.app, appCallId = a.id, appNotificationKey = a.notificationKey,
        )
    }

    /** Opens the other app (its chat when the notification link is still alive). */
    fun openOtherApp(r: RecentRow): Boolean = r.appPackage?.let { com.gitdailer.data.local.AppCallLinks.open(context, it, r.appNotificationKey) } ?: false

    /** Tap: call back in that app (saved contact's call row), else open its chat/app. */
    fun callBackOtherApp(r: RecentRow): com.gitdailer.data.local.AppCallLinks.CallBack =
        r.appPackage?.let { com.gitdailer.data.local.AppCallLinks.callBack(context, it, r.contact?.lookupKey, r.title, r.appNotificationKey) }
            ?: com.gitdailer.data.local.AppCallLinks.CallBack.FAILED

    fun removeOtherApp(r: RecentRow) { viewModelScope.launch { appCalls.delete(r.appCallId) } }

    fun onVisible() {
        permission.value = callLog.hasReadPermission()
        loadOccasion()
        notifications.cancelMissed()
        viewModelScope.launch {
            callLog.markMissedRead()
            // Permitted for the default dialer (no MODIFY_PHONE_STATE needed); throws SecurityException otherwise.
            @android.annotation.SuppressLint("MissingPermission")
            val cancelled = runCatching { context.getSystemService(android.telecom.TelecomManager::class.java)?.cancelMissedCallsNotification() }
            cancelled.exceptionOrNull()?.let { com.gitdailer.core.common.AppLog.w("cancelMissedCallsNotification", it) }
        }
    }

    /** Birthdays today and in the next 7 days, nearest first (shown as a card at the top of Recents). */
    data class UpcomingBirthday(val name: String, val lookupKey: String, val inDays: Int, val number: String?)
    private val _birthdays = MutableStateFlow<List<UpcomingBirthday>>(emptyList())
    val birthdays: StateFlow<List<UpcomingBirthday>> = _birthdays

    fun loadBirthdays() = viewModelScope.launch(default) {
        _birthdays.value = runCatching {
            val all = contacts.contacts.first()
            val today = java.time.LocalDate.now()
            (0..7).flatMap { d ->
                val day = today.plusDays(d.toLong())
                contacts.birthdaysOn(day.monthValue, day.dayOfMonth).map { b ->
                    val c = all.firstOrNull { it.lookupKey == b.lookupKey }
                    UpcomingBirthday(b.name, b.lookupKey, d, c?.primaryPhone?.number)
                }
            }.distinctBy { it.lookupKey }.take(3)
        }.getOrDefault(emptyList())
        loadOccasion()
    }

    /**
     * Daysie (the GIANT ROCK calendar, if installed and genuine) says someone has a birthday or anniversary today or
     * tomorrow, and exactly one phone contact has that name: one row under the birthday card whose tap calls them.
     * No Daysie, no such contact or no number: null, nothing is shown. Read again each time Recents is shown.
     * PRIVACY: held in memory for this screen only; never stored, logged or sent.
     */
    private val _occasion = MutableStateFlow<com.gitdailer.data.local.DaysieContract.Suggestion?>(null)
    val occasion: StateFlow<com.gitdailer.data.local.DaysieContract.Suggestion?> = _occasion

    fun loadOccasion() = viewModelScope.launch(io) {
        _occasion.value = runCatching {
            val occasions = daysie.occasions(days = 2)
            if (occasions.isEmpty()) return@runCatching null
            val callable = contacts.contacts.first().mapNotNull { c ->
                c.primaryPhone?.number?.let { com.gitdailer.data.local.DaysieContract.Callable(c.displayName, it, c.lookupKey) }
            }
            com.gitdailer.data.local.DaysieContract.suggestion(occasions, callable, java.time.LocalDate.now(), _birthdays.value.map { it.lookupKey }.toSet())
        }.getOrNull()
    }

    fun refreshPermission() { permission.value = callLog.hasReadPermission() }
    fun setFilter(f: RecentFilter) { filter.value = f }
    fun setShowNumbers(show: Boolean) = viewModelScope.launch { settings.updateBehaviour { it.copy(recentsShowNumbers = show) } }
    /**
     * What the search box shows. Held as Compose state and updated on the main thread right away: feeding
     * the box from [state] (filtered on a background thread) made keyboards lose typed letters.
     */
    val queryText = androidx.compose.runtime.mutableStateOf("")
    fun setQuery(q: String) { queryText.value = q; query.value = q }
    /** For "call Mom" by voice: the contact's main number and lookup key, or null if no name matches. */
    suspend fun findContact(who: String): Pair<String, String>? {
        val all = contacts.contacts.first().filter { it.phones.isNotEmpty() }
        val name = com.gitdailer.data.calllog.stats.VoiceCommand.match(who, all.map { it.displayName }) ?: return null
        val c = all.first { it.displayName == name }
        return (c.phones.firstOrNull { it.isPrimary } ?: c.phones.first()).number to c.lookupKey
    }

    fun showMore() { limit.value += CallLogRepository.DEFAULT_LIMIT }
    fun delete(ids: List<Long>) = viewModelScope.launch { callLog.delete(ids) }
    fun clearAll() = viewModelScope.launch { callLog.deleteAll() }
    fun block(number: String, report: Boolean, done: (Boolean) -> Unit) = viewModelScope.launch {
        if (report) rules.report(number)
        done(blocked.block(number))
    }
    fun unblock(number: String, done: (Boolean) -> Unit) = viewModelScope.launch {
        rules.unreport(number)
        done(blocked.unblock(number))
    }
    /** WhatsApp / Signal / … call and chat actions for a saved contact (read when the menu opens). */
    suspend fun appActions(contactId: Long): List<com.gitdailer.core.model.ThirdPartyAction> =
        runCatching { com.gitdailer.core.ui.AppCalls.sorted(contacts.contactById(contactId)?.thirdPartyActions.orEmpty()) }.getOrDefault(emptyList())

    fun e164(number: String): String? = numbers.toE164(number, sims.regionIso(null))

    fun isBlocked(number: String, s: RecentsUiState) = key(number) in s.blockedNumbers

    private fun key(n: String) = n.filter { it.isDigit() }.takeLast(9)
}
