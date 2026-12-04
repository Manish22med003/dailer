package com.gitdailer.feature.calls.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.common.di.DefaultDispatcher
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.calllog.CallLogGrouper
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.calllog.stats.CallArchiveRepository
import com.gitdailer.data.calllog.stats.CallStats
import com.gitdailer.data.calllog.stats.CallStatsCalculator
import com.gitdailer.data.calllog.stats.StatCall
import com.gitdailer.data.calllog.stats.StatsPeriod
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.sim.CallSource
import com.gitdailer.data.sim.CallSourceResolver
import com.gitdailer.data.sim.SimRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject

enum class StatsMetric { CALLS, MINUTES }

data class StatsUiState(
    val loading: Boolean = true,
    val hasPermission: Boolean = true,
    val period: StatsPeriod = StatsPeriod.WEEK,
    val offset: Int = 0,
    val metric: StatsMetric = StatsMetric.CALLS,
    val stats: CallStats? = null,
    /** Earliest call the app knows about; statistics before this date are incomplete. */
    val coverageSince: Long? = null,
    val firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    /** Contact photos/lookup keys for the top lists, by person key. */
    val contacts: Map<String, ContactSummary> = emptyMap(),
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    @DefaultDispatcher private val default: CoroutineDispatcher,
    private val archive: CallArchiveRepository,
    private val callLog: CallLogRepository,
    private val contactsRepo: ContactsRepository,
    private val numbers: PhoneNumbers,
    private val sims: SimRepository,
    private val sources: CallSourceResolver,
) : ViewModel() {
    private val _state = MutableStateFlow(StatsUiState(firstDayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek))
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    private var calls: List<StatCall> = emptyList()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            if (!callLog.hasReadPermission()) { _state.update { it.copy(loading = false, hasPermission = false) }; return@launch }
            archive.sync()
            val entries = archive.since(0)
            val contactList = runCatching { contactsRepo.contacts.first() }.getOrDefault(emptyList())
            val region = sims.regionIso(null)
            withContext(default) {
                val byKey = HashMap<String, ContactSummary>()
                contactList.forEach { c -> c.phones.forEach { p -> byKey.putIfAbsent(digitsKey(p.normalizedNumber ?: p.number), c) } }
                calls = entries.map { it.toStat(byKey, region) }
                _state.update { s -> s.copy(hasPermission = true, coverageSince = entries.minOfOrNull { it.date }, contacts = byKey) }
            }
            recompute()
        }
    }

    fun setPeriod(p: StatsPeriod) { _state.update { it.copy(period = p, offset = 0) }; recompute() }
    fun step(delta: Int) { _state.update { it.copy(offset = (it.offset + delta).coerceAtMost(0)) }; recompute() }
    fun setMetric(m: StatsMetric) = _state.update { it.copy(metric = m) }

    fun clearHistory() {
        viewModelScope.launch {
            archive.clear()
            refresh()
        }
    }

    private fun recompute() {
        viewModelScope.launch(default) {
            val s = _state.value
            val stats = CallStatsCalculator.compute(calls, s.period, s.offset, System.currentTimeMillis(), ZoneId.systemDefault(), s.firstDayOfWeek)
            _state.update { it.copy(loading = false, stats = stats) }
        }
    }

    private fun CallLogEntry.toStat(byKey: Map<String, ContactSummary>, region: String): StatCall {
        val key = if (isPrivate) "" else CallLogGrouper.defaultKey(this)
        val label = byKey[digitsKey(normalizedNumber ?: number)]?.displayName
            ?: cachedName?.takeIf { it.isNotBlank() }
            ?: numbers.format(number, region)
        val source = (sources.sourceOf(phoneAccountComponent, phoneAccountId) as? CallSource.App)?.label
        return StatCall(date, key, label, number, type, durationSeconds, source)
    }

    private fun digitsKey(n: String) = n.filter { it.isDigit() }.let { if (it.length > 9) it.takeLast(9) else it }
}
