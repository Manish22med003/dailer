package com.gitdailer.feature.memory.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.recording.InCallCapability
import com.gitdailer.core.recording.RecState
import com.gitdailer.core.recording.RecordingService
import com.gitdailer.core.ui.rememberPermissionAction
import com.gitdailer.data.memory.Source
import com.gitdailer.feature.memory.R

/**
 * The recorder. Recording starts only from the button here, after consent and microphone permission,
 * runs as a visible foreground service with a notification, and stops from here or the notification.
 * For calls it reports honestly when Android silences the microphone instead of saving silence.
 */
@Composable
fun RecorderScreen(onClose: () -> Unit, onOpen: (Long) -> Unit, vm: RecorderViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val colors = DialerTheme.colors
    val rec by vm.rec.collectAsStateWithLifecycle()
    val capability by vm.capability.collectAsStateWithLifecycle()
    val consent by vm.consentAccepted.collectAsStateWithLifecycle()
    val allowed by vm.allowedForContact.collectAsStateWithLifecycle()
    var showConsent by remember { mutableStateOf(false) }
    val isCall = vm.source == Source.CALL_MIC
    val perms = buildList { add(Manifest.permission.RECORD_AUDIO); if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }
    fun hasMic() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var micGranted by remember { mutableStateOf(hasMic()) }
    val start = { RecordingService.start(context, vm.source, vm.contactKey, vm.contactName, vm.number) }
    val askPermission = rememberPermissionAction(perms) { micGranted = hasMic(); if (micGranted) start() }
    val begin = {
        when {
            !consent -> showConsent = true
            !hasMic() -> askPermission()
            else -> start()
        }
    }
    // A finished/failed state belongs to this screen only; clear it when leaving so the next visit starts fresh.
    DisposableEffect(Unit) { onDispose { vm.acknowledge() } }

    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
        MemoryTopBar(stringResource(if (isCall) R.string.memory_rec_call_title else R.string.memory_rec_title), onClose, close = true)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            when (val r = rec) {
                is RecState.Recording -> {
                    val level by animateFloatAsState(if (r.paused) 0f else r.level, label = "level")
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.size(160.dp).scale(0.7f + 0.3f * level).clip(CircleShape).background(colors.accentSoft))
                        Box(Modifier.size(96.dp).clip(CircleShape).background(if (r.paused) colors.keypadKey else colors.endCall), contentAlignment = Alignment.Center) {
                            Icon(DialerIcons.Mic, null, tint = if (r.paused) colors.textSecondary else colors.onCall, modifier = Modifier.size(40.dp))
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(clock(r.elapsedMs), style = DialerTheme.typography.callTimer, color = colors.textPrimary)
                    Text(if (r.paused) stringResource(R.string.memory_rec_paused) else stringResource(R.string.memory_stage_recording),
                        style = DialerTheme.typography.footnote, color = if (r.paused) colors.textSecondary else colors.endCall)
                    if (r.source == Source.CALL_MIC || vm.contactName != null) {
                        Spacer(Modifier.height(16.dp))
                        Text(r.contactName?.let { stringResource(R.string.memory_rec_tell, it) } ?: stringResource(R.string.memory_rec_tell_unknown),
                            style = DialerTheme.typography.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
                    }
                }
                RecState.Silenced -> Message(DialerIcons.Warning, stringResource(R.string.memory_rec_silenced_title), stringResource(R.string.memory_rec_silenced_body), colors.warning)
                is RecState.Failed -> Message(DialerIcons.Warning, stringResource(R.string.memory_rec_failed), r.reason, colors.danger)
                is RecState.Finished -> Message(DialerIcons.Check, stringResource(R.string.memory_rec_saved), null, colors.accent)
                RecState.Idle -> when {
                    allowed == false -> Message(DialerIcons.Blocked, stringResource(R.string.memory_rec_never), null, colors.textSecondary)
                    isCall && capability == InCallCapability.SILENCED ->
                        Message(DialerIcons.Warning, stringResource(R.string.memory_rec_silenced_title), stringResource(R.string.memory_rec_silenced_body), colors.warning)
                    else -> {
                        Box(Modifier.size(120.dp).clip(CircleShape).background(colors.accentSoft), contentAlignment = Alignment.Center) {
                            Icon(DialerIcons.Mic, null, tint = colors.accent, modifier = Modifier.size(48.dp))
                        }
                        Spacer(Modifier.height(20.dp))
                        if (isCall) Text(stringResource(R.string.memory_consent_call), style = DialerTheme.typography.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
                        if (!micGranted && consent) {
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(R.string.memory_mic_needed), style = DialerTheme.typography.footnote, color = colors.textSecondary, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when (val r = rec) {
                is RecState.Recording -> {
                    PillButton(stringResource(if (r.paused) R.string.memory_rec_resume else R.string.memory_rec_pause),
                        { RecordingService.send(context, if (r.paused) RecordingService.ACTION_RESUME else RecordingService.ACTION_PAUSE) },
                        Modifier.weight(1f), style = PillStyle.Soft, icon = if (r.paused) DialerIcons.Resume else DialerIcons.Hold)
                    PillButton(stringResource(R.string.memory_rec_stop), { RecordingService.send(context, RecordingService.ACTION_STOP) },
                        Modifier.weight(1f), style = PillStyle.Danger, icon = DialerIcons.Stop)
                }
                is RecState.Finished -> {
                    PillButton(stringResource(R.string.memory_rec_open), { val id = r.conversationId; vm.acknowledge(); onOpen(id) }, Modifier.weight(1f))
                }
                RecState.Idle -> if (allowed == true && !(isCall && capability == InCallCapability.SILENCED)) {
                    PillButton(stringResource(R.string.memory_rec_start), begin, Modifier.weight(1f), icon = DialerIcons.Mic)
                }
                else -> PillButton(stringResource(R.string.memory_ok), { vm.acknowledge(); onClose() }, Modifier.weight(1f), style = PillStyle.Soft)
            }
        }
    }

    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            icon = { Icon(DialerIcons.Privacy, null) },
            title = { Text(stringResource(R.string.memory_consent_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.memory_consent_body))
                    if (vm.allPartyLikely) Text(stringResource(R.string.memory_consent_all_party), color = colors.warning)
                    if (isCall) Text(stringResource(R.string.memory_consent_call))
                }
            },
            confirmButton = { TextButton(onClick = { showConsent = false; vm.acceptConsent(); if (hasMic()) start() else askPermission() }) { Text(stringResource(R.string.memory_consent_accept)) } },
            dismissButton = { TextButton(onClick = { showConsent = false }) { Text(stringResource(R.string.memory_cancel)) } },
        )
    }
}

@Composable
private fun Message(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String?, tint: androidx.compose.ui.graphics.Color) {
    val colors = DialerTheme.colors
    Box(Modifier.size(96.dp).clip(CircleShape).background(colors.keypadKey), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(40.dp))
    }
    Spacer(Modifier.height(20.dp))
    Text(title, style = DialerTheme.typography.title, color = colors.textPrimary, textAlign = TextAlign.Center)
    if (body != null) {
        Spacer(Modifier.height(8.dp))
        Text(body, style = DialerTheme.typography.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
    }
}
