package com.gitdailer.feature.calls.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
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
fun InsightsScreen(onBack: () -> Unit, onOpenContact: (String) -> Unit, vm: InsightsViewModel = hiltViewModel(), header: (@Composable () -> Unit)? = null) {
    val s by vm.state.collectAsStateWithLifecycle()
    val promises by vm.promises.collectAsStateWithLifecycle()
    val quietOn by vm.quietOn.collectAsStateWithLifecycle()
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
            header?.let { h -> item { h() } }
            item { Hero(s) }
            if (!s.hasPermission) return@LazyColumn

            // Owner, 26 Dec 2026: people as cards to swipe, not long lists to read.
            if (s.missed.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.insights_call_back)) }
                item {
                    CardRow {
                        items(s.missed, key = { "m" + it.first.number }) { (p, m) ->
                            PersonCard(p, time(m.lastAt), DialerIcons.Missed, Color(0xFFFF453A), { call(p) }, onOpenContact) {
                                BareIconButton(DialerIcons.Message, stringResource(R.string.insights_text_them), {
                                    vm.draftMissed(p) { text ->
                                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.fromParts("smsto", p.number, null)).putExtra("sms_body", text)) }
                                    }
                                })
                            }
                        }
                    }
                }
            }
            if (s.today.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.insights_today)) }
                item {
                    CardRow {
                        items(s.today, key = { "t" + it.first.number }) { (p, t) ->
                            val why = when (t.reason) {
                                SmartInsights.Reason.MISSED -> stringResource(R.string.insights_why_missed)
                                SmartInsights.Reason.OVERDUE -> stringResource(R.string.insights_why_overdue, t.detail)
                                SmartInsights.Reason.BEST_TIME_NOW -> stringResource(R.string.insights_why_best_time)
                            }
                            PersonCard(p, why, if (t.reason == SmartInsights.Reason.MISSED) DialerIcons.Missed else DialerIcons.Recents, colors.accent, { call(p) }, onOpenContact)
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
                    CardRow {
                        items(s.people, key = { "p" + it.first.number }) { (p, person, _) ->
                            // Daysie / PocketCal knows a birthday or anniversary: that is the line to show.
                            val day = s.occasions[p.name]
                            val tint = healthColor(person.health)
                            if (day != null) PersonCard(p, day.date.format(DateTimeFormatter.ofPattern("d MMM")), DialerIcons.Cake, Color(0xFFFF2D55), { call(p) }, onOpenContact)
                            else PersonCard(p, stringResource(healthLabel(person.health)), null, tint, null, onOpenContact, dot = tint)
                        }
                    }
                }
            }
            s.quiet?.let { q ->
                item { SectionHeader(stringResource(R.string.insights_quiet)) }
                item {
                    GroupedSection {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(DialerIcons.Bell, null, tint = colors.accent, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(hour(q.startHour) + " – " + hour(q.endHour), style = DialerTheme.typography.title, color = colors.textPrimary, modifier = Modifier.weight(1f))
                            // Owner, 26 Dec 2026: one tap turns it on here; no trip to Settings.
                            if (quietOn) Text(stringResource(R.string.insights_quiet_on), style = DialerTheme.typography.bodyStrong, color = Color(0xFF34C759))
                            else com.gitdailer.core.designsystem.component.PillButton(stringResource(R.string.insights_quiet_turn_on), { vm.turnOnQuiet(q) },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp))
                        }
                    }
                }
            }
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
        Spacer(Modifier.height(12.dp))
        val w = s.weekly
        if (!s.hasPermission || s.loading || w == null) {
            Text(stringResource(if (!s.hasPermission) R.string.insights_no_permission else R.string.insights_loading), style = DialerTheme.typography.title, color = white)
        } else {
            // Owner, 26 Dec 2026: a number under a picture reads at a glance; the sentence is gone.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroTile(DialerIcons.Call, "${w.calls}" + delta(w.calls.toLong(), w.previousCalls.toLong()), stringResource(R.string.insights_tile_calls), Modifier.weight(1f))
                HeroTile(DialerIcons.Recents, minutes(w.talkSeconds), stringResource(R.string.insights_tile_talk), Modifier.weight(1f))
                HeroTile(DialerIcons.Missed, "${s.missed.size}", stringResource(R.string.insights_hero_waiting), Modifier.weight(1f))
            }
        }
        if (s.loading || s.aiWorking) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = white, trackColor = white.copy(alpha = 0.25f))
        }
    }
}

