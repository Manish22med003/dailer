package com.gitdailer.feature.calls.stats

import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.Role
import com.gitdailer.core.model.CallType
import com.gitdailer.data.calllog.stats.HistoryAnswer
import com.gitdailer.data.calllog.stats.QueryIntent
import com.gitdailer.data.calllog.stats.StatCall
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asImageBitmap
import com.gitdailer.core.designsystem.component.PillButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.CollapsingGlassBar
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.EmptyState
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.LargeTitle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SegmentedControl
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.data.calllog.stats.CallStats
import com.gitdailer.data.calllog.stats.StatsPeriod
import com.gitdailer.data.calllog.stats.TopCaller
import com.gitdailer.feature.calls.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun StatsScreen(onBack: () -> Unit, onOpenContact: (String) -> Unit, vm: StatsViewModel = hiltViewModel(), header: (@Composable () -> Unit)? = null) {
    val s by vm.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var confirmClear by remember { mutableStateOf(false) }
    val colors = DialerTheme.colors

    Box(Modifier.fillMaxSize().background(colors.background)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(44.dp)) }
            item { LargeTitle(stringResource(R.string.stats_title)) }
            header?.let { h -> item { h() } }
            if (!s.hasPermission) {
                item { EmptyState(DialerIcons.Dashboard, stringResource(R.string.stats_title), stringResource(R.string.stats_no_permission)) }
                return@LazyColumn
            }
            // The year card became a story bubble (see StoryBubbles); alone, this screen still shows it.
            if (header == null) s.wrapped?.let { w -> item { WrappedCard(w, s.wrappedAi) } }
            item { AskCard(s.ask, vm::setQuestion, vm::ask, vm::clearAsk, s, onOpenContact) }
            item {
                val periods = StatsPeriod.entries
                SegmentedControl(
                    listOf(stringResource(R.string.stats_day), stringResource(R.string.stats_week), stringResource(R.string.stats_month), stringResource(R.string.stats_year)),
                    periods.indexOf(s.period), { vm.setPeriod(periods[it]) }, Modifier.padding(top = 4.dp),
                )
            }
            val stats = s.stats ?: return@LazyColumn
            item { PeriodNavigator(stats, s.offset, vm::step) }
            item { SummaryTiles(stats) }
            item {
                SectionHeader(stringResource(R.string.stats_activity)) {
                    SegmentedControl(
                        listOf(stringResource(R.string.stats_calls), stringResource(R.string.stats_minutes)),
                        s.metric.ordinal, { vm.setMetric(StatsMetric.entries[it]) }, Modifier.width(170.dp),
                    )
                }
            }
            item { BarChart(stats, s.metric) }
            if (stats.total == 0) {
                item { Text(stringResource(R.string.stats_empty), style = DialerTheme.typography.callout, color = colors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp)) }
            } else {
                item { SectionHeader(stringResource(R.string.stats_breakdown)) }
                item { Breakdown(stats) }
                if (stats.topByCalls.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.stats_top_calls)) }
                    item { TopList(stats.topByCalls, byTime = false, s, onOpenContact) }
                }
                if (stats.topByTime.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.stats_top_time)) }
                    item { TopList(stats.topByTime, byTime = true, s, onOpenContact) }
                }
            }
            item {
                val since = s.coverageSince
                Text(
                    if (since != null) stringResource(R.string.stats_coverage, DateUtils.formatDateTime(LocalContext.current, since, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR))
                    else stringResource(R.string.stats_coverage_none),
                    style = DialerTheme.typography.footnote, color = colors.textTertiary,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
            item { GroupedSection { SettingsNavRow(stringResource(R.string.stats_clear), { confirmClear = true }, icon = DialerIcons.Delete, destructive = true) } }
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) }
        }
        CollapsingGlassBar(
            title = stringResource(R.string.stats_title), listState = listState,
            navigation = { BareIconButton(DialerIcons.Back, stringResource(R.string.back), onBack) },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.stats_clear)) },
            text = { Text(stringResource(R.string.stats_clear_body)) },
            confirmButton = { TextButton({ confirmClear = false; vm.clearHistory() }) { Text(stringResource(R.string.stats_clear_confirm), color = colors.danger) } },
            dismissButton = { TextButton({ confirmClear = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@Composable
private fun PeriodNavigator(stats: CallStats, offset: Int, step: (Int) -> Unit) {
    val context = LocalContext.current
    val label = when {
        offset == 0 -> stringResource(when (stats.period) { StatsPeriod.DAY -> R.string.stats_today; StatsPeriod.WEEK -> R.string.stats_this_week; StatsPeriod.MONTH -> R.string.stats_this_month; StatsPeriod.YEAR -> R.string.stats_this_year })
        stats.period == StatsPeriod.DAY && offset == -1 -> stringResource(R.string.stats_yesterday)
        else -> {
            val flags = when (stats.period) {
                StatsPeriod.DAY -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL
                StatsPeriod.WEEK -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
                StatsPeriod.MONTH -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_SHOW_YEAR
                StatsPeriod.YEAR -> DateUtils.FORMAT_SHOW_YEAR
            }
            if (stats.period == StatsPeriod.YEAR) Instant.ofEpochMilli(stats.start).atZone(ZoneId.systemDefault()).year.toString()
            else if (stats.period == StatsPeriod.WEEK) DateUtils.formatDateRange(context, stats.start, stats.endExclusive - 1, flags)
            else DateUtils.formatDateTime(context, stats.start, flags)
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        BareIconButton(DialerIcons.Back, stringResource(R.string.stats_previous), { step(-1) })
        Text(label, style = DialerTheme.typography.headline, color = DialerTheme.colors.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            if (offset < 0) BareIconButton(DialerIcons.Chevron, stringResource(R.string.stats_next), { step(1) })
        }
    }
}

@Composable
private fun SummaryTiles(stats: CallStats) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Tile(stats.total.toString(), stringResource(R.string.stats_calls), Modifier.weight(1f), DialerIcons.Call)
        Tile(talkTime(stats.talkSeconds), stringResource(R.string.stats_talk_time), Modifier.weight(1f), DialerIcons.Recents)
        Tile(if (stats.averageSeconds > 0) DateUtils.formatElapsedTime(stats.averageSeconds) else "–", stringResource(R.string.stats_average), Modifier.weight(1f), DialerIcons.Dashboard)
    }
}

@Composable
private fun Tile(value: String, label: String, modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(DialerTheme.colors.surface).padding(horizontal = 12.dp, vertical = 10.dp)) {
        // A picture for each number, for people who would rather not read the label.
        icon?.let { Icon(it, null, tint = DialerTheme.colors.accent, modifier = Modifier.padding(bottom = 4.dp).size(22.dp)) }
        Text(value, style = DialerTheme.typography.title, color = DialerTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = DialerTheme.typography.caption, color = DialerTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BarChart(stats: CallStats, metric: StatsMetric) {
    val colors = DialerTheme.colors
    val values = stats.buckets.map { if (metric == StatsMetric.CALLS) it.calls.toFloat() else it.seconds / 60f }
    val max = values.maxOrNull()?.takeIf { it > 0f } ?: 1f
    val peak = values.indices.maxByOrNull { values[it] }?.takeIf { values[it] > 0f }
    val description = stringResource(R.string.stats_chart_description, stats.total, talkTime(stats.talkSeconds))
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)).background(colors.surface).padding(14.dp)) {
        Text(
            if (metric == StatsMetric.CALLS) stringResource(R.string.stats_peak_calls, max.toInt()) else stringResource(R.string.stats_peak_minutes, max.toInt()),
            style = DialerTheme.typography.caption, color = colors.textTertiary,
        )
        Spacer(Modifier.height(6.dp))
        val accent = colors.accent
        val track = colors.separator
        Canvas(Modifier.fillMaxWidth().height(132.dp).semantics { contentDescription = description }) {
            val n = values.size.coerceAtLeast(1)
            val slot = size.width / n
            val barW = (slot * 0.62f).coerceAtMost(28.dp.toPx())
            val r = CornerRadius(barW / 3f, barW / 3f)
            drawLine(track, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            values.forEachIndexed { i, v ->
                if (v <= 0f) return@forEachIndexed
                val h = (v / max * (size.height - 4.dp.toPx())).coerceAtLeast(3.dp.toPx())
                val x = i * slot + (slot - barW) / 2
                drawRoundRect(if (i == peak) accent else accent.copy(alpha = 0.55f), Offset(x, size.height - h), Size(barW, h), r)
            }
        }
        Spacer(Modifier.height(4.dp))
        AxisLabels(stats.buckets.size) {
            stats.buckets.forEachIndexed { i, b ->
                Text(axisLabel(stats.period, i, b.start).orEmpty(), style = DialerTheme.typography.caption, color = colors.textTertiary, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Places one label per bar, centred under its slot and kept inside the chart, so labels may be wider than a bar. */
@Composable
private fun AxisLabels(count: Int, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, Modifier.fillMaxWidth()) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val width = constraints.maxWidth
        val slot = width.toFloat() / count.coerceAtLeast(1)
        layout(width, placeables.maxOfOrNull { it.height } ?: 0) {
            placeables.forEachIndexed { i, p ->
                val x = (slot * i + slot / 2 - p.width / 2f).toInt().coerceIn(0, (width - p.width).coerceAtLeast(0))
                p.place(x, 0)
            }
        }
    }
}

private fun axisLabel(period: StatsPeriod, i: Int, start: Long): String? {
    val date = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault())
    return when (period) {
        StatsPeriod.DAY -> if (i % 6 == 0) i.toString() else null
        StatsPeriod.WEEK -> date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())
        StatsPeriod.MONTH -> if (i % 7 == 0) (i + 1).toString() else null
        StatsPeriod.YEAR -> date.month.getDisplayName(TextStyle.NARROW, Locale.getDefault())
    }
}

@Composable
private fun Breakdown(stats: CallStats) {
    val colors = DialerTheme.colors
    GroupedSection {
        BreakdownRow(DialerIcons.Incoming, stringResource(R.string.stats_incoming), stats.incoming, colors.call)
        RowSeparator(52.dp)
        BreakdownRow(DialerIcons.Outgoing, stringResource(R.string.stats_outgoing), stats.outgoing, colors.accent)
        RowSeparator(52.dp)
        BreakdownRow(DialerIcons.Missed, stringResource(R.string.stats_missed), stats.missed, colors.missed)
        if (stats.declined > 0) { RowSeparator(52.dp); BreakdownRow(DialerIcons.Rejected, stringResource(R.string.stats_declined), stats.declined, colors.textSecondary) }
        val apps = stats.bySource.filterKeys { it != null }
        if (apps.isNotEmpty()) {
            RowSeparator(52.dp)
            BreakdownRow(DialerIcons.Sim, stringResource(R.string.stats_mobile), stats.bySource[null] ?: 0, colors.textSecondary)
            apps.entries.sortedByDescending { it.value }.forEach { (label, n) ->
                RowSeparator(52.dp)
                BreakdownRow(DialerIcons.Call, label ?: "", n, colors.verified)
            }
        }
        if (stats.longestSeconds > 0) {
            RowSeparator(52.dp)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.stats_longest), style = DialerTheme.typography.body, color = colors.textPrimary, modifier = Modifier.weight(1f).padding(start = 36.dp))
                Text(DateUtils.formatElapsedTime(stats.longestSeconds), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
            }
        }
    }
}

@Composable
private fun BreakdownRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: Int, tint: Color) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = DialerTheme.typography.body, color = DialerTheme.colors.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value.toString(), style = DialerTheme.typography.bodyStrong, color = DialerTheme.colors.textPrimary)
    }
}

