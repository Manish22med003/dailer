package com.gitdailer.feature.settings

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.theme.DialerTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BannerTone
import com.gitdailer.core.designsystem.component.Banner
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.CollapsingGlassBar
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.LargeTitle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SettingsIcon
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.SupportAgent

enum class SettingsPage {
    HOME, APPEARANCE, CALLING, QUICK_RESPONSES, PROTECTION, REMINDERS, DUPLICATES, BACKUP,
    PERMISSIONS, DIAGNOSTICS, NETWORK, ABOUT, LICENCES, SMART, SUPPORT, PRO, APP_CALLS, ACCOUNT, SAFETY,
}

/**
 * Settings root. Sub-pages are a saveable in-module back stack so the app's navigation graph only
 * needs one destination. [start] opens directly on a page (e.g. from a "Manage rules" shortcut).
 */
@Composable
fun SettingsScreen(
    appVersion: String,
    onBack: () -> Unit,
    start: SettingsPage = SettingsPage.HOME,
    onOpenConversations: (() -> Unit)? = null,
    onOpenAssistant: (() -> Unit)? = null,
) {
    val stack = rememberSaveable(saver = listSaver(save = { s -> s.map { it.name } }, restore = { l -> mutableStateListOf(*l.map(SettingsPage::valueOf).toTypedArray()) })) {
        mutableStateListOf(start)
    }
    val pop: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onBack() }
    val push: (SettingsPage) -> Unit = { stack.add(it) }
    BackHandler(onBack = pop)

    AnimatedContent(stack.last(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "settingsPage") { page ->
        when (page) {
            SettingsPage.HOME -> SettingsHome(pop, push, onOpenConversations, onOpenAssistant)
            SettingsPage.APPEARANCE -> AppearancePage(pop)
            SettingsPage.CALLING -> CallingPage(pop)
            SettingsPage.NETWORK -> NetworkPage(pop)
            SettingsPage.QUICK_RESPONSES -> QuickResponsesPage(pop)
            SettingsPage.PROTECTION -> ProtectionPage(pop)
            SettingsPage.REMINDERS -> RemindersPage(pop)
            SettingsPage.DUPLICATES -> DuplicatesPage(pop)
            SettingsPage.BACKUP -> BackupPage(pop, appVersion)
            SettingsPage.PERMISSIONS -> PermissionsPage(pop)
            SettingsPage.DIAGNOSTICS -> DiagnosticsPage(pop, appVersion)
            SettingsPage.ABOUT -> AboutPage(pop, appVersion, onLicences = { push(SettingsPage.LICENCES) }, onDiagnostics = { push(SettingsPage.DIAGNOSTICS) })
            SettingsPage.LICENCES -> LicencesPage(pop)
            SettingsPage.SMART -> SmartPage(pop)
            SettingsPage.SUPPORT -> SupportPage(pop, push)
            SettingsPage.PRO -> ProPage(pop)
            SettingsPage.APP_CALLS -> AppCallsPage(pop)
            SettingsPage.ACCOUNT -> AccountPage(pop, onPro = { push(SettingsPage.PRO) })
            SettingsPage.SAFETY -> SafetyPage(pop)
        }
    }
}

/** Shared page frame: large title that collapses into a glass bar with a back button. */
@Composable
internal fun SettingsPageFrame(title: String, onBack: () -> Unit, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}, content: LazyListScope.() -> Unit) {
    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(52.dp)) }
            item { LargeTitle(title, actions = actions) }
            content()
            item { Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) }
        }
        CollapsingGlassBar(
            title = title, listState = listState,
            navigation = { BareIconButton(DialerIcons.Back, stringResource(R.string.back), onBack) },
        )
    }
}

internal val SettingsGreen = Color(0xFF34C759)
internal val SettingsBlue = Color(0xFF0A84FF)
internal val SettingsRed = Color(0xFFFF453A)
internal val SettingsOrange = Color(0xFFFF9F0A)
internal val SettingsPurple = Color(0xFFBF5AF2)
internal val SettingsGray = Color(0xFF8E8E93)
internal val SettingsTeal = Color(0xFF30B0C7)
internal val SettingsIndigo = Color(0xFF5E5CE6)

