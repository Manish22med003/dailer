package com.gitdailer.feature.calls.note

import android.Manifest
import android.content.pm.PackageManager
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.feature.calls.R

/** Quick note after a call: speak or type, a call-back time in the note becomes a reminder. */
@Composable
fun AfterCallNoteScreen(onClose: () -> Unit, vm: AfterCallNoteViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val res = androidx.compose.ui.platform.LocalResources.current
    val colors = DialerTheme.colors
    val s by vm.state.collectAsStateWithLifecycle()
    val contact by vm.contact.collectAsStateWithLifecycle()
    val dictation = remember { VoiceDictation(context.applicationContext, vm::appendDictation) }
    var pickTimeFor by remember { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    LaunchedEffect(pickTimeFor) {
        val i = pickTimeFor ?: return@LaunchedEffect
        pickTimeFor = null
        val start = java.time.Instant.ofEpochMilli(s.followUps.getOrNull(i)?.f?.dueAt ?: System.currentTimeMillis()).atZone(java.time.ZoneId.systemDefault())
        android.app.DatePickerDialog(context, { _, y, m, d ->
            android.app.TimePickerDialog(context, { _, h, min ->
                val t = java.time.ZonedDateTime.of(y, m + 1, d, h, min, 0, 0, start.zone)
                if (t.isAfter(java.time.ZonedDateTime.now())) vm.setFollowUpTime(i, t.toInstant().toEpochMilli())
                else Toast.makeText(context, R.string.note_time_past, Toast.LENGTH_SHORT).show()
            }, start.hour, start.minute, android.text.format.DateFormat.is24HourFormat(context)).show()
        }, start.year, start.monthValue - 1, start.dayOfMonth).apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
    }
    val d by dictation.state.collectAsStateWithLifecycle()
    DisposableEffect(dictation) { onDispose { dictation.release() } }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) dictation.start() else Toast.makeText(context, R.string.note_mic_denied, Toast.LENGTH_LONG).show()
    }
    val startListening = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) dictation.start()
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(Unit) { if (vm.startWithVoice && dictation.available) startListening() }

    val name = contact?.displayName ?: vm.name
    Column(
        Modifier.fillMaxSize().background(colors.background)
            .windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars).imePadding(),
    ) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BareIconButton(DialerIcons.Close, stringResource(R.string.note_close), onClose)
            Text(stringResource(R.string.note_title), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(48.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                ContactAvatar(name, contact?.thumbnailUri, vm.lookupKey.ifEmpty { vm.number }, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = DialerTheme.typography.headline, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.note_call_ended, DateUtils.formatDateTime(context, vm.endedAt, DateUtils.FORMAT_SHOW_TIME)),
                        style = DialerTheme.typography.footnote, color = colors.textSecondary,
                    )
                }
            }
            // Note body
            Box(
                Modifier.fillMaxWidth().heightIn(min = 168.dp).clip(RoundedCornerShape(18.dp)).background(colors.surface).padding(16.dp),
            ) {
                val hint = stringResource(R.string.note_hint)
                if (s.text.isEmpty() && d.partial.isEmpty()) Text(hint, style = DialerTheme.typography.body, color = colors.textTertiary)
                Column {
                    BasicTextField(
                        value = s.text, onValueChange = vm::setText,
                        textStyle = DialerTheme.typography.body.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.accent),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
                    )
                    if (d.partial.isNotEmpty()) Text(d.partial, style = DialerTheme.typography.body, color = colors.textTertiary)
                }
                if (s.tidying) CircularProgressIndicator(Modifier.size(18.dp).align(Alignment.TopEnd), color = colors.accent, strokeWidth = 2.dp)
            }
            // Follow-ups found in the note: each one is a "Call X: reason" reminder, set only if switched on.
            s.followUps.forEachIndexed { i, sf ->
                val f = sf.f
                Row(
                    Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.accentSoft)
                        .clickable(role = Role.Switch) { vm.toggleFollowUp(i) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (f.fromAi) DialerIcons.Sparkle else DialerIcons.Bell, null, tint = colors.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.note_followup_title, f.reason), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary)
                        val whenText = DateUtils.formatDateTime(context, f.dueAt, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)
                        Text(
                            buildString {
                                append(whenText)
                                if (!f.timeGiven) append(" · ").append(stringResource(R.string.note_followup_suggested))
                                if (f.fromAi) append(" · ").append(stringResource(R.string.note_followup_ai))
                            },
                            style = DialerTheme.typography.footnote, color = colors.textSecondary,
                            modifier = Modifier.clickable { pickTimeFor = i },
                        )
                    }
                    Switch(
                        checked = sf.on, onCheckedChange = { vm.toggleFollowUp(i) },
                        colors = SwitchDefaults.colors(checkedTrackColor = colors.accent, checkedThumbColor = androidx.compose.ui.graphics.Color.White, checkedBorderColor = colors.accent),
                    )
                }
            }
            if (s.aiAvailable && s.text.length > 15) {
                PillButton(
                    stringResource(if (s.findingFollowUps) R.string.note_followup_finding else R.string.note_followup_find), vm::findFollowUps,
                    Modifier.padding(top = 12.dp), style = PillStyle.Soft, icon = DialerIcons.Sparkle, enabled = !s.findingFollowUps,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (s.aiAvailable && s.text.length > 40) {
                PillButton(
                    stringResource(R.string.note_tidy), vm::tidy, Modifier.padding(top = 12.dp), style = PillStyle.Soft,
                    icon = DialerIcons.Sparkle, enabled = !s.tidying,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
        // Mic + save
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (dictation.available) {
                MicButton(d.listening, d.level) { if (d.listening) dictation.stop() else startListening() }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(
                        when {
                            d.listening -> R.string.note_listening
                            d.error == DictationError.NO_MATCH -> R.string.note_no_match
                            d.error == DictationError.BUSY || d.error == DictationError.OTHER -> R.string.note_voice_error
                            else -> if (dictation.onDevice) R.string.note_tap_to_speak_private else R.string.note_tap_to_speak
                        },
                    ),
                    style = DialerTheme.typography.footnote, color = colors.textSecondary, textAlign = TextAlign.Center,
                )
            } else {
                Text(stringResource(R.string.note_voice_unavailable), style = DialerTheme.typography.footnote, color = colors.textSecondary, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(16.dp))
            PillButton(
                stringResource(if (s.followUps.any { it.on }) R.string.note_save_remind else R.string.note_save),
                onClick = {
                    val pending = d.partial
                    dictation.release()
                    vm.save(pending) { result ->
                        val msg = when (result) {
                            SaveResult.Saved -> res.getString(R.string.note_saved)
                            is SaveResult.SavedWithReminder -> res.getString(
                                R.string.note_saved_reminder,
                                DateUtils.formatDateTime(context, result.dueAt, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL),
                            )
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        onClose()
                    }
                },
                modifier = Modifier.fillMaxWidth(), enabled = (s.text.isNotBlank() || d.partial.isNotBlank()) && !s.saving,
            )
        }
    }
}

@Composable
private fun MicButton(listening: Boolean, level: Float, onClick: () -> Unit) {
    val colors = DialerTheme.colors
    val ring by animateFloatAsState(if (listening) 1f + level * 0.35f else 1f, spring(stiffness = 600f), label = "mic")
    val label = stringResource(if (listening) R.string.note_stop else R.string.note_speak)
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        if (listening) Box(Modifier.size(72.dp).scale(ring).clip(CircleShape).background(colors.accent.copy(alpha = 0.18f)))
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(if (listening) colors.danger else colors.accent)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (listening) DialerIcons.Stop else DialerIcons.Mic, null, tint = colors.onAccent, modifier = Modifier.size(28.dp))
        }
    }
}
