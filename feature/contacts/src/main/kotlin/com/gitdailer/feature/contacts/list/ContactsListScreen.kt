package com.gitdailer.feature.contacts.list

import android.Manifest
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.CollapsingGlassBar
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.EmptyState
import com.gitdailer.core.designsystem.component.LargeTitle
import com.gitdailer.core.designsystem.component.PermissionPrompt
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SearchField
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.ui.rememberPermissionAction
import com.gitdailer.feature.contacts.R
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactsListScreen(
    contentPadding: PaddingValues,
    onOpenContact: (String) -> Unit,
    onNewContact: () -> Unit,
    onOpenSettings: () -> Unit,
    vm: ContactsListViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val requestPermission = rememberPermissionAction(listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)) { vm.refreshPermission() }
    LifecycleResumeEffect(Unit) { vm.refreshPermission(); onPauseOrDispose { } }
    val colors = DialerTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val headerItems = 3

    // Item index of each section header, for the A–Z scrubber.
    val sectionIndex = remember(state.sections) {
        var i = headerItems
        state.sections.associate { s -> (s.label to i).also { i += 1 + s.contacts.size } }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp)) {
            item(key = "top") { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(44.dp)) }
            item(key = "title") {
                LargeTitle(stringResource(R.string.contacts_title)) {
                    if (state.hasPermission) BareIconButton(DialerIcons.PersonAdd, stringResource(R.string.new_contact), onNewContact)
                    BareIconButton(DialerIcons.Settings, stringResource(R.string.settings), onOpenSettings)
                }
            }
            item(key = "search") {
                if (state.hasPermission) SearchField(vm.queryText.value, vm::setQuery, stringResource(R.string.contacts_search_hint), Modifier.padding(vertical = 6.dp))
            }
            if (!state.hasPermission) {
                item(key = "perm") { PermissionPrompt(DialerIcons.Contacts, stringResource(R.string.contacts_list_permission_title), stringResource(R.string.contacts_list_permission_body), stringResource(R.string.allow), requestPermission) }
                return@LazyColumn
            }
            if (state.sections.isEmpty() && state.work.isEmpty() && !state.loading) {
                item(key = "empty") {
                    if (state.query.isNotBlank()) EmptyState(DialerIcons.Search, stringResource(R.string.no_results), "")
                    else EmptyState(DialerIcons.Contacts, stringResource(R.string.contacts_empty_title), stringResource(R.string.contacts_empty_body), actionLabel = stringResource(R.string.new_contact), onAction = onNewContact)
                }
            }
            state.sections.forEach { section ->
                stickyHeader(key = "h" + section.label) {
                    Text(section.label, style = DialerTheme.typography.sectionLabel, color = colors.textSecondary,
                        modifier = Modifier.fillMaxWidth().background(colors.background).padding(horizontal = 20.dp, vertical = 4.dp))
                }
                items(section.contacts, key = { "c" + it.id }) { c ->
                    DialerRow(
                        title = c.displayName,
                        leading = { ContactAvatar(c.displayName, c.thumbnailUri, c.lookupKey, DialerTheme.dimens.avatarRow) },
                        trailing = if (c.starred) ({ androidx.compose.material3.Icon(DialerIcons.Star, null, tint = colors.warning, modifier = Modifier.width(16.dp)) }) else null,
                        onClick = { onOpenContact(c.lookupKey) },
                    )
                    RowSeparator()
                }
            }
            if (state.work.isNotEmpty()) {
                stickyHeader(key = "h-work") {
                    Text(stringResource(R.string.work_profile), style = DialerTheme.typography.sectionLabel, color = colors.textSecondary,
                        modifier = Modifier.fillMaxWidth().background(colors.background).padding(horizontal = 20.dp, vertical = 4.dp))
                }
                items(state.work, key = { "w" + it.id }) { c ->
                    DialerRow(
                        title = c.displayName,
                        leading = { ContactAvatar(c.displayName, c.thumbnailUri, c.lookupKey, DialerTheme.dimens.avatarRow) },
                        subtitle = c.primaryPhone?.let { ph -> { com.gitdailer.core.designsystem.component.SubtitleText(ph.number) } },
                        trailing = { androidx.compose.material3.Icon(DialerIcons.Work, stringResource(R.string.work_profile), tint = colors.textTertiary, modifier = Modifier.width(16.dp)) },
                        onClick = { openWorkContact(context, c) },
                    )
                    RowSeparator()
                }
            }
            if (state.sections.isNotEmpty() && state.query.isBlank()) {
                item(key = "count") {
                    Text(pluralStringResource(R.plurals.contacts_count, state.total, state.total), style = DialerTheme.typography.footnote, color = colors.textSecondary,
                        modifier = Modifier.fillMaxWidth().padding(16.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        if (state.sections.size > 4 && state.query.isBlank()) {
            val labels = state.sections.map { it.label }
            Column(
                Modifier.align(Alignment.CenterEnd).padding(end = 2.dp).fillMaxHeight(0.6f)
                    .pointerInput(labels) {
                        detectVerticalDragGestures { change, _ ->
                            val idx = ((change.position.y / size.height) * labels.size).toInt().coerceIn(0, labels.lastIndex)
                            sectionIndex[labels[idx]]?.let { scope.launch { listState.scrollToItem(it) } }
                        }
                    },
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                labels.forEach { l ->
                    val desc = stringResource(R.string.index_jump, l)
                    Text(l, style = DialerTheme.typography.caption, color = colors.accent,
                        modifier = Modifier.padding(horizontal = 6.dp).semantics { contentDescription = desc }
                            .clickable { sectionIndex[l]?.let { scope.launch { listState.scrollToItem(it) } } })
                }
            }
        }
        CollapsingGlassBar(stringResource(R.string.contacts_title), listState)
    }
}

/** Work contacts open in the system's quick-contact card, which handles cross-profile ids. */
private fun openWorkContact(context: android.content.Context, c: com.gitdailer.core.model.ContactSummary) {
    runCatching {
        val uri = android.provider.ContactsContract.Contacts.getLookupUri(c.id, c.lookupKey)
        android.provider.ContactsContract.QuickContact.showQuickContact(context, android.graphics.Rect(), uri, android.provider.ContactsContract.QuickContact.MODE_LARGE, null)
    }
}