@Composable
private fun SettingsHome(onBack: () -> Unit, open: (SettingsPage) -> Unit, onOpenConversations: (() -> Unit)? = null, onOpenAssistant: (() -> Unit)? = null) {
    val vm: SettingsViewModel = hiltViewModel()
    val roleHeld by vm.roleHeld.collectAsStateWithLifecycle()
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.refreshRole() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshRole() }

    SettingsPageFrame(stringResource(R.string.settings), onBack) {
        // Only shown when action is needed; nothing to say when Git Dailer is already the phone app.
        if (!roleHeld) item {
            run {
                val intent = vm.roleRequestIntent()
                if (intent != null) {
                    Banner(
                        DialerIcons.Warning, stringResource(R.string.default_app_missing), tone = BannerTone.Warning,
                        actionLabel = stringResource(R.string.default_app_set),
                        onAction = { try { roleLauncher.launch(intent) } catch (_: ActivityNotFoundException) { } },
                    )
                } else {
                    Banner(DialerIcons.Info, stringResource(R.string.default_app_unavailable), tone = BannerTone.Warning)
                }
            }
        }
        item { AccountRow(onOpen = { open(SettingsPage.ACCOUNT) }) }
        item { SectionHeader(stringResource(R.string.section_general)) }
        item {
            GroupedSection {
                SettingsNavRow(stringResource(R.string.appearance), { open(SettingsPage.APPEARANCE) }, DialerIcons.Palette, SettingsIndigo)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.settings_calling), { open(SettingsPage.CALLING) }, DialerIcons.Call, SettingsGreen)
                com.gitdailer.core.designsystem.component.RowSeparator(inset = 64.dp)
                // Owner, 26 Dec 2026: the app's own ringtones. Picking one adds it to the phone's ringtones and opens
                // the phone's ringtone list, where it is under "On this device" (the phone itself decides its ringtone).
                var tones by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                val toneContext = androidx.compose.ui.platform.LocalContext.current
                SettingsNavRow(stringResource(R.string.settings_ringtones), { tones = true }, DialerIcons.Bell, SettingsOrange)
                if (tones) com.gitdailer.core.ui.RingtoneSheet(
                    current = null,
                    onPick = { uri ->
                        if (uri != null) android.widget.Toast.makeText(toneContext, R.string.settings_ringtone_added, android.widget.Toast.LENGTH_LONG).show()
                        runCatching { toneContext.startActivity(android.content.Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
                    },
                    onMore = { runCatching { toneContext.startActivity(android.content.Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) } },
                    onDismiss = { tones = false },
                )
                RowSeparator(inset = 60.dp)
                run {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    var access by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.gitdailer.data.local.AppCallLinks.hasAccess(ctx)) }
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = com.gitdailer.data.local.AppCallLinks.hasAccess(ctx) }
                    SettingsNavRow(stringResource(R.string.app_calls_nav), { open(SettingsPage.APP_CALLS) }, DialerIcons.Recents, SettingsIndigo,
                        value = stringResource(if (access) R.string.app_calls_access_on else R.string.app_calls_access_off_short))
                }
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.network_title), { open(SettingsPage.NETWORK) }, DialerIcons.Sim, SettingsTeal)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.quick_responses), { open(SettingsPage.QUICK_RESPONSES) }, DialerIcons.Message, SettingsBlue)
                onOpenAssistant?.let {
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.settings_call_assistant), it, DialerIcons.Sparkle, SettingsPurple)
                }
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.protection), { open(SettingsPage.PROTECTION) }, DialerIcons.Shield, SettingsRed)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.safety_title), { open(SettingsPage.SAFETY) }, DialerIcons.Warning, SettingsOrange)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.smart_features), { open(SettingsPage.SMART) }, DialerIcons.Sparkle, SettingsIndigo)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.reminders), { open(SettingsPage.REMINDERS) }, Icons.Rounded.Alarm, SettingsOrange)
                if (onOpenConversations != null) {
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.settings_conversations), onOpenConversations, DialerIcons.Mic, SettingsTeal)
                }
            }
        }
        item { SectionHeader(stringResource(R.string.section_data)) }
        item {
            GroupedSection {
                SettingsNavRow(stringResource(R.string.duplicates), { open(SettingsPage.DUPLICATES) }, Icons.Rounded.Group, SettingsTeal)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.backup), { open(SettingsPage.BACKUP) }, Icons.Rounded.CloudUpload, SettingsBlue)
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
        item {
            GroupedSection {
                SettingsNavRow(stringResource(R.string.section_support), { open(SettingsPage.SUPPORT) }, Icons.Rounded.SupportAgent, SettingsGray)
            }
        }
    }
}

