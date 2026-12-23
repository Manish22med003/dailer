package com.gitdailer.feature.calls.stats

import android.content.Context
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
import com.gitdailer.data.calllog.stats.HistoryAnswer
import com.gitdailer.data.calllog.stats.HistoryQueryParser
import com.gitdailer.data.calllog.stats.HistoryQueryRunner
import com.gitdailer.core.ai.OnDeviceAi
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.sim.CallSource
import com.gitdailer.data.sim.CallSourceResolver
import com.gitdailer.data.sim.SimRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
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
    val ask: AskState = AskState(),
    /** "Your year in calls": this year from December, last year in January–November. */
    val wrapped: com.gitdailer.data.calllog.stats.Wrapped? = null,
    /** One sentence about the year from the on-device model (null without AI). */
    val wrappedAi: String? = null,
)

data class AskState(
    val question: String = "",
    val busy: Boolean = false,
    val answer: HistoryAnswer? = null,
    /** True when the on-device model interpreted the question. */
    val usedAi: Boolean = false,
    val notUnderstood: Boolean = false,
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    @DefaultDispatcher private val default: CoroutineDispatcher,
    private val archive: CallArchiveRepository,
    private val callLog: CallLogRepository,
    private val contactsRepo: ContactsRepository,
    private val numbers: PhoneNumbers,
    private val sims: SimRepository,
    private val sources: CallSourceResolver,
    private val ai: OnDeviceAi,
    private val heads: com.gitdailer.core.ai.heads.HeadsModel,
) : ViewModel() {
    private val _state = MutableStateFlow(StatsUiState(firstDayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek))
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    private var calls: List<StatCall> = emptyList()
    private var askJob: Job? = null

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
                val today = java.time.LocalDate.now()
                val wrapYear = if (today.monthValue == 12) today.year else today.year - 1
                val wrapped = com.gitdailer.data.calllog.stats.CallsWrapped.build(calls, wrapYear)
                    ?: com.gitdailer.data.calllog.stats.CallsWrapped.build(calls, today.year)
                _state.update { s -> s.copy(hasPermission = true, coverageSince = entries.minOfOrNull { it.date }, contacts = byKey, wrapped = wrapped) }
                if (wrapped != null && _state.value.wrappedAi == null) viewModelScope.launch(default) {
                    if (!runCatching { ai.refresh().active != null }.getOrDefault(false)) return@launch
                    val line = com.gitdailer.data.calllog.stats.AiSummaries.clean(
                        ai.complete(com.gitdailer.data.calllog.stats.AiSummaries.wrappedPrompt(wrapped), timeoutMs = 20_000), max = 200,
                    )
                    if (line != null) _state.update { it.copy(wrappedAi = line) }
                }
            }
            recompute()
        }
    }

    fun setPeriod(p: StatsPeriod) { _state.update { it.copy(period = p, offset = 0) }; recompute() }
    fun step(delta: Int) { _state.update { it.copy(offset = (it.offset + delta).coerceAtMost(0)) }; recompute() }
    fun setMetric(m: StatsMetric) = _state.update { it.copy(metric = m) }

    fun setQuestion(q: String) = _state.update { it.copy(ask = it.ask.copy(question = q)) }

    /** Answers a natural-language question with the rule parser, refined by the on-device model when available. */
    fun ask(question: String = _state.value.ask.question) {
        val text = question.trim()
        // Only the newest question may answer: an older, slower one must not overwrite it.
        askJob?.cancel()
        if (text.isEmpty()) { _state.update { it.copy(ask = AskState()) }; return }
        _state.update { it.copy(ask = it.ask.copy(question = text, busy = true, notUnderstood = false)) }
        askJob = viewModelScope.launch(default) {
            val names = calls.asSequence().filter { it.key.isNotEmpty() }.map { it.label }.distinct().toList()
            var query = HistoryQueryParser.parse(text, names)
            var usedAi = false
            // Rules first; then Git Dailer's own model, only above its calibrated threshold; then a generative engine.
            if (!query.confident && ai.status.value.enabled) {
                heads.ask(text, names)?.takeIf { it.confident }?.result?.query?.toHistoryQuery()?.let { query = it; usedAi = true }
            }
            if (!query.confident && !usedAi) {
                ai.complete(HistoryQueryParser.aiPrompt(text), timeoutMs = 6_000)
                    ?.let { HistoryQueryParser.fromAiJson(it, names) }
                    ?.let { query = it; usedAi = true }
            }
            val answer = if (query.confident || usedAi) {
                HistoryQueryRunner.run(query, calls, System.currentTimeMillis(), ZoneId.systemDefault())
            } else null
            ensureActive()
            _state.update { it.copy(ask = it.ask.copy(busy = false, answer = answer, usedAi = usedAi, notUnderstood = answer == null)) }
        }
    }

    fun clearAsk() { askJob?.cancel(); _state.update { it.copy(ask = AskState()) } }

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
        val label = if (isPrivate) com.gitdailer.core.ui.Formatters.privateLabel(context, presentation) else byKey[digitsKey(normalizedNumber ?: number)]?.displayName
            ?: cachedName?.takeIf { it.isNotBlank() }
            ?: numbers.format(number, region)
        val source = (sources.sourceOf(phoneAccountComponent, phoneAccountId) as? CallSource.App)?.label
        return StatCall(date, key, label, number, type, durationSeconds, source)
    }

    private fun digitsKey(n: String) = n.filter { it.isDigit() }.let { if (it.length > 9) it.takeLast(9) else it }
}
