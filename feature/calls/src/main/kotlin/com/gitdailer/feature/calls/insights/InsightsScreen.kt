package com.gitdailer.feature.calls.insights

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.CollapsingGlassBar
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.LargeTitle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.ui.CallRequest
import com.gitdailer.core.ui.rememberCallLauncher
import com.gitdailer.data.calllog.stats.SmartInsights
import com.gitdailer.feature.calls.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Recents → ✨ Insights: what needs you today and how your calls are going, worked out on the phone. */
@Composable
fun InsightsScreen(onBack: () -> Unit, onOpenContact: (String) -> Unit, vm: InsightsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val promises by vm.promises.collectAsStateWithLifecycle()
    val colors = DialerTheme.colors
    val launcher = rememberCallLauncher()
    val context = androidx.compose.ui.platform.LocalContext.current
    val listState = rememberLazyListState()
    val title = stringResource(R.string.insights_title)
    fun call(p: InsightPerson) = launcher.call(CallRequest(p.number, p.contact?.lookupKey))

    Box(Modifier.fillMaxSize().background(colors.background)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 40.dp)) {
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(52.dp)) }
            item { LargeTitle(title) }
            item { Hero(s) }
            if (!s.hasPermission) return@LazyColumn

            if (s.missed.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.insights_call_back)) }
                item {
                    GroupedSection {
                        s.missed.forEachIndexed { i, (p, m) ->
                            if (i > 0) RowSeparator(inset = 68.dp)
                            PersonRow(p, pluralStringResource(R.plurals.insights_missed_times, m.times, m.times, time(m.lastAt)), { call(p) }, onOpenContact,
                                trailing = {
                                    BareIconButton(DialerIcons.Message, stringResource(R.string.insights_text_them), {
                                        vm.draftMissed(p) { text ->
                                            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.fromParts("smsto", p.number, null)).putExtra("sms_body", text)) }
                                        }
                                    })
                                })
                        }
                    }
                }
            }
            if (s.today.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.insights_today)) }
                item {
                    GroupedSection {
                        s.today.forEachIndexed { i, (p, t) ->
                            if (i > 0) RowSeparator(inset = 68.dp)
                            val why = when (t.reason) {
                                SmartInsights.Reason.MISSED -> stringResource(R.string.insights_why_missed)
                                SmartInsights.Reason.OVERDUE -> stringResource(R.string.insights_why_overdue, t.detail)
                                SmartInsights.Reason.BEST_TIME_NOW -> stringResource(R.string.insights_why_best_time)
                            }
                            PersonRow(p, why, { call(p) }, onOpenContact)
                        }
                    }
                }
            }
            if (promises.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.insights_promises)) }
                item {
                    GroupedSection {
                        promises.forEachIndexed { i, r ->
                            if (i > 0) RowSeparator(inset = 16.dp)
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(r.displayName ?: r.number.orEmpty(), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
                                Text(listOfNotNull(r.note?.takeIf { it.isNotBlank() }, dateTime(r.dueAt)).joinToString(" · "),
                                    style = DialerTheme.typography.footnote, color = colors.textSecondary)
                            }
                        }
                    }
                }
            }
            s.weekly?.let { w ->
                item { SectionHeader(stringResource(R.string.insights_week)) }
                item { WeekTiles(w) }
            }
            if (s.people.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.insights_relationships)) }
                item {
                    GroupedSection {
                        s.people.forEachIndexed { i, (p, person, tag) ->
                            if (i > 0) RowSeparator(inset = 68.dp)
                            val tagText = tag?.let { stringResource(tagLabel(it)) }
                            PersonRow(p, listOfNotNull(stringResource(healthLabel(person.health)), tagText).joinToString(" · "), null, onOpenContact,
                                trailing = { HealthDot(person.health) })
                        }
                    }
                }
                item { Foot(stringResource(R.string.insights_relationships_foot)) }
            }
            s.quiet?.let { q ->
                item { SectionHeader(stringResource(R.string.insights_quiet)) }
                item {
                    GroupedSection {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(stringResource(R.string.insights_quiet_title, hour(q.startHour), hour(q.endHour)), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
                            Spacer(Modifier.height(4.dp))
                            Text(stringResource(R.string.insights_quiet_body, q.declined), style = DialerTheme.typography.footnote, color = colors.textSecondary)
                        }
                    }
                }
            }
            item { Foot(stringResource(R.string.insights_privacy)) }
        }
        CollapsingGlassBar(title = title, listState = listState,
            navigation = { BareIconButton(DialerIcons.Back, stringResource(R.string.back), onBack) })
    }
}