@Composable
private fun SupportPage(onBack: () -> Unit, open: (SettingsPage) -> Unit) {
    val vm: SettingsViewModel = hiltViewModel()
    SettingsPageFrame(stringResource(R.string.section_support), onBack) {
        item {
            GroupedSection {
                // 1.4: opens the first-run guided setup again (default app, access, other apps, sign-in, AI).
                SettingsNavRow(stringResource(R.string.setup_guide), { vm.runSetupGuide() }, DialerIcons.Sparkle, SettingsIndigo,
                    info = stringResource(R.string.setup_guide_sub))
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.permissions), { open(SettingsPage.PERMISSIONS) }, Icons.Rounded.Key, SettingsGray)
                RowSeparator(inset = 60.dp)
                run {
                    // Owner, 26 Dec 2026: the switch sits here, one level up; the report itself is under About.
                    val b by vm.behaviour.collectAsStateWithLifecycle()
                    SettingsToggleRow(stringResource(R.string.diagnostics_share_toggle), b.shareDiagnostics, { v -> vm.behaviour { it.copy(shareDiagnostics = v) } },
                        icon = Icons.Rounded.BugReport, iconTint = SettingsGray, info = stringResource(R.string.diagnostics_share_info))
                }
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.about), { open(SettingsPage.ABOUT) }, DialerIcons.Info, SettingsGray)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.licences), { open(SettingsPage.LICENCES) }, Icons.Rounded.Code, SettingsGray)
            }
        }
    }
}

/** Settings home: your name (or "Not signed in"); tapping it opens the Account page. */
@Composable
private fun AccountRow(onOpen: () -> Unit) {
    val vm: AccountViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    val account by vm.account.collectAsStateWithLifecycle()
    Column {
        SectionHeader(stringResource(R.string.account_title))
        GroupedSection {
            val a = account
            SettingsNavRow(a?.let { it.name ?: it.email } ?: stringResource(R.string.account_title), onOpen, DialerIcons.Contacts, SettingsBlue,
                subtitle = a?.email ?: stringResource(R.string.account_not_signed))
        }
    }
}

/**
 * Settings → Account: Pro features, sign in / sign out, "Delete my Git Dailer data" and the
 * request to delete the account on the developer's website. Calling never needs an account.
 */
@Composable
private fun AccountPage(onBack: () -> Unit, onPro: () -> Unit) {
    val vm: AccountViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    val account by vm.account.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var confirmOut by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var confirmDelete by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val deleting by vm.deleting.collectAsStateWithLifecycle()
    val proUntil by vm.proFreeUntil.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(message) {
        message?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show(); vm.consumeMessage() }
    }
    if (confirmOut) account?.let { a ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmOut = false },
            title = { androidx.compose.material3.Text(stringResource(R.string.account_sign_out)) },
            text = { androidx.compose.material3.Text(stringResource(R.string.account_sign_out_body, a.email)) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmOut = false; vm.signOut(context) }) { androidx.compose.material3.Text(stringResource(R.string.account_sign_out)) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmOut = false }) { androidx.compose.material3.Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDelete) account?.let { a ->
        var alsoDrive by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { androidx.compose.material3.Text(stringResource(R.string.account_delete)) },
            text = {
                Column {
                    androidx.compose.material3.Text(stringResource(R.string.account_delete_body, a.email))
                    if (vm.hasDrive) {
                        androidx.compose.foundation.layout.Row(
                            androidx.compose.ui.Modifier.fillMaxWidth().padding(top = 12.dp)
                                .clickable(role = androidx.compose.ui.semantics.Role.Checkbox) { alsoDrive = !alsoDrive },
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(alsoDrive, null)
                            androidx.compose.material3.Text(stringResource(R.string.account_delete_drive))
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteMyData(context, alsoDrive)
                }) { androidx.compose.material3.Text(stringResource(R.string.account_delete), color = DialerTheme.colors.danger) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { androidx.compose.material3.Text(stringResource(R.string.cancel)) } },
        )
    }
    SettingsPageFrame(stringResource(R.string.account_title), onBack, actions = {
        // Owner, 26 Dec 2026: sign out is an icon at the top right, not a row.
        if (account != null) BareIconButton(DialerIcons.SignOut, stringResource(R.string.account_sign_out), { confirmOut = true })
    }) {
        val a = account
        item {
            Column {
                SectionHeader(stringResource(R.string.account_section_signin))
                GroupedSection {
                    if (a == null) {
                        SettingsNavRow(stringResource(R.string.account_continue), { (context as? android.app.Activity)?.let(vm::signIn) },
                            DialerIcons.Contacts, SettingsBlue)
                    } else {
                        com.gitdailer.core.designsystem.component.SettingsInfoRow(a.name ?: a.email, DialerIcons.Contacts, SettingsBlue, subtitle = a.email)
                    }
                }
            }
        }
        item {
            Column {
                SectionHeader(stringResource(R.string.account_section_pro))
                GroupedSection {
                    val date = proUntil?.let { until ->
                        androidx.compose.runtime.remember(until) {
                            java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(until))
                        }
                    }
                    SettingsNavRow(stringResource(R.string.account_pro_features), onPro, DialerIcons.Sparkle, SettingsIndigo, value = date)
                }
            }
        }
        item {
            Column {
                SectionHeader(stringResource(R.string.account_section_data))
                GroupedSection {
                    SettingsNavRow(stringResource(if (deleting) R.string.account_deleting else R.string.account_delete),
                        { if (deleting) Unit else if (a == null) android.widget.Toast.makeText(context, R.string.account_delete_need_signin, android.widget.Toast.LENGTH_LONG).show() else confirmDelete = true },
                        DialerIcons.Delete, DialerTheme.colors.danger)
                    RowSeparator(inset = 16.dp)
                    SettingsNavRow(stringResource(R.string.account_delete_giantrock), {
                        com.gitdailer.core.common.Links.open(context, com.gitdailer.core.common.Links.DELETE_ACCOUNT)
                    }, DialerIcons.Info, SettingsBlue)
                }
            }
        }
    }
}

