package com.gitdailer.feature.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.model.BehaviourSettings
import com.gitdailer.data.local.AppCallDetector
import com.gitdailer.data.local.AppCallLinks
import com.gitdailer.data.local.AppCallsRepository
import com.gitdailer.data.preferences.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppCallsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val calls: AppCallsRepository,
) : ViewModel() {
    val behaviour: StateFlow<BehaviourSettings> = settings.behaviour.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BehaviourSettings())

    fun setMaster(on: Boolean) = viewModelScope.launch {
        settings.updateBehaviour { it.copy(appCalls = on) }
        if (!on) calls.clear()
    }

    /** Turning an app off deletes what was saved from it. */
    fun setApp(pkg: String, on: Boolean) = viewModelScope.launch {
        settings.updateBehaviour { it.copy(appCallsOff = if (on) it.appCallsOff - pkg else it.appCallsOff + pkg) }
        if (!on) calls.deleteApp(pkg)
    }
}

/** Settings → Recents → Calls from other apps: master switch, one switch per app, access status, limits. */
@Composable
internal fun AppCallsPage(onBack: () -> Unit) {
    val vm: AppCallsViewModel = hiltViewModel()
    val b by vm.behaviour.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var access by remember { mutableStateOf(AppCallLinks.hasAccess(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) access = AppCallLinks.hasAccess(context) }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    // Owner: no explanations on the page. They open from the info icon at the top right.
    var info by remember { mutableStateOf(false) }
    if (info) androidx.compose.material3.AlertDialog(
        onDismissRequest = { info = false },
        title = { androidx.compose.material3.Text(stringResource(R.string.app_calls_title)) },
        text = { androidx.compose.material3.Text(stringResource(R.string.app_calls_limits) + "\n\n" + stringResource(R.string.app_calls_privacy)) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { info = false }) { androidx.compose.material3.Text(stringResource(R.string.done)) } },
    )
    SettingsPageFrame(stringResource(R.string.app_calls_title), onBack, actions = {
        com.gitdailer.core.designsystem.component.BareIconButton(DialerIcons.InfoOutline, stringResource(R.string.app_calls_about), { info = true })
    }) {
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.app_calls_master), b.appCalls, vm::setMaster,
                    icon = DialerIcons.Recents, iconTint = SettingsIndigo)
                RowSeparator(inset = 60.dp)
                SettingsNavRow(stringResource(R.string.app_calls_access), {
                    runCatching { context.startActivity(AppCallLinks.accessSettings(context).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, DialerIcons.Bell, if (access) SettingsGreen else SettingsOrange,
                    value = stringResource(if (access) R.string.app_calls_access_on else R.string.app_calls_access_off))
            }
        }
        item { SectionHeader(stringResource(R.string.app_calls_apps)) }
        item {
            GroupedSection {
                AppCallDetector.APPS.entries.forEachIndexed { i, (pkg, name) ->
                    if (i > 0) RowSeparator(inset = 16.dp)
                    SettingsToggleRow(name, b.appCalls && pkg !in b.appCallsOff, { vm.setApp(pkg, it) }, enabled = b.appCalls)
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}