@Composable
private fun TopList(list: List<TopCaller>, byTime: Boolean, s: StatsUiState, onOpenContact: (String) -> Unit) {
    val colors = DialerTheme.colors
    val max = list.maxOf { if (byTime) it.seconds.toFloat() else it.calls.toFloat() }.coerceAtLeast(1f)
    GroupedSection {
        list.forEachIndexed { i, t ->
            if (i > 0) RowSeparator(64.dp)
            val contact = s.contacts[t.key]
            val value = if (byTime) talkTime(t.seconds) else pluralStringResource(R.plurals.stats_calls_count, t.calls, t.calls)
            Row(
                Modifier.fillMaxWidth()
                    .then(if (contact != null) Modifier.clickableRow { onOpenContact(contact.lookupKey) } else Modifier)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ContactAvatar(contact?.displayName ?: t.label, contact?.thumbnailUri, contact?.lookupKey ?: t.number, 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.label, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(value, style = DialerTheme.typography.footnote, color = colors.textSecondary)
                    }
                    Spacer(Modifier.height(5.dp))
                    val fraction = (if (byTime) t.seconds.toFloat() else t.calls.toFloat()) / max
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(colors.separator)) {
                        Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(RoundedCornerShape(2.dp)).background(colors.accent))
                    }
                }
            }
        }
    }
}

