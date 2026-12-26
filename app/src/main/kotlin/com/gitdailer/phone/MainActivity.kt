package com.gitdailer.phone

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.runtime.remember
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
import com.gitdailer.data.memory.Source
import com.gitdailer.feature.memory.MemoryRoutes
import com.gitdailer.feature.memory.ui.AskScreen
import com.gitdailer.feature.memory.ui.ContactMemoryScreen
import com.gitdailer.feature.memory.ui.ConversationScreen
import com.gitdailer.feature.memory.ui.MemoryHomeScreen
import com.gitdailer.feature.memory.ui.MemoryImportScreen
import com.gitdailer.feature.memory.ui.MemorySettingsScreen
import com.gitdailer.feature.memory.ui.RecorderScreen
import com.gitdailer.feature.settings.SettingsScreen
import com.gitdailer.telecom.core.CallDuration
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val launches = MutableStateFlow<LaunchRequest>(LaunchRequest.None)
    private val updateRequired = MutableStateFlow(false)
    private val appUpdates by lazy { com.google.android.play.core.appupdate.AppUpdateManagerFactory.create(this) }
    private val updateLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode != RESULT_OK) updateRequired.value = true
    }

    /** Forced update check (Play installs only); see [UpdatePolicy]. */
    override fun onResume() {
        super.onResume()
        checkForUpdate()
    }

    private fun checkForUpdate() {
        if (!UpdatePolicy.appliesTo(BuildConfig.DEBUG, UpdatePolicy.installer(this))) return
        runCatching {
            appUpdates.appUpdateInfo.addOnSuccessListener { info ->
                if (UpdatePolicy.shouldForce(info.updateAvailability(), info.isUpdateTypeAllowed(UpdatePolicy.type))) {
                    val started = runCatching {
                        appUpdates.startUpdateFlowForResult(info, updateLauncher,
                            com.google.android.play.core.appupdate.AppUpdateOptions.defaultOptions(UpdatePolicy.type))
                    }.getOrDefault(false)
                    if (!started) updateRequired.value = true
                } else if (info.updateAvailability() == com.google.android.play.core.install.model.UpdateAvailability.UPDATE_NOT_AVAILABLE) {
                    updateRequired.value = false
                }
            }
        }
    }

    /** "Update" on the lock screen: Play's flow again, or the Play listing if that can't start. */
    private fun retryUpdate() {
        updateRequired.value = false
        runCatching {
            appUpdates.appUpdateInfo.addOnSuccessListener { info ->
                val started = UpdatePolicy.shouldForce(info.updateAvailability(), info.isUpdateTypeAllowed(UpdatePolicy.type)) && runCatching {
                    appUpdates.startUpdateFlowForResult(info, updateLauncher,
                        com.google.android.play.core.appupdate.AppUpdateOptions.defaultOptions(UpdatePolicy.type))
                }.getOrDefault(false)
                if (!started) { runCatching { startActivity(UpdatePolicy.playListing(this)) }; updateRequired.value = true }
            }.addOnFailureListener { runCatching { startActivity(UpdatePolicy.playListing(this)) }; updateRequired.value = true }
        }
    }
    @javax.inject.Inject lateinit var googleBackup: com.gitdailer.feature.settings.backup.GoogleAutoBackup
    @javax.inject.Inject lateinit var wear: WearBridge

    /** Leaving the app is when settings, notes and rules have settled: refresh the Android backup snapshot. */
    override fun onStart() {
        super.onStart()
        HistoryLock.onStart()
        com.gitdailer.feature.memory.ui.MemoryLock.onStart()
    }

    override fun onStop() {
        super.onStop()
        HistoryLock.onStop()
        com.gitdailer.feature.memory.ui.MemoryLock.onStop()
        runCatching { googleBackup.refresh(BuildConfig.VERSION_NAME) }
        runCatching { WidgetKit.refreshAll(this) }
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
                    val mustUpdate by updateRequired.collectAsStateWithLifecycle()
                    when {
                        mustUpdate -> { UpdateRequiredScreen(::retryUpdate); OngoingCallPill(vm) }
                        onboarded == null -> Unit
                        onboarded == false -> OnboardingScreen(vm) { }
                        else -> AppNavigation(vm, launches.collectAsStateWithLifecycle().value) { launches.value = LaunchRequest.None }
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
    const val INSIGHTS = "insights"
    const val ASSISTANT = "callAssistant"
    const val ASSISTANT_MESSAGES = "assistantMessages"
    const val ASSISTANT_PLANS = "assistantPlans"
    const val ASK_ASSISTANT = "askAssistant?to={to}&name={name}"
    fun askAssistant(to: String, name: String?) = "askAssistant?to=${Uri.encode(to)}&name=${Uri.encode(name.orEmpty())}"
    const val SCHEDULED = "assistantScheduled"
    const val WISHES = "assistantWishes"
    const val SCHEDULE = "assistantSchedule?id={id}&to={to}&name={name}"
    fun schedule(id: Long? = null, to: String? = null, name: String? = null) =
        "assistantSchedule?id=${id ?: ""}&to=${Uri.encode(to.orEmpty())}&name=${Uri.encode(name.orEmpty())}"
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
            // Shared audio goes into the encrypted conversation library (transcribed on the phone, matched to a call).
            is LaunchRequest.Minutes -> { nav.popBackStack(Routes.HOME, inclusive = false); nav.navigate(MemoryRoutes.import(launch.uri)) }
            LaunchRequest.AssistantMessages -> { nav.popBackStack(Routes.HOME, inclusive = false); nav.navigate(Routes.ASSISTANT_MESSAGES) }
            LaunchRequest.AssistantScheduled -> { nav.popBackStack(Routes.HOME, inclusive = false); nav.navigate(Routes.SCHEDULED) }
            LaunchRequest.None -> return@LaunchedEffect
        }
        onLaunchHandled()
    }

    Box(Modifier.fillMaxSize()) {
        val appContext = LocalContext.current.applicationContext
        val assistantOn by remember(appContext) {
            dagger.hilt.android.EntryPointAccessors.fromApplication(appContext, com.gitdailer.feature.assistant.AssistantEntryPoint::class.java)
                .assistantRepository().settings
        }.collectAsStateWithLifecycle(null)
        val askAssistant: ((String, String?) -> Unit)? = if (assistantOn?.enabled == true) { to, name -> nav.navigate(Routes.askAssistant(to, name)) } else null
        val historyLocked by vm.historyLock.collectAsStateWithLifecycle()
        val pro by vm.isPro.collectAsStateWithLifecycle()
        NavHost(nav, startDestination = Routes.HOME) {
            composable(Routes.HOME) {
                Home(tab, onTab = { tab = it }, prefill = prefill, onPrefillConsumed = { prefill = null }, nav = nav, historyLocked = historyLocked,
                    onAskAssistant = askAssistant)
                val askAppCalls by vm.askAppCalls.collectAsStateWithLifecycle()
                val ctx = androidx.compose.ui.platform.LocalContext.current
                if (askAppCalls && !com.gitdailer.data.local.AppCallLinks.hasAccess(ctx)) AppCallsAsk(
                    onAllow = {
                        vm.answeredAppCalls()
                        runCatching { ctx.startActivity(com.gitdailer.data.local.AppCallLinks.accessSettings(ctx).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    onNotNow = { vm.answeredAppCalls() },
                )
            }
            composable(Routes.CONTACT, arguments = listOf(navArgument("lookupKey") { type = NavType.StringType })) {
                ContactDetailScreen(
                    onBack = { nav.popBackStack() }, onEdit = { nav.navigate(Routes.editor(lookupKey = it)) },
                    onCallingCard = { nav.navigate(Routes.card(it)) },
                    onConversations = { key, name -> MemoryRoutes.contact(key, null, name)?.let(nav::navigate) },
                    onAskAssistant = askAssistant?.let { a -> { n, name -> a(n, name) } },
                )
            }
            composable(Routes.CARD, arguments = listOf(navArgument("lookupKey") { type = NavType.StringType })) {
                ProGate(pro) { com.gitdailer.feature.contacts.card.CallingCardScreen(onClose = { nav.popBackStack() }) }
            }
            composable(Routes.DETAILS, arguments = listOf(navArgument("ids") { type = NavType.StringType })) {
                HistoryGate(historyLocked) {
                    CallDetailsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenContact = { nav.navigate(Routes.contact(it)) },
                        onAddContact = { nav.navigate(Routes.editor(number = it)) },
                        onMinutes = { n, name, key, date, incoming -> nav.navigate(Routes.minutes(n, name, key, date, incoming)) },
                        onConversations = { n, name, key -> MemoryRoutes.contact(key, n, name)?.let(nav::navigate) },
                        onAskAssistant = askAssistant?.let { a -> { n, name -> a(n, name) } },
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
                ProGate(pro) { com.gitdailer.feature.calls.minutes.MinutesScreen(onClose = { nav.popBackStack() }) }
            }
            composable(Routes.INSIGHTS) {
                HistoryGate(historyLocked) {
                    // Insights and Call statistics are one screen with two tabs; statistics stay a Pro part.
                    com.gitdailer.feature.calls.insights.InsightsHubScreen(startTab = 0, statsAllowed = pro, onBack = { nav.popBackStack() }, onOpenContact = { nav.navigate(Routes.contact(it)) })
                }
            }
            composable(Routes.STATS) {
                ProGate(pro) {
                    HistoryGate(historyLocked) {
                        com.gitdailer.feature.calls.insights.InsightsHubScreen(startTab = 1, statsAllowed = true, onBack = { nav.popBackStack() }, onOpenContact = { nav.navigate(Routes.contact(it)) })
                    }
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
                SettingsScreen(appVersion = BuildConfig.VERSION_NAME, onBack = { nav.popBackStack() }, onOpenConversations = { nav.navigate(MemoryRoutes.HOME) },
                    onOpenAssistant = { nav.navigate(Routes.ASSISTANT) })
            }
            composable(Routes.ASSISTANT) {
                com.gitdailer.feature.assistant.CallAssistantScreen(onBack = { nav.popBackStack() }, onOpenMessages = { nav.navigate(Routes.ASSISTANT_MESSAGES) },
                    onOpenPlans = { nav.navigate(Routes.ASSISTANT_PLANS) },
                    onOpenScheduled = { nav.navigate(Routes.SCHEDULED) }, onOpenWishes = { nav.navigate(Routes.WISHES) })
            }
            composable(Routes.ASSISTANT_PLANS) {
                com.gitdailer.feature.assistant.AssistantPlansScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.ASK_ASSISTANT, arguments = listOf("to", "name").map { n ->
                navArgument(n) { type = NavType.StringType; nullable = true; defaultValue = null }
            }) {
                com.gitdailer.feature.assistant.AskAssistantCallScreen(onBack = { nav.popBackStack() },
                    onSchedule = { to, name -> nav.navigate(Routes.schedule(to = to, name = name)) })
            }
            // 1.4: scheduled assistant calls and birthday / anniversary wishes.
            composable(Routes.SCHEDULED) {
                com.gitdailer.feature.assistant.ScheduledCallsScreen(onBack = { nav.popBackStack() }, onNew = { nav.navigate(Routes.schedule()) },
                    onEdit = { nav.navigate(Routes.schedule(id = it)) }, onWishes = { nav.navigate(Routes.WISHES) })
            }
            composable(Routes.SCHEDULE, arguments = listOf("id", "to", "name").map { n ->
                navArgument(n) { type = NavType.StringType; nullable = true; defaultValue = null }
            }) {
                com.gitdailer.feature.assistant.ScheduleCallScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.WISHES) {
                com.gitdailer.feature.assistant.WishesScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.ASSISTANT_MESSAGES) {
                com.gitdailer.feature.assistant.AssistantMessagesScreen(onBack = { nav.popBackStack() })
            }
            memoryGraph(nav)
        }
        OngoingCallPill(vm)
    }
}

@Composable
private fun Home(tab: Tab, onTab: (Tab) -> Unit, prefill: String?, onPrefillConsumed: () -> Unit, nav: NavHostController, historyLocked: Boolean,
                 onAskAssistant: ((String, String?) -> Unit)? = null) {
    val navBarHeight = 74.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val padding = PaddingValues(bottom = navBarHeight)
    val openContact: (String) -> Unit = { nav.navigate(Routes.contact(it)) }
    val addContact: (String) -> Unit = { nav.navigate(Routes.editor(number = it)) }
    val openSettings: () -> Unit = { nav.navigate(Routes.SETTINGS) }
    val appContext = LocalContext.current.applicationContext
    val assistantUnread by remember(appContext) {
        dagger.hilt.android.EntryPointAccessors.fromApplication(appContext, com.gitdailer.feature.assistant.AssistantEntryPoint::class.java).assistantRepository().unreadCount
    }.collectAsStateWithLifecycle(0)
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
                            onAddContact = addContact, onOpenSettings = openSettings, onOpenStats = { nav.navigate(Routes.STATS) },
                            onOpenInsights = { nav.navigate(Routes.INSIGHTS) },
                            onOpenConversations = { nav.navigate(MemoryRoutes.HOME) },
                            assistantUnread = assistantUnread, onOpenAssistantMessages = { nav.navigate(Routes.ASSISTANT_MESSAGES) })
                    }
                    Tab.CONTACTS -> ContactsListScreen(padding, onOpenContact = openContact, onNewContact = { nav.navigate(Routes.editor()) }, onOpenSettings = openSettings)
                    Tab.KEYPAD -> KeypadScreen(prefill, onPrefillConsumed, onAddContact = addContact, onOpenContact = openContact, contentPadding = padding,
                        onAskAssistant = onAskAssistant?.let { a -> { n -> a(n, null) } })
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
internal fun OngoingCallPill(vm: MainViewModel) {
    val calls by vm.calls.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val primary = calls.primary?.takeIf { calls.hasCalls && !it.state.isIncomingRinging }
    val appCall = if (primary == null) calls.appCalls.firstOrNull() else null
    val appLabel = appCall?.let { vm.sources.labelOf(it.packageName) ?: it.packageName }
    val reduced = DialerTheme.motion.reduced
    AnimatedVisibility(
        primary != null || appCall != null,
        enter = slideInVertically { -it } + fadeIn() + scaleIn(initialScale = 0.85f),
        exit = slideOutVertically { -it } + fadeOut() + scaleOut(targetScale = 0.85f),
    ) {
        val connectedAt = primary?.connectedAtMillis ?: appCall?.connectedAtMillis
        val elapsed by produceState(0L, connectedAt) {
            while (connectedAt != null) { value = (System.currentTimeMillis() - connectedAt) / 1000; delay(1000) }
        }
        val held = primary?.state == com.gitdailer.telecom.core.CallState.HOLDING
        val talking = !held && connectedAt != null
        val title = when {
            primary != null -> primary.displayName ?: stringResource(R.string.ongoing_call)
            else -> appCall?.displayName ?: stringResource(R.string.app_call, appLabel.orEmpty())
        }
        val subtitle = when {
            appCall != null -> stringResource(R.string.app_call_open, appLabel.orEmpty())
            held -> stringResource(R.string.pill_on_hold)
            connectedAt == null -> stringResource(R.string.pill_calling)
            else -> stringResource(R.string.return_to_call)
        }
        val gradient = if (held) Brush.horizontalGradient(listOf(Color(0xFF8A6A1F), Color(0xFFC79A2E)))
        else Brush.horizontalGradient(listOf(Color(0xFF0E9F4F), Color(0xFF22C55E), Color(0xFF34D399)))
        // A soft glow that breathes while the call is live.
        val pulse = if (reduced || !talking) 0f else {
            val t = rememberInfiniteTransition(label = "pill")
            val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "glow")
            v
        }
        Box(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .shadow((6 + 8 * pulse).dp, CircleShape, ambientColor = Color(0xFF22C55E), spotColor = Color(0xFF22C55E))
                    .clip(CircleShape).background(gradient)
                    .border(1.dp, Color.White.copy(alpha = 0.18f + 0.12f * pulse), CircleShape)
                    .clickable(role = Role.Button) {
                        val intent = if (appCall != null) vm.sources.launchIntent(appCall.packageName)
                        else Intent(context, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        intent?.let { runCatching { context.startActivity(it) } }
                    }
                    .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                    Icon(DialerIcons.Call, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, style = DialerTheme.typography.headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, color = Color.White.copy(alpha = 0.85f), style = DialerTheme.typography.footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                VoiceWave(active = talking && !reduced, modifier = Modifier.height(22.dp))
                if (connectedAt != null) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        CallDuration.format(elapsed), color = Color.White,
                        style = DialerTheme.typography.callout.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }
    }
}

/** Five bars that move like a voice level meter; flat, short bars when the call is held or motion is reduced. */
@Composable
private fun VoiceWave(active: Boolean, modifier: Modifier = Modifier) {
    val bars = 5
    val heights = if (active) {
        val t = rememberInfiniteTransition(label = "wave")
        List(bars) { i ->
            val dur = listOf(520, 680, 450, 610, 560)[i]
            val v by t.animateFloat(
                0.25f, 1f,
                infiniteRepeatable(tween(dur, delayMillis = i * 90, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "bar$i",
            )
            v
        }
    } else List(bars) { listOf(0.35f, 0.6f, 0.45f, 0.6f, 0.35f)[it] }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        heights.forEach { h ->
            Box(Modifier.width(3.dp).fillMaxHeight(h).clip(CircleShape).background(Color.White.copy(alpha = 0.95f)))
        }
    }
}

/** Conversation memory: library, conversation, recorder, Ask, per-contact memory, settings, shared-audio import. */
private fun androidx.navigation.NavGraphBuilder.memoryGraph(nav: NavHostController) {
    val str = { n: String -> navArgument(n) { type = NavType.StringType; nullable = true; defaultValue = null } }
    composable(MemoryRoutes.HOME) {
        MemoryHomeScreen(
            onBack = { nav.popBackStack() }, onOpen = { nav.navigate(MemoryRoutes.conversation(it)) },
            onRecord = { nav.navigate(MemoryRoutes.recorder()) }, onAsk = { nav.navigate(MemoryRoutes.ASK) },
            onSettings = { nav.navigate(MemoryRoutes.SETTINGS) },
        )
    }
    composable(MemoryRoutes.CONVERSATION, arguments = listOf(navArgument("id") { type = NavType.LongType }, navArgument("at") { type = NavType.LongType; defaultValue = 0L })) {
        ConversationScreen(onBack = { nav.popBackStack() }, onSettings = { nav.navigate(MemoryRoutes.SETTINGS) })
    }
    composable(MemoryRoutes.RECORDER, arguments = listOf("source", "key", "name", "number").map(str)) {
        RecorderScreen(onClose = { nav.popBackStack() }, onOpen = { id -> nav.popBackStack(); nav.navigate(MemoryRoutes.conversation(id)) })
    }
    composable(MemoryRoutes.ASK) {
        AskScreen(onBack = { nav.popBackStack() }, onOpen = { id, at -> nav.navigate(MemoryRoutes.conversation(id, at)) })
    }
    composable(MemoryRoutes.CONTACT, arguments = listOf("key", "name").map(str)) {
        ContactMemoryScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate(MemoryRoutes.conversation(it)) })
    }
    composable(MemoryRoutes.SETTINGS) { MemorySettingsScreen(onBack = { nav.popBackStack() }) }
    composable(MemoryRoutes.IMPORT, arguments = listOf(str("uri"))) {
        MemoryImportScreen(onDone = { id -> nav.popBackStack(); nav.navigate(MemoryRoutes.conversation(id)) }, onClose = { nav.popBackStack() })
    }
}

/** Shows Pro screens while Pro is active (always in 1.0.0); a short explanation otherwise. */
@Composable
private fun ProGate(pro: Boolean, content: @Composable () -> Unit) {
    if (pro) { content(); return }
    Box(Modifier.fillMaxSize().background(DialerTheme.colors.background).padding(32.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.pro_locked), style = DialerTheme.typography.body, color = DialerTheme.colors.textSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
