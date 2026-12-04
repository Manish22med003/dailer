package com.gitdailer.phone

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gitdailer.core.designsystem.component.GlassNavigationBar
import com.gitdailer.core.designsystem.component.NavItem
import com.gitdailer.core.designsystem.glass.GlassScaffold
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.designsystem.theme.GitDailerTheme
import com.gitdailer.feature.calls.details.CallDetailsScreen
import com.gitdailer.feature.calls.favourites.FavouritesScreen
import com.gitdailer.feature.calls.keypad.KeypadScreen
import com.gitdailer.feature.calls.recents.RecentsScreen
import com.gitdailer.feature.calls.stats.StatsScreen
import com.gitdailer.feature.contacts.detail.ContactDetailScreen
import com.gitdailer.feature.contacts.editor.ContactEditorScreen
import com.gitdailer.feature.contacts.list.ContactsListScreen
import com.gitdailer.feature.incall.InCallActivity
import com.gitdailer.feature.settings.SettingsScreen
import com.gitdailer.telecom.core.CallDuration
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val launches = MutableStateFlow<LaunchRequest>(LaunchRequest.None)
    @javax.inject.Inject lateinit var googleBackup: com.gitdailer.feature.settings.backup.GoogleAutoBackup
    @javax.inject.Inject lateinit var wear: WearBridge

    /** Leaving the app is when settings, notes and rules have settled: refresh the Android backup snapshot. */
    override fun onStart() {
        super.onStart()
        HistoryLock.onStart()
    }

    override fun onStop() {
        super.onStop()
        HistoryLock.onStop()
        runCatching { googleBackup.refresh(BuildConfig.VERSION_NAME) }
        runCatching { FavouritesWidget.refresh(this) }
        runCatching { wear.push() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) launches.value = LaunchIntentParser.parse(intent)
        setContent {
            val vm: MainViewModel = hiltViewModel()
            val appearance by vm.appearance.collectAsStateWithLifecycle()
            val onboarded by vm.onboardingDone.collectAsStateWithLifecycle()
            androidx.lifecycle.compose.LifecycleResumeEffect(vm) { vm.syncArchive(); onPauseOrDispose { } }
            val look = appearance ?: return@setContent // DataStore loads in a few ms; window background shows meanwhile
            GitDailerTheme(look) {
                Box(Modifier.fillMaxSize().background(DialerTheme.colors.background)) {
                    when (onboarded) {
                        null -> Unit
                        false -> OnboardingScreen(vm) { }
                        true -> AppNavigation(vm, launches.collectAsStateWithLifecycle().value) { launches.value = LaunchRequest.None }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launches.value = LaunchIntentParser.parse(intent)
    }

    companion object {
        const val ACTION_SHOW_RECENTS = "com.gitdailer.phone.action.SHOW_RECENTS"
        const val ACTION_AFTER_CALL_NOTE = "com.gitdailer.phone.action.AFTER_CALL_NOTE"
        const val ACTION_OPEN_CONTACT = "com.gitdailer.phone.action.OPEN_CONTACT"
        const val EXTRA_NUMBER = "number"
        const val EXTRA_NAME = "name"
        const val EXTRA_LOOKUP_KEY = "lookup_key"
        const val EXTRA_ENDED_AT = "ended_at"
        const val EXTRA_VOICE = "voice"
    }
}

private object Routes {
    const val HOME = "home"
    const val CONTACT = "contact/{lookupKey}"
    const val DETAILS = "callDetails/{ids}"
    const val EDITOR = "editor?lookupKey={lookupKey}&number={number}"
    const val SETTINGS = "settings"
    const val STATS = "stats"
    const val MINUTES = "minutes?number={number}&name={name}&lookupKey={lookupKey}&date={date}&incoming={incoming}&uri={uri}"
    fun minutes(number: String? = null, name: String? = null, lookupKey: String? = null, date: Long = 0, incoming: Boolean? = null, uri: String? = null) =
        "minutes?number=${Uri.encode(number.orEmpty())}&name=${Uri.encode(name.orEmpty())}&lookupKey=${Uri.encode(lookupKey.orEmpty())}" +
            "&date=$date&incoming=${incoming?.toString().orEmpty()}&uri=${Uri.encode(uri.orEmpty())}"
    const val CARD = "callingCard/{lookupKey}"
    fun card(lookupKey: String) = "callingCard/${Uri.encode(lookupKey)}"
    const val NOTE = "afterCallNote?number={number}&name={name}&lookupKey={lookupKey}&endedAt={endedAt}&voice={voice}"
    fun note(r: LaunchRequest.AfterCallNote) = "afterCallNote?number=${Uri.encode(r.number)}&name=${Uri.encode(r.name.orEmpty())}" +
        "&lookupKey=${Uri.encode(r.lookupKey)}&endedAt=${r.endedAt}&voice=${r.voice}"
    fun contact(lookupKey: String) = "contact/${Uri.encode(lookupKey)}"
    fun details(ids: List<Long>) = "callDetails/${ids.joinToString(",")}"
    fun editor(lookupKey: String? = null, number: String? = null) = buildString {
        append("editor")
        val params = listOfNotNull(lookupKey?.let { "lookupKey=${Uri.encode(it)}" }, number?.let { "number=${Uri.encode(it)}" })
        if (params.isNotEmpty()) append("?").append(params.joinToString("&"))
    }
}

private enum class Tab { FAVOURITES, RECENTS, CONTACTS, KEYPAD }

@Composable
private fun AppNavigation(vm: MainViewModel, launch: LaunchRequest, onLaunchHandled: () -> Unit) {
    val nav = rememberNavController()
    var tab by rememberSaveable { mutableStateOf(Tab.KEYPAD) }
    var prefill by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(launch) {
        when (launch) {
            is LaunchRequest.Dial -> { tab = Tab.KEYPAD; prefill = launch.number; nav.popBackStack(Routes.HOME, inclusive = false) }
            LaunchRequest.ShowRecents -> { tab = Tab.RECENTS; nav.popBackStack(Routes.HOME, inclusive = false) }
            is LaunchRequest.OpenContact -> { nav.popBackStack(Routes.HOME, inclusive = false); nav.navigate(Routes.contact(launch.lookupKey)) }
            is LaunchRequest.AfterCallNote -> { nav.popBackStack(Routes.HOME, inclusive = false); nav.navigate(Routes.note(launch)) }
            is LaunchRequest.Minutes -> { nav.popBackStack(Routes.HOME, inclusive = false); nav.navigate(Routes.minutes(uri = launch.uri)) }
            LaunchRequest.None -> return@LaunchedEffect
        }
        onLaunchHandled()
    }

    Box(Modifier.fillMaxSize()) {
        val historyLocked by vm.historyLock.collectAsStateWithLifecycle()
        NavHost(nav, startDestination = Routes.HOME) {
            composable(Routes.HOME) {
                Home(tab, onTab = { tab = it }, prefill = prefill, onPrefillConsumed = { prefill = null }, nav = nav, historyLocked = historyLocked)
            }
            composable(Routes.CONTACT, arguments = listOf(navArgument("lookupKey") { type = NavType.StringType })) {
                ContactDetailScreen(
                    onBack = { nav.popBackStack() }, onEdit = { nav.navigate(Routes.editor(lookupKey = it)) },
                    onCallingCard = { nav.navigate(Routes.card(it)) },
                )
            }
            composable(Routes.CARD, arguments = listOf(navArgument("lookupKey") { type = NavType.StringType })) {
                com.gitdailer.feature.contacts.card.CallingCardScreen(onClose = { nav.popBackStack() })
            }
            composable(Routes.DETAILS, arguments = listOf(navArgument("ids") { type = NavType.StringType })) {
                HistoryGate(historyLocked) {
                    CallDetailsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenContact = { nav.navigate(Routes.contact(it)) },
                        onAddContact = { nav.navigate(Routes.editor(number = it)) },
                        onMinutes = { n, name, key, date, incoming -> nav.navigate(Routes.minutes(n, name, key, date, incoming)) },
                    )
                }
            }
            composable(
                Routes.EDITOR,
                arguments = listOf(
                    navArgument("lookupKey") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("number") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) {
                ContactEditorScreen(
                    onClose = { nav.popBackStack() }, onSaved = { nav.popBackStack() },
                    onOpenContact = { key -> nav.popBackStack(); nav.navigate(Routes.contact(key)) },
                )
            }
            composable(
                Routes.MINUTES,
                arguments = listOf("number", "name", "lookupKey", "date", "incoming", "uri").map { n ->
                    navArgument(n) { type = NavType.StringType; nullable = true; defaultValue = null }
                },
            ) {
                com.gitdailer.feature.calls.minutes.MinutesScreen(onClose = { nav.popBackStack() })
            }
            composable(Routes.STATS) {
                HistoryGate(historyLocked) {
                    StatsScreen(onBack = { nav.popBackStack() }, onOpenContact = { nav.navigate(Routes.contact(it)) })
                }
            }
            composable(
                Routes.NOTE,
                arguments = listOf("number", "name", "lookupKey", "endedAt", "voice").map { n ->
                    navArgument(n) { type = NavType.StringType; nullable = true; defaultValue = null }
                },
            ) {
                com.gitdailer.feature.calls.note.AfterCallNoteScreen(onClose = { nav.popBackStack() })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(appVersion = BuildConfig.VERSION_NAME, onBack = { nav.popBackStack() })
            }
        }
        OngoingCallPill(vm)
    }
}

@Composable
private fun Home(tab: Tab, onTab: (Tab) -> Unit, prefill: String?, onPrefillConsumed: () -> Unit, nav: NavHostController, historyLocked: Boolean) {
    val navBarHeight = 74.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val padding = PaddingValues(bottom = navBarHeight)
    val openContact: (String) -> Unit = { nav.navigate(Routes.contact(it)) }
    val addContact: (String) -> Unit = { nav.navigate(Routes.editor(number = it)) }
    val openSettings: () -> Unit = { nav.navigate(Routes.SETTINGS) }
    val items = listOf(
        NavItem(Tab.FAVOURITES.name, stringResource(R.string.tab_favourites), DialerIcons.Favourites),
        NavItem(Tab.RECENTS.name, stringResource(R.string.tab_recents), DialerIcons.Recents),
        NavItem(Tab.CONTACTS.name, stringResource(R.string.tab_contacts), DialerIcons.Contacts),
        NavItem(Tab.KEYPAD.name, stringResource(R.string.tab_keypad), DialerIcons.Keypad),
    )
    GlassScaffold(
        modifier = Modifier.fillMaxSize(),
        background = {
            Box(Modifier.fillMaxSize().background(DialerTheme.colors.background)) {
                when (tab) {
                    Tab.FAVOURITES -> FavouritesScreen(padding, openContact)
                    Tab.RECENTS -> HistoryGate(historyLocked, padding) {
                        RecentsScreen(padding, onOpenDetails = { nav.navigate(Routes.details(it)) }, onOpenContact = openContact,
                            onAddContact = addContact, onOpenSettings = openSettings, onOpenStats = { nav.navigate(Routes.STATS) })
                    }
                    Tab.CONTACTS -> ContactsListScreen(padding, onOpenContact = openContact, onNewContact = { nav.navigate(Routes.editor()) }, onOpenSettings = openSettings)
                    Tab.KEYPAD -> KeypadScreen(prefill, onPrefillConsumed, onAddContact = addContact, onOpenContact = openContact, contentPadding = padding)
                }
            }
        },
        foreground = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                GlassNavigationBar(items, tab.name, onSelect = { onTab(Tab.valueOf(it)) })
            }
        },
    )
}

/**
 * Shown on every screen while a call is live, so the call is always one tap away. Calls from
 * other apps (WhatsApp, Teams…, only when they share them) are labelled and open their own app.
 */
@Composable
private fun OngoingCallPill(vm: MainViewModel) {
    val calls by vm.calls.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val primary = calls.primary?.takeIf { calls.hasCalls && !it.state.isIncomingRinging }
    val appCall = if (primary == null) calls.appCalls.firstOrNull() else null
    val appLabel = appCall?.let { vm.sources.labelOf(it.packageName) ?: it.packageName }
    AnimatedVisibility(primary != null || appCall != null, enter = slideInVertically { -it }, exit = slideOutVertically { -it }) {
        val colors = DialerTheme.colors
        val connectedAt = primary?.connectedAtMillis ?: appCall?.connectedAtMillis
        val elapsed by produceState(0L, connectedAt) {
            while (connectedAt != null) { value = (System.currentTimeMillis() - connectedAt) / 1000; delay(1000) }
        }
        val title = when {
            primary != null -> primary.displayName ?: stringResource(R.string.ongoing_call)
            else -> appCall?.displayName ?: stringResource(R.string.app_call, appLabel.orEmpty())
        }
        val trailing = when {
            appCall != null -> stringResource(R.string.app_call_open, appLabel.orEmpty())
            connectedAt != null -> CallDuration.format(elapsed)
            else -> stringResource(R.string.return_to_call)
        }
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(18.dp)).background(colors.accent)
                .clickable(role = Role.Button) {
                    val intent = if (appCall != null) vm.sources.launchIntent(appCall.packageName)
                    else Intent(context, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    intent?.let { runCatching { context.startActivity(it) } }
                }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(DialerIcons.Call, null, tint = colors.onAccent)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = colors.onAccent, style = DialerTheme.typography.headline, maxLines = 1)
                if (appCall != null && appCall.displayName != null) {
                    Text(stringResource(R.string.app_call, appLabel.orEmpty()), color = colors.onAccent, style = DialerTheme.typography.footnote, maxLines = 1)
                }
            }
            Text(trailing, color = colors.onAccent, style = DialerTheme.typography.callout)
        }
    }
}