private fun Modifier.clickableRow(onClick: () -> Unit) = this.then(Modifier.clickable(onClick = onClick))

@Composable
private fun talkTime(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        seconds == 0L -> "0"
        minutes < 1 -> stringResource(R.string.stats_seconds_short, seconds)
        minutes < 60 -> stringResource(R.string.stats_minutes_short, minutes)
        else -> stringResource(R.string.stats_hours_short, minutes / 60, minutes % 60)
    }
}

@Composable
private fun AskCard(
    ask: AskState, onChange: (String) -> Unit, onAsk: (String) -> Unit, onClear: () -> Unit,
    s: StatsUiState, onOpenContact: (String) -> Unit,
) {
    val colors = DialerTheme.colors
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val speak = stringResource(R.string.ask_voice)
    val hintText = stringResource(R.string.ask_hint)
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { res ->
        res.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { heard -> onChange(heard); onAsk(heard) }
    }
    Column(Modifier.padding(top = 4.dp, bottom = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp)
                .clip(RoundedCornerShape(14.dp)).background(colors.keypadKey).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(DialerIcons.Sparkle, null, tint = colors.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                val hint = stringResource(R.string.ask_hint)
                if (ask.question.isEmpty()) Text(hint, style = DialerTheme.typography.body, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(
                    value = ask.question, onValueChange = onChange, singleLine = true,
                    textStyle = DialerTheme.typography.body.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onAsk(ask.question) }),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
                )
            }
            when {
                ask.busy -> CircularProgressIndicator(Modifier.padding(end = 4.dp).size(18.dp), color = colors.accent, strokeWidth = 2.dp)
                ask.question.isNotEmpty() -> Icon(
                    DialerIcons.Clear, stringResource(R.string.ask_clear), tint = colors.textTertiary,
                    modifier = Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { onClear() }.padding(14.dp),
                )
                // Owner, 26 Dec 2026: ask by voice. The phone's own speech screen listens; what it heard is asked at once.
                else -> Icon(
                    DialerIcons.Mic, speak, tint = colors.accent,
                    modifier = Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) {
                        runCatching {
                            voice.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, hintText))
                        }.onFailure { android.widget.Toast.makeText(context, R.string.ask_voice_none, android.widget.Toast.LENGTH_SHORT).show() }
                    }.padding(12.dp),
                )
            }
        }
        if (ask.answer == null && !ask.notUnderstood) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.ask_example_top, R.string.ask_example_missed, R.string.ask_example_time, R.string.ask_example_long).forEach { id ->
                    val text = stringResource(id)
                    Text(
                        text, style = DialerTheme.typography.footnote, color = colors.textSecondary,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(colors.surface)
                            .clickable(role = Role.Button) { focus.clearFocus(); onChange(text); onAsk(text) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
        AnimatedVisibility(ask.notUnderstood, enter = fadeIn() + expandVertically()) {
            Text(stringResource(R.string.ask_not_understood), style = DialerTheme.typography.footnote, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp))
        }
        val answer = ask.answer
        AnimatedVisibility(answer != null, enter = fadeIn() + expandVertically()) {
            if (answer != null) AnswerView(answer, ask.usedAi, s, onOpenContact)
        }
    }
}

