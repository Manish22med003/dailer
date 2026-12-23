package com.gitdailer.feature.calls.details

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.CapsuleAction
import com.gitdailer.core.designsystem.component.CollapsingGlassBar
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.CallType
import com.gitdailer.core.ui.ActionSheet
import com.gitdailer.core.ui.CallRequest
import com.gitdailer.core.ui.Formatters
import com.gitdailer.core.ui.SheetAction
import com.gitdailer.core.ui.SimBadge
import com.gitdailer.core.ui.rememberCallLauncher
import com.gitdailer.feature.calls.R

@Composable
fun CallDetailsScreen(
    onBack: () -> Unit,
    onOpenContact: (String) -> Unit,
    onAddContact: (String) -> Unit,
    /** Opens "Notes from a recording" for this call: number, name, lookupKey, call time, incoming. */
    onMinutes: (number: String, name: String, lookupKey: String?, date: Long, incoming: Boolean) -> Unit = { _, _, _, _, _ -> },
    onConversations: ((number: String, name: String, lookupKey: String?) -> Unit)? = null,
    /** Shown only when the call assistant is on. */
    onAskAssistant: ((number: String, name: String) -> Unit)? = null,
    vm: CallDetailsViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val aiBrief by vm.aiBrief.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val launcher = rememberCallLauncher()
    val listState = rememberLazyListState()
    var simSheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val colors = DialerTheme.colors
    fun toast(r: Int) = Toast.makeText(context, r, Toast.LENGTH_SHORT).show()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(60.dp)) }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ContactAvatar(s.contact?.displayName, s.contact?.photoUri ?: s.contact?.thumbnailUri, s.contact?.lookupKey ?: s.number, 96.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(s.title, style = DialerTheme.typography.title, color = colors.textPrimary, textAlign = TextAlign.Center)
                    if (!s.isPrivate && s.contact != null) Text(s.formattedNumber, style = DialerTheme.typography.callout, color = colors.textSecondary)
                    s.subtitle?.let { Text(it, style = DialerTheme.typography.footnote, color = colors.textSecondary) }
                    if (s.isBlocked) Text(stringResource(R.string.blocked_done), style = DialerTheme.typography.footnote, color = colors.danger)
                }
            }
            if (!s.isPrivate) item {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CapsuleAction(DialerIcons.Call, stringResource(R.string.call), { launcher.call(CallRequest(s.number, s.contact?.lookupKey)) }, Modifier.weight(1f))
                    CapsuleAction(DialerIcons.Message, stringResource(R.string.message), {
                        runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", s.number, null))) }
                    }, Modifier.weight(1f))
                    val contactKey = s.contact?.lookupKey
                    if (contactKey != null) CapsuleAction(DialerIcons.Person, stringResource(R.string.open_in_contacts), { onOpenContact(contactKey) }, Modifier.weight(1f))
                    else CapsuleAction(DialerIcons.PersonAdd, stringResource(R.string.add_to_contacts), { onAddContact(s.number) }, Modifier.weight(1f))
                }
            }
            if (!s.isPrivate && s.entries.isNotEmpty()) item(key = "ai_brief") { com.gitdailer.core.ui.AiBriefCard(aiBrief, vm::summarise) }
            item { SectionHeader(stringResource(R.string.history)) }
            item {
                GroupedSection {
                    s.entries.forEachIndexed { i, e ->
                        val sim = vm.simFor(e)
                        DialerRow(
                            title = Formatters.typeLabel(context, e.type),
                            titleColor = if (e.type == CallType.MISSED) colors.missed else colors.textPrimary,
                            leading = { Icon(Formatters.typeIcon(e.type), null, tint = Formatters.typeTint(e.type)) },
                            subtitle = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    sim?.let { SimBadge(it, 14); Spacer(Modifier.width(4.dp)) }
                                    val extras = listOfNotNull(
                                        Formatters.relativeDay(context, e.date) + " · " + Formatters.time(context, e.date),
                                        if (e.isWifi) stringResource(R.string.feature_wifi) else null,
                                        if (e.isHdAudio) stringResource(R.string.feature_hd) else null,
                                        if (e.isVideo) stringResource(R.string.feature_video) else null,
                                    ).joinToString(" · ")
                                    Text(extras, style = DialerTheme.typography.footnote, color = colors.textSecondary)
                                }
                            },
                            trailing = {
                                val d = if (e.durationSeconds > 0) Formatters.duration(context, e.durationSeconds)
                                else if (e.type == CallType.OUTGOING) stringResource(R.string.not_answered_short) else ""
                                Text(d, style = DialerTheme.typography.footnote, color = colors.textSecondary)
                            },
                        )
                        if (i < s.entries.lastIndex) RowSeparator(inset = 56.dp)
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
            item {
                GroupedSection {
                    if (s.sims.isNotEmpty() && !s.isPrivate) {
                        SettingsNavRow(stringResource(R.string.sim_preference), { simSheet = true }, icon = DialerIcons.Sim,
                            value = s.sims.firstOrNull { it.key == s.simPreference }?.label ?: stringResource(R.string.sim_preference_auto))
                        RowSeparator(inset = 64.dp)
                    }
                    val talked = s.entries.firstOrNull { it.durationSeconds > 0 }
                    if (!s.isPrivate && talked != null) {
                        SettingsNavRow(stringResource(R.string.minutes_open), {
                            onMinutes(s.number, s.contact?.displayName ?: s.title, s.contact?.takeUnless { it.isWork }?.lookupKey, talked.date,
                                talked.type == com.gitdailer.core.model.CallType.INCOMING || talked.type == com.gitdailer.core.model.CallType.ANSWERED_EXTERNALLY)
                        }, icon = DialerIcons.Note)
                        RowSeparator(inset = 64.dp)
                    }
                    if (!s.isPrivate && onAskAssistant != null) {
                        SettingsNavRow(stringResource(R.string.calls_ask_assistant), { onAskAssistant(s.number, s.contact?.displayName ?: s.title) }, icon = DialerIcons.Sparkle)
                        RowSeparator(inset = 64.dp)
                    }
                    if (!s.isPrivate && onConversations != null) {
                        SettingsNavRow(stringResource(R.string.conversations_open), {
                            onConversations(s.number, s.contact?.displayName ?: s.title, s.contact?.takeUnless { it.isWork }?.lookupKey)
                        }, icon = DialerIcons.Mic)
                        RowSeparator(inset = 64.dp)
                    }
                    if (!s.isPrivate) {
                        SettingsNavRow(stringResource(R.string.copy_number), {
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("number", s.number))
                            toast(R.string.copied)
                        }, icon = DialerIcons.Copy)
                        RowSeparator(inset = 64.dp)
                    }
                    if (!s.isPrivate && s.canBlock) {
                        if (s.isBlocked) {
                            SettingsNavRow(stringResource(R.string.unblock_number), { vm.unblock { if (it) toast(R.string.unblocked_done) } }, icon = DialerIcons.Blocked)
                        } else {
                            SettingsNavRow(stringResource(R.string.block_number), { vm.block(false) { toast(if (it) R.string.blocked_done else R.string.block_unavailable) } }, icon = DialerIcons.Blocked, destructive = true)
                            if (s.contact == null) {
                                RowSeparator(inset = 64.dp)
                                SettingsNavRow(stringResource(R.string.report_spam), { vm.block(true) { toast(if (it) R.string.blocked_done else R.string.block_unavailable) } }, icon = DialerIcons.Shield, destructive = true)
                            }
                        }
                        RowSeparator(inset = 64.dp)
                    }
                    SettingsNavRow(stringResource(R.string.delete_from_history), { confirmDelete = true }, icon = DialerIcons.Delete, destructive = true)
                }
            }
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) }
        }
        CollapsingGlassBar(
            title = s.title, listState = listState,
            navigation = { BareIconButton(DialerIcons.Back, stringResource(R.string.back), onBack) },
        )
    }

    if (simSheet) {
        ActionSheet(stringResource(R.string.sim_preference), null, buildList {
            add(SheetAction(stringResource(R.string.sim_preference_auto), DialerIcons.Sim) { vm.setSimPreference(null) })
            s.sims.forEach { sim -> add(SheetAction(sim.label, DialerIcons.Sim) { vm.setSimPreference(sim.key) }) }
        }) { simSheet = false }
    }

    if (confirmDelete) {
        val count = s.entries.size
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(pluralStringResource(R.plurals.calls_details_delete_confirm, count, count)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteAll(onBack) }) { Text(stringResource(R.string.delete), color = DialerTheme.colors.danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
