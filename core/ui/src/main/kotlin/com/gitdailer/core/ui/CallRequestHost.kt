package com.gitdailer.core.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.SimAccount

/** A function that starts the shared call flow. */
fun interface CallLauncher {
    fun call(request: CallRequest)

    /** Like [call], and runs [onPlaced] once the call was really placed (not when a prompt is dismissed or it fails). */
    fun call(request: CallRequest, onPlaced: () -> Unit) = call(request)
}

/**
 * Hosts the SIM sheet, warnings, errors and the CALL_PHONE request for one screen.
 * Returns a [CallLauncher] to start calls with.
 */
@Composable
fun rememberCallLauncher(vm: CallRequestViewModel = hiltViewModel()): CallLauncher {
    val prompt by vm.prompt.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.onPermissionResult(it) }

    when (val p = prompt) {
        is CallPrompt.NeedsPermission -> LaunchedEffect(p) { permission.launch(vm.callPermission) }
        is CallPrompt.ChooseSim -> SimChooserSheet(p, onDismiss = vm::dismiss, onChoose = { sim, c, n -> vm.chooseSim(p.request, sim, c, n) })
        is CallPrompt.Warning -> WarningDialog(p, onDismiss = vm::dismiss, onConfirm = { vm.confirmWarning(p, it) })
        is CallPrompt.Error -> AlertDialog(
            onDismissRequest = vm::dismiss,
            text = { Text(stringResource(if (p.kind == CallPrompt.ErrorKind.NO_ACCOUNT) R.string.err_no_account else R.string.err_call_failed)) },
            confirmButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(android.R.string.ok)) } },
            dismissButton = if (p.kind == CallPrompt.ErrorKind.NO_ACCOUNT) {
                {
                    TextButton(onClick = {
                        vm.dismiss()
                        runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
                    }) { Text(stringResource(R.string.open_settings)) }
                }
            } else null,
        )
        null -> Unit
    }
    return remember(vm) {
        object : CallLauncher {
            override fun call(request: CallRequest) = vm.call(request)
            override fun call(request: CallRequest, onPlaced: () -> Unit) = vm.call(request, onPlaced)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimChooserSheet(
    prompt: CallPrompt.ChooseSim,
    onDismiss: () -> Unit,
    onChoose: (SimAccount, Boolean, Boolean) -> Unit,
) {
    val colors = DialerTheme.colors
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var remember by rememberSaveable { mutableStateOf(false) }
    val forContact = prompt.request.contactLookupKey != null
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = colors.surfaceElevated) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(stringResource(R.string.choose_sim), style = DialerTheme.typography.title, color = colors.textPrimary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            prompt.accounts.forEach { sim ->
                val suggested = sim.key == prompt.suggested?.key
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { onChoose(sim, remember && forContact, remember && !forContact) }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SimBadge(sim, 40)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(sim.label, style = DialerTheme.typography.headline, color = colors.textPrimary)
                        val sub = listOfNotNull(
                            sim.number?.takeIf { it.isNotBlank() },
                            sim.carrierName?.takeIf { it.isNotBlank() && it != sim.label },
                            if (sim.isRoaming) stringResource(R.string.sim_roaming) else null,
                        ).joinToString(" · ")
                        if (sub.isNotEmpty()) Text(sub, style = DialerTheme.typography.footnote, color = colors.textSecondary)
                        if (suggested) {
                            Text(
                                stringResource(if (prompt.suggestionIsCountry) R.string.suggested_same_country else R.string.suggested_last_used),
                                style = DialerTheme.typography.caption, color = colors.accent,
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { remember = !remember }.padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = remember, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = colors.accent))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (forContact) R.string.remember_sim_contact else R.string.remember_sim_number),
                    style = DialerTheme.typography.callout, color = colors.textPrimary)
            }
        }
    }
}

/** Coloured SIM badge with slot number, never colour-only (the slot digit is the label). */
@Composable
fun SimBadge(sim: SimAccount, sizeDp: Int = 20) {
    val c = sim.color?.let { Color(it) }?.takeIf { it.alpha > 0f } ?: DialerTheme.colors.accent
    Box(Modifier.size(sizeDp.dp).clip(RoundedCornerShape((sizeDp / 4).dp)).background(c), contentAlignment = Alignment.Center) {
        Text(((sim.slotIndex ?: 0) + 1).toString(), color = Color.White,
            style = if (sizeDp >= 32) DialerTheme.typography.headline else DialerTheme.typography.caption)
    }
}

@Composable
private fun WarningDialog(w: CallPrompt.Warning, onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
    var dontWarn by rememberSaveable { mutableStateOf(false) }
    val colors = DialerTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(DialerIcons.Warning, null, tint = colors.warning) },
        title = { Text(stringResource(when (w.kind) {
            CallPrompt.Warning.Kind.ROAMING -> R.string.warning_roaming_title
            CallPrompt.Warning.Kind.INTERNATIONAL -> R.string.warning_international_title
            CallPrompt.Warning.Kind.LATE_NIGHT -> R.string.warning_late_title
        })) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when (w.kind) {
                    CallPrompt.Warning.Kind.ROAMING -> stringResource(R.string.warning_roaming_body, w.simLabel)
                    CallPrompt.Warning.Kind.INTERNATIONAL -> stringResource(R.string.warning_international_body, w.country ?: "?", w.simLabel)
                    CallPrompt.Warning.Kind.LATE_NIGHT -> stringResource(R.string.warning_late_body, w.theirTime ?: "", w.country ?: "?")
                })
                if (w.kind == CallPrompt.Warning.Kind.INTERNATIONAL && w.theirTime != null) {
                    Text(stringResource(R.string.warning_their_time, w.theirTime), style = DialerTheme.typography.footnote, color = colors.textSecondary)
                }
                if (w.kind != CallPrompt.Warning.Kind.LATE_NIGHT) Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Checkbox) { dontWarn = !dontWarn }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = dontWarn, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = colors.accent))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.dont_warn_again), style = DialerTheme.typography.footnote)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(dontWarn) }) { Text(stringResource(R.string.call_anyway)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Opens the system app-details page (for permanently denied permissions). */
fun appSettingsIntent(packageName: String): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