@Composable
private fun AnswerView(a: HistoryAnswer, usedAi: Boolean, s: StatsUiState, onOpenContact: (String) -> Unit) {
    val colors = DialerTheme.colors
    val ctx = LocalContext.current
    fun date(c: StatCall) = DateUtils.getRelativeDateTimeString(ctx, c.date, DateUtils.MINUTE_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString()
    val headline: String = when (a.query.intent) {
        QueryIntent.TOP_BY_CALLS, QueryIntent.TOP_BY_TIME ->
            if (a.people.isEmpty()) stringResource(R.string.ask_nothing) else stringResource(R.string.ask_top_headline, a.people.first().label)
        QueryIntent.COUNT -> pluralStringResource(R.plurals.stats_calls_count, a.count, a.count)
        QueryIntent.TALK_TIME -> stringResource(R.string.ask_talk_headline, talkTime(a.talkSeconds), pluralStringResource(R.plurals.stats_calls_count, a.count, a.count))
        QueryIntent.LONGEST -> a.longest?.let { stringResource(R.string.ask_longest_headline, talkTime(it.durationSeconds), it.label) } ?: stringResource(R.string.ask_nothing)
        QueryIntent.LAST_CALL -> a.last?.let { stringResource(R.string.ask_last_headline, it.label, date(it)) } ?: stringResource(R.string.ask_nothing)
        QueryIntent.LIST -> if (a.count == 0) stringResource(R.string.ask_nothing) else pluralStringResource(R.plurals.stats_calls_count, a.count, a.count)
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(headline, style = DialerTheme.typography.headline, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 24.dp))
        Text(
            scope(a) + if (usedAi) " · " + stringResource(R.string.ask_on_device_ai) else "",
            style = DialerTheme.typography.footnote, color = colors.textTertiary, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(6.dp))
        when (a.query.intent) {
            QueryIntent.TOP_BY_CALLS -> if (a.people.isNotEmpty()) TopList(a.people, byTime = false, s, onOpenContact)
            QueryIntent.TOP_BY_TIME -> if (a.people.isNotEmpty()) TopList(a.people, byTime = true, s, onOpenContact)
            QueryIntent.LONGEST -> a.longest?.let { CallRows(listOf(it), ::date) }
            QueryIntent.LAST_CALL -> a.last?.let { CallRows(listOf(it), ::date) }
            QueryIntent.LIST -> if (a.calls.isNotEmpty()) CallRows(a.calls.take(8), ::date)
            else -> Unit
        }
    }
}

