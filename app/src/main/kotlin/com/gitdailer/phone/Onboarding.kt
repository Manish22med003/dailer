package com.gitdailer.phone

import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.ai.ModelDownloadState
import com.gitdailer.core.common.SignInResult
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.data.local.AppCallLinks

/** The guided setup's pages, in order. Every page can be skipped; nothing here is needed to make calls. */
private enum class SetupPage { WELCOME, ROLE, PERMISSIONS, APP_CALLS, SIGN_IN, AI, DONE }

/**
 * First run (1.4): a short guided setup, one thing per page: default phone app, access, calls from other
 * apps, Google sign-in and the on-device AI download. Each page explains why, can be skipped, and moves on
 * by itself once its step is done. The app then runs in a degraded mode where each screen explains what is missing.
 */
@Composable
fun OnboardingScreen(vm: MainViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    val colors = DialerTheme.colors
    val pages = SetupPage.entries
    var index by rememberSaveable { mutableIntStateOf(0) }
    val page = pages[index]
    fun next() { if (index < pages.lastIndex) index++ }
    fun finish() { vm.finishOnboarding(); onDone() }

    val roleHeld by vm.roleHeld.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    val download by vm.aiDownload.collectAsStateWithLifecycle()
    var permsAsked by rememberSaveable { mutableStateOf(false) }
    var permsGranted by rememberSaveable { mutableStateOf(false) }
    var appCallsOn by rememberSaveable { mutableStateOf(false) }
    var signInError by rememberSaveable { mutableStateOf<Int?>(null) }
    var signingIn by rememberSaveable { mutableStateOf(false) }
    fun checkPerms() = vm.corePermissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshRole(); permsGranted = checkPerms(); appCallsOn = AppCallLinks.hasAccess(context); vm.resumeAiDownload()
    }
    LaunchedEffect(Unit) { vm.resumeAiDownload() }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permsAsked = true
        permsGranted = checkPerms()
        if (page == SetupPage.PERMISSIONS) next()
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.refreshRole()
        if (page == SetupPage.ROLE && vm.roleHeld.value) next()
    }
    BackHandler(enabled = index > 0) { index-- }

    val signIn: (andThen: (() -> Unit)?) -> Unit = { andThen ->
        (context as? android.app.Activity)?.let { act ->
            signingIn = true; signInError = null
            vm.signIn(act) { r ->
                signingIn = false
                when (r) {
                    is SignInResult.Success -> andThen?.invoke() ?: next()
                    SignInResult.Cancelled -> Unit
                    is SignInResult.Failed -> signInError = if (r.unavailable) R.string.ob_signin_unavailable else R.string.ob_signin_failed
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        // Top bar: progress dots and "Skip setup".
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pages.forEachIndexed { i, _ ->
                    val w by animateDpAsState(if (i == index) 22.dp else 7.dp, label = "dot")
                    Box(Modifier.height(7.dp).width(w).clip(CircleShape).background(if (i <= index) colors.accent else colors.accentSoft))
                }
            }
            if (page != SetupPage.DONE && page != SetupPage.WELCOME) Text(stringResource(R.string.ob_skip_all), style = DialerTheme.typography.callout, color = colors.textSecondary,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = androidx.compose.ui.semantics.Role.Button) { finish() }.padding(8.dp))
        }
        AnimatedContent(
            targetState = page, modifier = Modifier.weight(1f),
            transitionSpec = { (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut()) },
            label = "setup",
        ) { p ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(24.dp))
                when (p) {
                    SetupPage.WELCOME -> {
                        // The app icon itself (white tile, rust handset), so first launch matches the launcher.
                        Box(Modifier.size(104.dp).clip(RoundedCornerShape(28.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(150.dp))
                        }
                        Spacer(Modifier.height(24.dp))
                        Title(stringResource(R.string.onboarding_title))
                        Body(stringResource(R.string.onboarding_body))
                        Text(stringResource(R.string.onboarding_privacy), style = DialerTheme.typography.footnote, color = colors.accent,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                .clickable(role = androidx.compose.ui.semantics.Role.Button) { com.gitdailer.core.common.Links.open(context, com.gitdailer.core.common.Links.PRIVACY) }
                                .padding(8.dp))
                        Spacer(Modifier.height(20.dp))
                        Bullet(DialerIcons.Call, stringResource(R.string.ob_welcome_1))
                        Bullet(DialerIcons.ShieldOk, stringResource(R.string.ob_welcome_2))
                        Bullet(DialerIcons.Sparkle, stringResource(R.string.ob_welcome_3))
                    }
                    SetupPage.ROLE -> {
                        val available = vm.roleAvailable()
                        Hero(DialerIcons.Call, roleHeld)
                        Title(stringResource(R.string.onboarding_role_title))
                        Body(when {
                            roleHeld -> stringResource(R.string.onboarding_role_done)
                            !available -> stringResource(R.string.onboarding_role_unavailable)
                            else -> stringResource(R.string.onboarding_role_body)
                        })
                    }
                    SetupPage.PERMISSIONS -> {
                        Hero(DialerIcons.ShieldOk, permsGranted)
                        Title(stringResource(R.string.onboarding_perm_title))
                        Body(when {
                            permsGranted -> stringResource(R.string.onboarding_perm_done)
                            permsAsked -> stringResource(R.string.onboarding_perm_partial)
                            else -> stringResource(R.string.onboarding_perm_body)
                        })
                        Spacer(Modifier.height(12.dp))
                        Bullet(DialerIcons.Phone, stringResource(R.string.ob_perm_phone))
                        Bullet(DialerIcons.Contacts, stringResource(R.string.ob_perm_contacts))
                        Bullet(DialerIcons.Recents, stringResource(R.string.ob_perm_calllog))
                        Bullet(DialerIcons.Bell, stringResource(R.string.ob_perm_notifications))
                    }
                    SetupPage.APP_CALLS -> {
                        Hero(DialerIcons.Message, appCallsOn)
                        Title(stringResource(R.string.ob_appcalls_title))
                        Body(stringResource(if (appCallsOn) R.string.ob_appcalls_done else R.string.ob_appcalls_body))
                    }
                    SetupPage.SIGN_IN -> {
                        Hero(DialerIcons.Person, account != null)
                        Title(stringResource(R.string.ob_signin_title))
                        Body(account?.let { stringResource(R.string.ob_signin_done, it.email) } ?: stringResource(R.string.ob_signin_body))
                        signInError?.let { Spacer(Modifier.height(8.dp)); Text(stringResource(it), style = DialerTheme.typography.callout, color = colors.warning, textAlign = TextAlign.Center) }
                    }
                    SetupPage.AI -> {
                        val installed = download == ModelDownloadState.Done || vm.aiInstalled()
                        Hero(DialerIcons.Sparkle, installed)
                        Title(stringResource(R.string.ob_ai_title))
                        Body(stringResource(R.string.ob_ai_body))
                        Spacer(Modifier.height(16.dp))
                        when (val d = download) {
                            is ModelDownloadState.Downloading -> {
                                val pct = if (d.total > 0) (d.bytes * 100 / d.total).toInt().coerceIn(0, 100) else 0
                                LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth().clip(CircleShape))
                                Spacer(Modifier.height(8.dp))
                                Body(stringResource(if (d.waitingForNetwork) R.string.ob_ai_waiting else R.string.ob_ai_downloading, pct))
                            }
                            ModelDownloadState.Installing -> Body(stringResource(R.string.ob_ai_installing))
                            ModelDownloadState.Failed -> Text(stringResource(R.string.ob_ai_failed), style = DialerTheme.typography.callout, color = colors.warning, textAlign = TextAlign.Center)
                            else -> if (installed) Body(stringResource(R.string.ob_ai_ready))
                        }
                        if (!installed && vm.aiNeedsSignIn()) Text(stringResource(R.string.ob_ai_signin_first), style = DialerTheme.typography.footnote,
                            color = colors.textSecondary, textAlign = TextAlign.Center)
                    }
                    SetupPage.DONE -> {
                        Hero(DialerIcons.Verified, true)
                        Title(stringResource(R.string.ob_done_title))
                        Body(stringResource(R.string.ob_done_body))
                        Spacer(Modifier.height(16.dp))
                        Check(stringResource(R.string.onboarding_role_title), roleHeld)
                        Check(stringResource(R.string.onboarding_perm_title), permsGranted)
                        Check(stringResource(R.string.ob_appcalls_title), appCallsOn)
                        Check(stringResource(R.string.ob_signin_title), account != null)
                        Check(stringResource(R.string.ob_ai_title), download == ModelDownloadState.Done || vm.aiInstalled() || download is ModelDownloadState.Downloading)
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.ob_done_later), style = DialerTheme.typography.footnote, color = colors.textSecondary, textAlign = TextAlign.Center)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
        // Bottom actions: the step's own action, then "Not now" / "Next".
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp)) {
            val notNow = stringResource(R.string.onboarding_skip)
            val nextLabel = stringResource(R.string.ob_next)
            when (page) {
                SetupPage.WELCOME -> Actions(primary = stringResource(R.string.ob_start), onPrimary = { next() }, secondary = notNow, onSecondary = { finish() })
                SetupPage.ROLE -> Actions(
                    primary = if (!roleHeld && vm.roleAvailable()) stringResource(R.string.onboarding_role_action) else nextLabel,
                    onPrimary = {
                        val intent = if (!roleHeld) vm.roleRequestIntent() else null
                        if (intent != null) try { roleLauncher.launch(intent) } catch (_: ActivityNotFoundException) { next() } else next()
                    },
                    secondary = if (!roleHeld && vm.roleAvailable()) notNow else null, onSecondary = { next() },
                )
                SetupPage.PERMISSIONS -> Actions(
                    primary = if (!permsGranted) stringResource(R.string.onboarding_perm_action) else nextLabel,
                    onPrimary = { if (!permsGranted) permLauncher.launch(vm.allPermissions().toTypedArray()) else next() },
                    secondary = if (!permsGranted) notNow else null, onSecondary = { next() },
                )
                SetupPage.APP_CALLS -> Actions(
                    primary = if (!appCallsOn) stringResource(R.string.ob_appcalls_action) else nextLabel,
                    onPrimary = {
                        vm.answeredAppCalls()
                        if (!appCallsOn) runCatching { context.startActivity(AppCallLinks.accessSettings(context).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        else next()
                    },
                    secondary = if (!appCallsOn) notNow else null, onSecondary = { vm.answeredAppCalls(); next() },
                )
                SetupPage.SIGN_IN -> Actions(
                    primary = if (account == null) stringResource(if (signingIn) R.string.ob_signing_in else R.string.ob_signin_action) else nextLabel,
                    onPrimary = { if (account == null) { if (!signingIn) signIn(null) } else next() },
                    secondary = if (account == null) notNow else null, onSecondary = { next() },
                    icon = if (account == null) DialerIcons.Person else null,
                )
                SetupPage.AI -> {
                    val installed = download == ModelDownloadState.Done || vm.aiInstalled()
                    val running = download is ModelDownloadState.Downloading || download == ModelDownloadState.Installing
                    Actions(
                        primary = if (installed || running) nextLabel else stringResource(R.string.ob_ai_action),
                        onPrimary = {
                            when {
                                installed || running -> next()
                                vm.aiNeedsSignIn() -> signIn { vm.startAiDownload() }
                                else -> vm.startAiDownload()
                            }
                        },
                        secondary = if (installed || running) null else notNow, onSecondary = { next() },
                        icon = if (installed || running) null else DialerIcons.Download,
                    )
                }
                SetupPage.DONE -> PillButton(stringResource(R.string.onboarding_finish), { finish() }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Actions(primary: String, onPrimary: () -> Unit, secondary: String?, onSecondary: () -> Unit, icon: ImageVector? = null) {
    PillButton(primary, onPrimary, Modifier.fillMaxWidth(), icon = icon)
    if (secondary != null) {
        Spacer(Modifier.height(8.dp))
        PillButton(secondary, onSecondary, Modifier.fillMaxWidth(), style = PillStyle.Plain)
    }
}

@Composable
private fun Hero(icon: ImageVector, done: Boolean) {
    val colors = DialerTheme.colors
    Box(Modifier.size(96.dp).clip(CircleShape).background(if (done) colors.accent else colors.accentSoft), contentAlignment = Alignment.Center) {
        Icon(if (done) DialerIcons.Verified else icon, null, tint = if (done) colors.onAccent else colors.accent, modifier = Modifier.size(44.dp))
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun Title(text: String) {
    Text(text, style = DialerTheme.typography.display, color = DialerTheme.colors.textPrimary,
        textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun Body(text: String) {
    Text(text, style = DialerTheme.typography.body, color = DialerTheme.colors.textSecondary, textAlign = TextAlign.Center)
}

@Composable
private fun Bullet(icon: ImageVector, text: String) {
    val colors = DialerTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(colors.surface).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = colors.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, style = DialerTheme.typography.callout, color = colors.textPrimary)
    }
}

@Composable
private fun Check(label: String, done: Boolean) {
    val colors = DialerTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (done) colors.accent else colors.accentSoft), contentAlignment = Alignment.Center) {
            if (done) Icon(DialerIcons.Check, null, tint = colors.onAccent, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(label, style = DialerTheme.typography.body, color = if (done) colors.textPrimary else colors.textSecondary)
    }
}