/** Gradient card with the week in one or two sentences; an AI label when the model wrote it. */
@Composable
private fun Hero(s: InsightsUiState) {
    val white = Color.White
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF5E5CE6), Color(0xFFBF5AF2), Color(0xFFFF375F))))
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(DialerIcons.Sparkle, null, tint = white, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (s.headlineByAi) R.string.insights_by_ai else R.string.insights_on_phone),
                style = DialerTheme.typography.footnote, color = white.copy(alpha = 0.9f))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                !s.hasPermission -> stringResource(R.string.insights_no_permission)
                s.loading -> stringResource(R.string.insights_loading)
                else -> s.headline
            },
            style = DialerTheme.typography.title, color = white,
        )
        if (s.loading || s.aiWorking) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = white, trackColor = white.copy(alpha = 0.25f))
        }
    }
}

@Composable
private fun PersonRow(p: InsightPerson, subtitle: String, onCall: (() -> Unit)?, onOpenContact: (String) -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val colors = DialerTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(enabled = p.contact != null) { p.contact?.lookupKey?.let(onOpenContact) }
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ContactAvatar(p.name, p.contact?.thumbnailUri, p.contact?.lookupKey ?: p.number, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, maxLines = 1)
            Text(subtitle, style = DialerTheme.typography.footnote, color = colors.textSecondary, maxLines = 2)
        }
        trailing?.invoke()
        onCall?.let { BareIconButton(DialerIcons.Call, stringResource(R.string.call), it) }
    }
}

@Composable
private fun WeekTiles(w: SmartInsights.Weekly) {
    val tiles = listOf(
        stringResource(R.string.insights_tile_calls) to "${w.calls}" + delta(w.calls.toLong(), w.previousCalls.toLong()),
        stringResource(R.string.insights_tile_talk) to minutes(w.talkSeconds) + delta(w.talkSeconds, w.previousTalkSeconds),
        stringResource(R.string.insights_tile_people) to "${w.people}" + if (w.newPeople > 0) "  +${w.newPeople} new" else "",
        stringResource(R.string.insights_tile_missed) to "${w.missed}",
    )
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(DialerTheme.colors.surface).padding(16.dp)) {
                        Text(label, style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary)
                        Spacer(Modifier.height(6.dp))
                        Text(value, style = DialerTheme.typography.title, color = DialerTheme.colors.textPrimary, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthDot(h: SmartInsights.Health) {
    val c = when (h) { SmartInsights.Health.CLOSE -> Color(0xFF34C759); SmartInsights.Health.STEADY -> Color(0xFF0A84FF); SmartInsights.Health.DRIFTING -> Color(0xFFFF9F0A) }
    Box(Modifier.padding(end = 8.dp).size(10.dp).clip(RoundedCornerShape(5.dp)).background(c))
}

@Composable
private fun Foot(text: String) {
    Text(text, style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp))
}

private fun healthLabel(h: SmartInsights.Health) = when (h) {
    SmartInsights.Health.CLOSE -> R.string.insights_close
    SmartInsights.Health.STEADY -> R.string.insights_steady
    SmartInsights.Health.DRIFTING -> R.string.insights_drifting
}

private fun tagLabel(t: SmartInsights.Tag) = when (t) {
    SmartInsights.Tag.FAMILY -> R.string.insights_tag_family
    SmartInsights.Tag.WORK -> R.string.insights_tag_work
    SmartInsights.Tag.SERVICE -> R.string.insights_tag_service
    SmartInsights.Tag.BUSINESS -> R.string.insights_tag_business
}

private fun delta(now: Long, before: Long): String = when {
    before == 0L || now == before -> ""
    now > before -> "  ↑"
    else -> "  ↓"
}

private fun minutes(s: Long): String { val m = s / 60; return if (m < 60) "$m min" else "${m / 60} h ${m % 60} m" }
private fun time(at: Long) = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
private fun dateTime(at: Long) = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
private fun hour(h: Int) = java.time.LocalTime.of(h, 0).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