@Composable
private fun scope(a: HistoryAnswer): String {
    val q = a.query
    val parts = buildList {
        q.period?.let { p ->
            add(
                when (p) {
                    StatsPeriod.DAY -> stringResource(if (q.offset == 0) R.string.stats_today else R.string.stats_yesterday)
                    StatsPeriod.WEEK -> stringResource(if (q.offset == 0) R.string.stats_this_week else R.string.ask_last_week)
                    StatsPeriod.MONTH -> stringResource(if (q.offset == 0) R.string.stats_this_month else R.string.ask_last_month)
                    StatsPeriod.YEAR -> stringResource(if (q.offset == 0) R.string.stats_this_year else R.string.ask_last_year)
                },
            )
        } ?: add(stringResource(R.string.ask_all_time))
        q.type?.let {
            add(
                when (it) {
                    CallType.MISSED -> stringResource(R.string.stats_missed)
                    CallType.OUTGOING -> stringResource(R.string.stats_outgoing)
                    CallType.REJECTED, CallType.BLOCKED -> stringResource(R.string.stats_declined)
                    else -> stringResource(R.string.stats_incoming)
                },
            )
        }
        q.person?.let { add(it) }
        q.minSeconds?.let { add("≥ " + talkTime(it)) }
        q.maxSeconds?.let { add("≤ " + talkTime(it)) }
    }
    return parts.joinToString(" · ")
}

@Composable
private fun CallRows(calls: List<StatCall>, date: (StatCall) -> String) {
    val colors = DialerTheme.colors
    GroupedSection {
        calls.forEachIndexed { i, c ->
            if (i > 0) RowSeparator(16.dp)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                val (icon, tint) = when (c.type) {
                    CallType.MISSED -> DialerIcons.Missed to colors.missed
                    CallType.OUTGOING -> DialerIcons.Outgoing to colors.textSecondary
                    CallType.REJECTED, CallType.BLOCKED -> DialerIcons.Rejected to colors.textSecondary
                    else -> DialerIcons.Incoming to colors.textSecondary
                }
                Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.label, style = DialerTheme.typography.body, color = if (c.type == CallType.MISSED) colors.missed else colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(date(c), style = DialerTheme.typography.footnote, color = colors.textSecondary, maxLines = 1)
                }
                if (c.durationSeconds > 0) Text(talkTime(c.durationSeconds), style = DialerTheme.typography.footnote, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun WrappedCard(w: com.gitdailer.data.calllog.stats.Wrapped, aiLine: String?) {
    val colors = DialerTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val gradient = androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(0xFF5E5CE6), androidx.compose.ui.graphics.Color(0xFFBF5AF2), androidx.compose.ui.graphics.Color(0xFFFF375F)))
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).background(gradient)
            .clickable { open = !open }.padding(18.dp),
    ) {
        val white = androidx.compose.ui.graphics.Color.White
        Text(stringResource(R.string.wrapped_title, w.year), style = DialerTheme.typography.title, color = white)
        Text(stringResource(R.string.wrapped_sub, w.calls, w.people), style = DialerTheme.typography.callout, color = white.copy(alpha = 0.85f))
        aiLine?.let { line ->
            Spacer(Modifier.height(10.dp))
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.Top) {
                Icon(DialerIcons.Sparkle, stringResource(R.string.ask_on_device_ai), tint = white, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                Spacer(Modifier.width(8.dp))
                Text(line, style = DialerTheme.typography.body, color = white)
            }
        }
        if (open) {
            Spacer(Modifier.height(12.dp))
            val hours = w.talkSeconds / 3600
            val lines = buildList {
                add(stringResource(R.string.wrapped_talk, hours, (w.talkSeconds % 3600) / 60))
                w.topPerson?.let { add(stringResource(R.string.wrapped_top, it.label, it.seconds / 60)) }
                w.longestWith?.let { add(stringResource(R.string.wrapped_longest, it, w.longestSeconds / 60)) }
                w.busiestDay?.let { d -> add(stringResource(R.string.wrapped_busiest, d.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)), w.busiestDayCalls)) }
                w.favouriteWeekday?.let { add(stringResource(R.string.wrapped_weekday, it.getDisplayName(java.time.format.TextStyle.FULL, androidx.compose.ui.platform.LocalConfiguration.current.locales[0]))) }
                w.peakHour?.let { h -> add(stringResource(R.string.wrapped_hour, java.time.LocalTime.of(h, 0).format(java.time.format.DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h a")).replace('\u202F', ' '))) }
                if (w.newPeople > 0) add(stringResource(R.string.wrapped_new, w.newPeople))
                add(stringResource(R.string.wrapped_missed, w.missed))
            }
            lines.forEach { Text("• $it", style = DialerTheme.typography.body, color = white, modifier = Modifier.padding(vertical = 3.dp)) }
        } else {
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.wrapped_tap), style = DialerTheme.typography.footnote, color = white.copy(alpha = 0.8f))
        }
        Spacer(Modifier.height(12.dp))
        var story by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
        com.gitdailer.core.designsystem.component.PillButton(stringResource(R.string.story_play), { story = true },
            icon = DialerIcons.Sparkle, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp))
        if (story) YearStory(w, aiLine) { story = false }
    }
}

