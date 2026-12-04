package com.gitdailer.feature.calls.stats

import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
fun StatsScreen(onBack: () -> Unit, onOpenContact: (String) -> Unit, vm: StatsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var confirmClear by remember { mutableStateOf(false) }
    val colors = DialerTheme.colors

    Box(Modifier.fillMaxSize().background(colors.background)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(44.dp)) }
            item { LargeTitle(stringResource(R.string.stats_title)) }
            if (!s.hasPermission) {
                item { EmptyState(DialerIcons.Dashboard, stringResource(R.string.stats_title), stringResource(R.string.stats_no_permission)) }
                return@LazyColumn
            }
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
        Tile(stats.total.toString(), stringResource(R.string.stats_calls), Modifier.weight(1f))
        Tile(talkTime(stats.talkSeconds), stringResource(R.string.stats_talk_time), Modifier.weight(1f))
        Tile(if (stats.averageSeconds > 0) DateUtils.formatElapsedTime(stats.averageSeconds) else "–", stringResource(R.string.stats_average), Modifier.weight(1f))
    }
}

@Composable
private fun Tile(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(DialerTheme.colors.surface).padding(horizontal = 12.dp, vertical = 10.dp)) {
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