@Composable
private fun HeroTile(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String, label: String, modifier: Modifier) {
    val white = Color.White
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(white.copy(alpha = 0.18f)).padding(vertical = 12.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = white, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(6.dp))
        Text(value, style = DialerTheme.typography.title, color = white, maxLines = 1)
        Text(label, style = DialerTheme.typography.caption, color = white.copy(alpha = 0.9f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** A row of cards to swipe sideways. */
@Composable
private fun CardRow(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/** One person: the photo, the name, one short line with a picture, and the buttons. */
@Composable
private fun PersonCard(
    p: InsightPerson, line: String, lineIcon: androidx.compose.ui.graphics.vector.ImageVector?, lineTint: Color,
    onCall: (() -> Unit)?, onOpenContact: (String) -> Unit, dot: Color? = null, extra: (@Composable () -> Unit)? = null,
) {
    val colors = DialerTheme.colors
    Column(
        Modifier.width(150.dp).clip(RoundedCornerShape(22.dp)).background(colors.surface)
            .clickable(enabled = p.contact != null) { p.contact?.lookupKey?.let(onOpenContact) }.padding(horizontal = 10.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ContactAvatar(p.name, p.contact?.thumbnailUri, p.contact?.lookupKey ?: p.number, 56.dp)
        Spacer(Modifier.height(8.dp))
        Text(p.name, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (lineIcon != null) { Icon(lineIcon, null, tint = lineTint, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
            if (dot != null) { Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(dot)); Spacer(Modifier.width(5.dp)) }
            Text(line, style = DialerTheme.typography.footnote, color = if (lineIcon != null) lineTint else colors.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (onCall != null || extra != null) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                extra?.invoke()
                onCall?.let { BareIconButton(DialerIcons.Call, stringResource(R.string.call), it) }
            }
        }
    }
}

@Composable
private fun WeekTiles(w: SmartInsights.Weekly) {
    val tiles = listOf(
        Triple(DialerIcons.Call, stringResource(R.string.insights_tile_calls), "${w.calls}" + delta(w.calls.toLong(), w.previousCalls.toLong())),
        Triple(DialerIcons.Recents, stringResource(R.string.insights_tile_talk), minutes(w.talkSeconds) + delta(w.talkSeconds, w.previousTalkSeconds)),
        Triple(DialerIcons.Contacts, stringResource(R.string.insights_tile_people), "${w.people}" + if (w.newPeople > 0) "  +${w.newPeople}" else ""),
        Triple(DialerIcons.Missed, stringResource(R.string.insights_tile_missed), "${w.missed}"),
    )
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (icon, label, value) ->
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(DialerTheme.colors.surface).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, tint = DialerTheme.colors.accent, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(value, style = DialerTheme.typography.title, color = DialerTheme.colors.textPrimary, maxLines = 1)
                            Text(label, style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

private fun healthColor(h: SmartInsights.Health) = when (h) { SmartInsights.Health.CLOSE -> Color(0xFF34C759); SmartInsights.Health.STEADY -> Color(0xFF0A84FF); SmartInsights.Health.DRIFTING -> Color(0xFFFF9F0A) }

private fun healthLabel(h: SmartInsights.Health) = when (h) {
    SmartInsights.Health.CLOSE -> R.string.insights_close
    SmartInsights.Health.STEADY -> R.string.insights_steady
    SmartInsights.Health.DRIFTING -> R.string.insights_drifting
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