/** One slide: a big number that counts up, and a line under it. */
internal data class Slide(val value: Long, val unit: String, val line: String, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null)

/**
 * The year as a story: full-screen slides that advance on their own (tap right for next, left for back),
 * with progress bars on top, numbers that count up and a slowly shifting gradient. Still when motion is reduced.
 */
@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable
internal fun YearStory(w: com.gitdailer.data.calllog.stats.Wrapped, aiLine: String?, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val accentArgb = DialerTheme.colors.accent.toArgbCompat()
    val slides = buildList {
        add(Slide(w.calls.toLong(), stringResource(R.string.story_calls_unit), stringResource(R.string.story_calls, w.year)))
        add(Slide(w.talkSeconds / 3600, stringResource(R.string.story_hours_unit), stringResource(R.string.story_hours, (w.talkSeconds % 3600) / 60)))
        add(Slide(w.people.toLong(), stringResource(R.string.story_people_unit), if (w.newPeople > 0) stringResource(R.string.story_people_new, w.newPeople) else stringResource(R.string.story_people)))
        w.topPerson?.let { add(Slide(it.seconds / 60, stringResource(R.string.story_min_unit), stringResource(R.string.story_top, it.label))) }
        w.longestWith?.let { add(Slide(w.longestSeconds / 60, stringResource(R.string.story_min_unit), stringResource(R.string.story_longest, it))) }
        if (w.busiestDayCalls > 0) add(Slide(w.busiestDayCalls.toLong(), stringResource(R.string.story_calls_unit), stringResource(R.string.story_busiest)))
        aiLine?.let { add(Slide(-1, "", it)) }
        add(Slide(SHARE_SLIDE, "", stringResource(R.string.story_share_title, w.year)))
    }.mapIndexed { i, sl -> if (sl.value >= 0) sl.copy(icon = listOf(DialerIcons.Call, DialerIcons.Recents, DialerIcons.Contacts, DialerIcons.Favourites, DialerIcons.Recents, DialerIcons.Calendar).getOrNull(i)) else sl }
    StoryPlayer(slides, stringResource(R.string.story_foot, w.year), onClose) {
        ShareCardPreview(w)
        Spacer(Modifier.height(24.dp))
        PillButton(stringResource(R.string.story_share), { shareWrapped(context, w, accentArgb) }, style = com.gitdailer.core.designsystem.component.PillStyle.Glass, icon = DialerIcons.Share)
    }
}

/** The last 7 days as a story: one picture and one big number per slide. */
@Composable
internal fun WeekStory(w: com.gitdailer.data.calllog.stats.SmartInsights.Weekly, waiting: Int, onClose: () -> Unit) {
    val slides = buildList {
        add(Slide(w.calls.toLong(), stringResource(R.string.story_calls_unit), stringResource(R.string.story_week_calls), DialerIcons.Call))
        add(Slide(w.talkSeconds / 60, stringResource(R.string.story_min_unit), stringResource(R.string.story_week_talk), DialerIcons.Recents))
        add(Slide(w.people.toLong(), stringResource(R.string.story_people_unit), if (w.newPeople > 0) stringResource(R.string.story_people_new, w.newPeople) else stringResource(R.string.story_people), DialerIcons.Contacts))
        if (w.missed > 0) add(Slide(w.missed.toLong(), stringResource(R.string.story_calls_unit), stringResource(R.string.story_week_missed), DialerIcons.Missed))
        if (waiting > 0) add(Slide(waiting.toLong(), stringResource(R.string.story_people_unit), stringResource(R.string.story_week_waiting), DialerIcons.Call))
    }
    StoryPlayer(slides, stringResource(R.string.story_week_foot), onClose, null)
}