/** What Pro is, until when it is free, and what stays free forever. No purchase in 1.0.0. */
@Composable
private fun ProPage(onBack: () -> Unit) {
    val vm: AccountViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    val until by vm.proFreeUntil.collectAsStateWithLifecycle()
    val date = until?.let { java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(java.util.Date(it)) }
    ProPageContent(date, onBack)
}

/** Stateless body of the Pro page, so it can be rendered in tests. */
@Composable
internal fun ProPageContent(date: String?, onBack: () -> Unit) {
    val colors = DialerTheme.colors
    SettingsPageFrame(stringResource(R.string.pro_title), onBack) {
        item {
            // Status card: aligned with the grouped cards below instead of a bare headline at the screen edge.
            GroupedSection {
                androidx.compose.foundation.layout.Row(
                    androidx.compose.ui.Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    SettingsIcon(DialerIcons.Check, SettingsGreen)
                    androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.width(14.dp))
                    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.weight(1f)) {
                        androidx.compose.material3.Text(
                            stringResource(R.string.pro_active),
                            style = DialerTheme.typography.headline, color = colors.textPrimary,
                        )
                        androidx.compose.material3.Text(
                            if (date != null) stringResource(R.string.pro_free_for_you, date) else stringResource(R.string.pro_free_first_year),
                            style = DialerTheme.typography.footnote, color = colors.textSecondary,
                        )
                    }
                }
            }
        }
        item { SectionHeader(stringResource(R.string.pro_includes)) }
        item {
            GroupedSection {
                val rows = listOf(
                    Triple(R.string.pro_inc_ai, DialerIcons.Sparkle, SettingsPurple),
                    Triple(R.string.pro_inc_drive, DialerIcons.Backup, SettingsBlue),
                    Triple(R.string.pro_inc_stats, DialerIcons.Dashboard, SettingsOrange),
                    Triple(R.string.pro_inc_cards, DialerIcons.Person, SettingsGreen),
                    Triple(R.string.pro_inc_minutes, DialerIcons.Note, SettingsIndigo),
                )
                rows.forEachIndexed { i, (title, icon, tint) ->
                    com.gitdailer.core.designsystem.component.DialerRow(
                        stringResource(title),
                        leading = { SettingsIcon(icon, tint) },
                        titleMaxLines = 3,
                    )
                    if (i < rows.lastIndex) RowSeparator(inset = 16.dp + 28.dp + 14.dp)
                }
            }
        }
        item { SectionHeader(stringResource(R.string.pro_free_forever_title)) }
        item {
            GroupedSection {
                com.gitdailer.core.designsystem.component.DialerRow(
                    stringResource(R.string.pro_free_forever),
                    leading = { SettingsIcon(DialerIcons.Call, SettingsGray) },
                    titleMaxLines = 3,
                )
            }
        }
        item { Footnote(stringResource(R.string.pro_after)) }
    }
}
