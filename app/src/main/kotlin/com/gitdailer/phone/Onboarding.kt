package com.gitdailer.phone

import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

/**
 * First-run: explain, request the dialer role, request core permissions. Every step is skippable;
 * the app then runs in a degraded mode where each screen explains what is missing.
 */
@Composable
fun OnboardingScreen(vm: MainViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    val colors = DialerTheme.colors
    val roleHeld by vm.roleHeld.collectAsStateWithLifecycle()
    var permsAsked by rememberSaveable { mutableStateOf(false) }
    var permsGranted by rememberSaveable { mutableStateOf(false) }
    fun checkPerms() = vm.corePermissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshRole(); permsGranted = checkPerms() }

    // One-tap setup: default-app request, then every permission in one system prompt sequence.
    var chain by rememberSaveable { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permsAsked = true
        permsGranted = checkPerms()
        if (chain && permsGranted) { vm.finishOnboarding(); onDone() }
        chain = false
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.refreshRole()
        if (chain) permLauncher.launch(vm.allPermissions().toTypedArray())
    }
    val setUpEverything = {
        chain = true
        val intent = if (!vm.roleHeld.value && vm.roleAvailable()) vm.roleRequestIntent() else null
        if (intent != null) try { roleLauncher.launch(intent) } catch (_: ActivityNotFoundException) { permLauncher.launch(vm.allPermissions().toTypedArray()) }
        else permLauncher.launch(vm.allPermissions().toTypedArray())
    }

    Column(
        Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        // The app icon itself (white tile, rust handset), so first launch matches the launcher.
        Box(Modifier.size(104.dp).clip(RoundedCornerShape(28.dp)).background(androidx.compose.ui.graphics.Color.White), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(150.dp))
        }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.onboarding_title), style = DialerTheme.typography.display, color = colors.textPrimary,
            textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.onboarding_body), style = DialerTheme.typography.body, color = colors.textSecondary, textAlign = TextAlign.Center)
        val linkContext = androidx.compose.ui.platform.LocalContext.current
        Text(stringResource(R.string.onboarding_privacy), style = DialerTheme.typography.footnote, color = colors.accent,
            modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                .clickable(role = androidx.compose.ui.semantics.Role.Button) { com.gitdailer.core.common.Links.open(linkContext, com.gitdailer.core.common.Links.PRIVACY) }
                .padding(8.dp))
        Spacer(Modifier.height(32.dp))

        val roleAvailable = vm.roleAvailable()
        Step(
            icon = DialerIcons.Call, title = stringResource(R.string.onboarding_role_title),
            body = when {
                roleHeld -> stringResource(R.string.onboarding_role_done)
                !roleAvailable -> stringResource(R.string.onboarding_role_unavailable)
                else -> stringResource(R.string.onboarding_role_body)
            },
            done = roleHeld,
            action = if (!roleHeld && roleAvailable) stringResource(R.string.onboarding_role_action) else null,
            onAction = {
                vm.roleRequestIntent()?.let { intent -> try { roleLauncher.launch(intent) } catch (_: ActivityNotFoundException) { } }
            },
        )
        Spacer(Modifier.height(14.dp))
        Step(
            icon = DialerIcons.ShieldOk, title = stringResource(R.string.onboarding_perm_title),
            body = when {
                permsGranted -> stringResource(R.string.onboarding_perm_done)
                permsAsked -> stringResource(R.string.onboarding_perm_partial)
                else -> stringResource(R.string.onboarding_perm_body)
            },
            done = permsGranted,
            action = if (!permsGranted) stringResource(R.string.onboarding_perm_action) else null,
            onAction = { permLauncher.launch(vm.allPermissions().toTypedArray()) },
        )
        Spacer(Modifier.height(32.dp).weight(1f, fill = false))
        val ready = roleHeld && permsGranted
        if (ready) {
            PillButton(stringResource(R.string.onboarding_finish), { vm.finishOnboarding(); onDone() }, Modifier.fillMaxWidth())
        } else {
            PillButton(stringResource(R.string.onboarding_all), setUpEverything, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            PillButton(stringResource(R.string.onboarding_skip), { vm.finishOnboarding(); onDone() }, Modifier.fillMaxWidth(), style = PillStyle.Plain)
        }
    }
}

@Composable
private fun Step(icon: ImageVector, title: String, body: String, done: Boolean, action: String?, onAction: () -> Unit) {
    val colors = DialerTheme.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surface).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(if (done) colors.accent else colors.accentSoft), contentAlignment = Alignment.Center) {
                Icon(if (done) DialerIcons.Verified else icon, null, tint = if (done) colors.onAccent else colors.accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(title, style = DialerTheme.typography.headline, color = colors.textPrimary)
        }
        Spacer(Modifier.height(8.dp))
        Text(body, style = DialerTheme.typography.callout, color = colors.textSecondary)
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) { PillButton(action, onAction) }
        }
    }
}