/**
 * Insights: round story bubbles, as in a photo app. "This week" and the year each open full screen.
 */
@Composable
internal fun StoryBubbles(weekly: com.gitdailer.data.calllog.stats.SmartInsights.Weekly?, waiting: Int, wrapped: com.gitdailer.data.calllog.stats.Wrapped?, aiLine: String?) {
    if (weekly == null && wrapped == null) return
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        if (weekly != null && weekly.calls > 0) StoryBubble(stringResource(R.string.story_week), DialerIcons.Calendar) { open = 1 }
        if (wrapped != null) StoryBubble(wrapped.year.toString(), DialerIcons.Sparkle) { open = 2 }
    }
    if (open == 1 && weekly != null) WeekStory(weekly, waiting) { open = 0 }
    if (open == 2 && wrapped != null) YearStory(wrapped, aiLine) { open = 0 }
}

@Composable
private fun StoryBubble(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val ring = androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(0xFFFF9F0A), androidx.compose.ui.graphics.Color(0xFFFF375F), androidx.compose.ui.graphics.Color(0xFFBF5AF2)))
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(72.dp).border(3.dp, ring, CircleShape).padding(6.dp).clip(CircleShape).background(ring),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(30.dp)) }
        Spacer(Modifier.height(6.dp))
        Text(label, style = DialerTheme.typography.footnote, color = DialerTheme.colors.textPrimary, maxLines = 1)
    }
}

/**
 * Full-screen slides that advance on their own (tap right for next, left for back), with progress bars on top,
 * numbers that count up and a slowly shifting gradient. [share], when given, fills the last slide.
 */
