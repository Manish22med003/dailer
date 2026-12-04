package com.gitdailer.feature.calls.favourites

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import android.Manifest
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.EmptyState
import com.gitdailer.core.designsystem.component.LargeTitle
import com.gitdailer.core.designsystem.component.PermissionPrompt
import com.gitdailer.core.designsystem.component.SearchField
import com.gitdailer.core.designsystem.component.SubtitleText
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.core.ui.ActionSheet
import com.gitdailer.core.ui.CallRequest
import com.gitdailer.core.ui.SheetAction
import com.gitdailer.core.ui.rememberCallLauncher
import com.gitdailer.core.ui.rememberPermissionAction
import com.gitdailer.feature.calls.R

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavouritesScreen(
    contentPadding: PaddingValues,
    onOpenContact: (String) -> Unit,
    vm: FavouritesViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val launcher = rememberCallLauncher()
    var editing by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var chooseFor by remember { mutableStateOf<ContactSummary?>(null) }
    var menuFor by remember { mutableStateOf<ContactSummary?>(null) }
    val requestPermission = rememberPermissionAction(listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)) { vm.refreshPermission() }
    val gridState = rememberLazyGridState()

    fun call(c: ContactSummary) {
        val primary = c.primaryPhone
        if (c.phones.size > 1 && c.phones.none { it.isPrimary }) chooseFor = c
        else primary?.let { launcher.call(CallRequest(it.number, c.lookupKey)) }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(8.dp)) }
        item(span = { GridItemSpan(maxLineSpan) }) {
            LargeTitle(stringResource(R.string.favourites_title)) {
                if (state.hasPermission) {
                    if (state.favourites.isNotEmpty()) {
                        Text(
                            stringResource(if (editing) R.string.done else R.string.edit),
                            style = DialerTheme.typography.headline, color = DialerTheme.colors.accent,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).combinedClickable(onClick = { editing = !editing }).padding(8.dp),
                        )
                    }
                    BareIconButton(DialerIcons.Add, stringResource(R.string.add_favourite), { picker = true })
                }
            }
        }
        if (!state.hasPermission) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                PermissionPrompt(DialerIcons.Favourites, stringResource(R.string.contacts_permission_title), stringResource(R.string.contacts_permission_body), stringResource(R.string.allow), requestPermission)
            }
        } else if (state.favourites.isEmpty() && !state.loading) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(DialerIcons.StarOutline, stringResource(R.string.favourites_empty_title), stringResource(R.string.favourites_empty_body),
                    actionLabel = stringResource(R.string.add_favourite), onAction = { picker = true })
            }
        }
        if (state.nudges.isNotEmpty() && !editing) {
            item(span = { GridItemSpan(maxLineSpan) }) { KeepInTouchCard(state.nudges, { n -> launcher.call(CallRequest(n.number, n.contact.lookupKey)) }, vm::dismissNudge) }
        }
        items(state.favourites, key = { it.lookupKey }) { c ->
            val moveUp = stringResource(R.string.move_up)
            val moveDown = stringResource(R.string.move_down)
            Column(
                Modifier.padding(6.dp).clip(RoundedCornerShape(20.dp))
                    .combinedClickable(
                        onClickLabel = stringResource(R.string.call_number, c.displayName),
                        onClick = { if (editing) menuFor = c else call(c) },
                        onLongClick = { menuFor = c },
                    )
                    .semantics {
                        customActions = listOf(
                            CustomAccessibilityAction(moveUp) { vm.move(c, -1); true },
                            CustomAccessibilityAction(moveDown) { vm.move(c, 1); true },
                        )
                    }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ContactAvatar(c.displayName, c.photoUri ?: c.thumbnailUri, c.lookupKey, 76.dp)
                Spacer(Modifier.height(8.dp))
                Text(c.displayName, style = DialerTheme.typography.callout, color = DialerTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                if (editing) {
                    Row(horizontalArrangement = Arrangement.Center) {
                        BareIconButton(DialerIcons.Back, moveUp, { vm.move(c, -1) })
                        BareIconButton(DialerIcons.Chevron, moveDown, { vm.move(c, 1) })
                    }
                } else {
                    val p = c.primaryPhone
                    Text(
                        if (c.phones.size > 1 && c.phones.none { it.isPrimary }) pluralStringResource(R.plurals.numbers_count, c.phones.size, c.phones.size) else p?.let { vm.format(it.number) }.orEmpty(),
                        style = DialerTheme.typography.caption, color = DialerTheme.colors.textSecondary, maxLines = 1,
                    )
                }
            }
        }
    }

    chooseFor?.let { c ->
        ActionSheet(stringResource(R.string.choose_number), c.displayName, c.phones.map { p ->
            SheetAction(vm.format(p.number), DialerIcons.Call) { launcher.call(CallRequest(p.number, c.lookupKey)) }
        }) { chooseFor = null }
    }
    menuFor?.let { c ->
        ActionSheet(c.displayName, null, listOf(
            SheetAction(stringResource(R.string.call), DialerIcons.Call) { call(c) },
            SheetAction(stringResource(R.string.open_contact), DialerIcons.Person) { onOpenContact(c.lookupKey) },
            SheetAction(stringResource(R.string.move_up), DialerIcons.Back) { vm.move(c, -1) },
            SheetAction(stringResource(R.string.move_down), DialerIcons.Chevron) { vm.move(c, 1) },
            SheetAction(stringResource(R.string.remove_favourite), DialerIcons.StarOutline, destructive = true) { vm.remove(c) },
        )) { menuFor = null }
    }
    if (picker) FavouritePicker(state.candidates, vm::format, onPick = { vm.add(it); picker = false }, onDismiss = { picker = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FavouritePicker(candidates: List<ContactSummary>, format: (String) -> String, onPick: (ContactSummary) -> Unit, onDismiss: () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    val filtered = remember(q, candidates) { if (q.isBlank()) candidates else candidates.filter { it.displayName.contains(q, true) || it.phones.any { p -> p.number.filter(Char::isDigit).contains(q.filter(Char::isDigit).ifEmpty { "\u0000" }) } } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = DialerTheme.colors.surfaceElevated) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Text(stringResource(R.string.add_favourite), style = DialerTheme.typography.title, color = DialerTheme.colors.textPrimary, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            SearchField(q, { q = it }, stringResource(R.string.search_contacts))
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(480.dp)) {
                LazyColumn {
                    items(filtered, key = { it.lookupKey }) { c ->
                        DialerRow(
                            title = c.displayName,
                            leading = { ContactAvatar(c.displayName, c.thumbnailUri, c.lookupKey, 40.dp) },
                            subtitle = c.primaryPhone?.let { p -> { SubtitleText(format(p.number)) } },
                            onClick = { onPick(c) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeepInTouchCard(nudges: List<Nudge>, onCall: (Nudge) -> Unit, onDismiss: (Nudge) -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(colors.surface).padding(vertical = 8.dp)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Icon(DialerIcons.Sparkle, null, tint = colors.accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.keep_in_touch), style = DialerTheme.typography.footnote, color = colors.textSecondary)
        }
        nudges.forEach { n ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                ContactAvatar(n.contact.displayName, n.contact.thumbnailUri, n.contact.lookupKey, 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.contact.displayName, style = DialerTheme.typography.callout, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(keepInTouchLine(n.info), style = DialerTheme.typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BareIconButton(DialerIcons.Close, stringResource(R.string.not_now), { onDismiss(n) })
                BareIconButton(DialerIcons.Call, stringResource(R.string.call_number, n.contact.displayName), { onCall(n) })
            }
        }
    }
}

@Composable
private fun keepInTouchLine(k: com.gitdailer.data.calllog.stats.KeepInTouch): String {
    val usual = when {
        k.usualGapDays <= 1 -> stringResource(R.string.usual_daily)
        k.usualGapDays <= 9 -> stringResource(R.string.usual_weekly)
        k.usualGapDays <= 20 -> stringResource(R.string.usual_fortnightly)
        else -> stringResource(R.string.usual_monthly)
    }
    val since = if (k.daysSince >= 60) pluralStringResource(R.plurals.months_ago, k.daysSince / 30, k.daysSince / 30)
        else if (k.daysSince >= 14) pluralStringResource(R.plurals.weeks_ago, k.daysSince / 7, k.daysSince / 7)
        else pluralStringResource(R.plurals.days_ago, k.daysSince, k.daysSince)
    return stringResource(R.string.keep_in_touch_line, since, usual)
}