@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable
internal fun StoryPlayer(slides: List<Slide>, foot: String, onClose: () -> Unit, share: (@Composable () -> Unit)?) {
    val reduced = DialerTheme.motion.reduced
    var index by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var forward by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
    fun go(to: Int) { if (to in slides.indices) { forward = to > index; index = to } else if (to > slides.lastIndex) onClose() }
    val progress = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val last = index == slides.lastIndex
    androidx.compose.runtime.LaunchedEffect(index) {
        progress.snapTo(0f)
        if (last && share != null) { progress.snapTo(1f); return@LaunchedEffect } // the share card waits for the user
        progress.animateTo(1f, androidx.compose.animation.core.tween(5000, easing = androidx.compose.animation.core.LinearEasing))
        go(index + 1)
    }
    val drift = if (reduced) 0f else androidx.compose.animation.core.rememberInfiniteTransition(label = "drift").animateFloat(0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(9000, easing = androidx.compose.animation.core.LinearEasing)), label = "d").value
    // Gradients follow the app's accent colour: each page turns its hue a little further.
    val accent = DialerTheme.colors.accent
    val pageA by androidx.compose.animation.animateColorAsState(storyHue(accent, index * 38f), androidx.compose.animation.core.spring(stiffness = 60f), label = "a")
    val pageB by androidx.compose.animation.animateColorAsState(storyHue(accent, index * 38f + 70f).copy(alpha = 1f), androidx.compose.animation.core.spring(stiffness = 60f), label = "b")
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize()
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(pageA, androidx.compose.ui.graphics.lerp(pageA, pageB, 0.5f), pageB)))
                .drawBehind {
                    // Two soft light blobs that drift slowly: depth without distraction.
                    val t = drift * 2f * Math.PI.toFloat()
                    listOf(0f to 0.35f, 2.1f to 0.25f).forEach { (off, alpha) ->
                        val c = androidx.compose.ui.geometry.Offset(size.width * (0.5f + 0.35f * kotlin.math.cos(t + off)), size.height * (0.45f + 0.25f * kotlin.math.sin(t * 0.7f + off)))
                        drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(androidx.compose.ui.graphics.Color.White.copy(alpha = alpha), androidx.compose.ui.graphics.Color.Transparent), c, size.minDimension * 0.6f),
                            radius = size.minDimension * 0.6f, center = c)
                    }
                }
                .pointerInput(index) {
                    detectTapGestures { o -> if (o.x < size.width / 3) go(index - 1) else if (!last || share == null) go(index + 1) }
                },
        ) {
            val white = androidx.compose.ui.graphics.Color.White
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 40.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
                slides.indices.forEach { i ->
                    val f = when { i < index -> 1f; i == index -> progress.value; else -> 0f }
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f).height(3.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp)).background(white.copy(alpha = 0.3f))) {
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(f).height(3.dp).background(white))
                    }
                }
            }
            BareIconButton(DialerIcons.Close, stringResource(R.string.story_close), onClose, tint = white,
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(top = 52.dp, end = 8.dp))
            androidx.compose.animation.AnimatedContent(
                targetState = index,
                transitionSpec = {
                    val dir = if (forward) 1 else -1
                    if (reduced) androidx.compose.animation.fadeIn() togetherWith androidx.compose.animation.fadeOut()
                    else (androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 300f)) { it / 3 * dir } +
                        androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 300f), initialScale = 0.85f) +
                        androidx.compose.animation.fadeIn()) togetherWith
                        (androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.spring(stiffness = 300f)) { -it / 3 * dir } +
                            androidx.compose.animation.scaleOut(targetScale = 1.1f) + androidx.compose.animation.fadeOut())
                },
                modifier = Modifier.align(androidx.compose.ui.Alignment.Center),
                label = "slide",
            ) { i ->
                val slide = slides[i]
                Column(Modifier.padding(32.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                    when {
                        slide.value == SHARE_SLIDE -> {
                            Text(slide.line, style = DialerTheme.typography.title, color = white, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Spacer(Modifier.height(20.dp))
                            share?.invoke()
                        }
                        slide.value >= 0 -> {
                            slide.icon?.let { Icon(it, null, tint = white, modifier = Modifier.size(64.dp)); Spacer(Modifier.height(12.dp)) }
                            val shown = androidx.compose.runtime.remember(i) { androidx.compose.animation.core.Animatable(if (reduced) slide.value.toFloat() else 0f) }
                            androidx.compose.runtime.LaunchedEffect(i) { shown.animateTo(slide.value.toFloat(), androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 25f)) }
                            Text(java.text.NumberFormat.getIntegerInstance().format(shown.value.toLong()), color = white, fontSize = 96.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, maxLines = 1)
                            Text(slide.unit, style = DialerTheme.typography.title, color = white.copy(alpha = 0.9f))
                            Spacer(Modifier.height(18.dp))
                            Text(slide.line, style = DialerTheme.typography.title, color = white, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        else -> {
                            Icon(DialerIcons.Sparkle, stringResource(R.string.ask_on_device_ai), tint = white, modifier = Modifier.size(40.dp))
                            Spacer(Modifier.height(16.dp))
                            Text(slide.line, style = DialerTheme.typography.title, color = white, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
            }
            Text(foot, style = DialerTheme.typography.footnote, color = white.copy(alpha = 0.75f),
                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(32.dp))
        }
    }
}

private const val SHARE_SLIDE = -2L

/** The accent colour turned around the colour wheel by [degrees], kept bright enough for white text. */
private fun storyHue(accent: androidx.compose.ui.graphics.Color, degrees: Float): androidx.compose.ui.graphics.Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accent.toArgbCompat(), hsv)
    hsv[0] = (hsv[0] + degrees) % 360f
    hsv[1] = hsv[1].coerceIn(0.55f, 0.9f)
    hsv[2] = hsv[2].coerceIn(0.55f, 0.85f)
    return androidx.compose.ui.graphics.Color(android.graphics.Color.HSVToColor(hsv))
}

private fun androidx.compose.ui.graphics.Color.toArgbCompat(): Int =
    android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

/** The card the user can share, drawn the same way as the shared image. */
@Composable
private fun ShareCardPreview(w: com.gitdailer.data.calllog.stats.Wrapped) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val accent = DialerTheme.colors.accent.toArgbCompat()
    val bmp = androidx.compose.runtime.remember(w) { WrappedCard.draw(context, w, accent, 540) }
    androidx.compose.foundation.Image(bmp.asImageBitmap(), null, Modifier.size(240.dp, 300.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)))
}

private fun shareWrapped(context: android.content.Context, w: com.gitdailer.data.calllog.stats.Wrapped, accent: Int) {
    runCatching {
        val bmp = WrappedCard.draw(context, w, accent, 1080)
        val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
        val file = java.io.File(dir, "git-dailer-${w.year}.png")
        file.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".share", file)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/png").putExtra(android.content.Intent.EXTRA_STREAM, uri)
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { com.gitdailer.core.common.AppLog.w("share wrapped", it) }
}
