package com.gitdailer.feature.memory.ui

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.recording.PlaybackState
import com.gitdailer.data.memory.Conversation
import com.gitdailer.data.memory.Source
import com.gitdailer.data.memory.Stage
import com.gitdailer.domain.memory.Briefs
import com.gitdailer.feature.memory.R

/** Top bar used by every memory screen: back, centred title, optional actions. */
@Composable
internal fun MemoryTopBar(title: String, onBack: () -> Unit, close: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        BareIconButton(if (close) DialerIcons.Close else DialerIcons.Back, stringResource(if (close) R.string.memory_close else R.string.memory_back), onBack)
        Text(title, style = DialerTheme.typography.bodyStrong, color = DialerTheme.colors.textPrimary, textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Row(Modifier.width(96.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/**
 * Unlock state for "Lock conversations" and locked contacts. Unlocking lasts while the app is in use and
 * expires a minute after it leaves the screen. Without a screen lock there is nothing to check against.
 */
object MemoryLock {
    private const val GRACE_MS = 60_000L
    var unlocked by mutableStateOf(false)
        private set
    private var stoppedAt = 0L

    fun onStop() { stoppedAt = SystemClock.elapsedRealtime() }
    fun onStart() {
        if (unlocked && stoppedAt != 0L && SystemClock.elapsedRealtime() - stoppedAt > GRACE_MS) unlocked = false
    }

    fun canLock(context: Context): Boolean = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    @android.annotation.SuppressLint("MissingPermission") // USE_BIOMETRIC is declared in the app manifest
    fun authenticate(context: Context, onResult: (Boolean) -> Unit = {}) {
        if (!canLock(context)) { unlocked = true; onResult(true); return }
        val builder = BiometricPrompt.Builder(context).setTitle(context.getString(R.string.memory_lock_prompt))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION") builder.setDeviceCredentialAllowed(true)
        }
        runCatching {
            builder.build().authenticate(CancellationSignal(), context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { unlocked = true; onResult(true) }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) { onResult(false) }
            })
        }.onFailure { onResult(false) }
    }
}

/** Shows [content] when unlocked (or the lock is off); otherwise a locked state with an Unlock button. */
@Composable
fun MemoryGate(enabled: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    if (!enabled || MemoryLock.unlocked || !MemoryLock.canLock(context)) { content(); return }
    Column(Modifier.fillMaxSize().background(DialerTheme.colors.background).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(DialerIcons.Lock, null, tint = DialerTheme.colors.accent, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.memory_lock_title), style = DialerTheme.typography.title, color = DialerTheme.colors.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.memory_lock_body), style = DialerTheme.typography.body, color = DialerTheme.colors.textSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        PillButton(stringResource(R.string.memory_lock_unlock), onClick = { MemoryLock.authenticate(context) }, icon = DialerIcons.Lock)
    }
}

@Composable
internal fun sourceLabel(s: Source): String = stringResource(when (s) {
    Source.VOICE_NOTE -> R.string.memory_src_voice
    Source.CALL_MIC -> R.string.memory_src_call
    Source.IMPORT -> R.string.memory_src_import
    Source.SHARE -> R.string.memory_src_share
    Source.RECORDER_FOLDER -> R.string.memory_src_folder
})

/** Short processing status, or null when there's nothing to say (done, or not processed). */
@Composable
internal fun stageLabel(c: Conversation): String? = when (c.stage) {
    Stage.QUEUED -> stringResource(R.string.memory_stage_queued)
    Stage.DECODING -> stringResource(R.string.memory_stage_decoding)
    Stage.TRANSCRIBING -> stringResource(R.string.memory_stage_transcribing, c.stageDetail.orEmpty())
    Stage.SUMMARISING -> stringResource(R.string.memory_stage_summarising)
    Stage.FAILED -> stringResource(when (c.stageDetail) { "unreadable" -> R.string.memory_stage_unreadable; com.gitdailer.feature.memory.pipeline.MemoryProcessor.TRANSCRIBE_FAILED -> R.string.memory_stage_transcribe_failed; else -> R.string.memory_stage_failed })
    Stage.UNSUPPORTED -> stringResource(if (c.stageDetail == "language") R.string.memory_stage_language else R.string.memory_stage_unsupported)
    Stage.NO_SPEECH -> stringResource(R.string.memory_stage_nospeech)
    Stage.NONE, Stage.DONE -> null
}

internal fun whenLabel(context: Context, at: Long): String =
    DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)

internal fun dayLabel(context: Context, at: Long): String =
    DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)

internal fun relativeLabel(at: Long): String =
    DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

internal fun clock(ms: Long) = Briefs.clock(ms.coerceAtLeast(0))

internal fun bytesLabel(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

/** Peak waveform; tap or drag position to seek. */
@Composable
internal fun Waveform(bytes: ByteArray?, progress: Float, modifier: Modifier = Modifier, onSeek: ((Float) -> Unit)? = null) {
    val colors = DialerTheme.colors
    val played = colors.accent
    val rest = colors.textTertiary.copy(alpha = 0.45f)
    val data = bytes?.takeIf { it.isNotEmpty() } ?: ByteArray(60) { 20 }
    Canvas(
        modifier.fillMaxWidth().height(48.dp)
            .then(if (onSeek != null) Modifier.pointerInput(Unit) { detectTapGestures { o -> onSeek((o.x / size.width).coerceIn(0f, 1f)) } } else Modifier),
    ) {
        val n = data.size
        val gap = 2.dp.toPx()
        val w = ((size.width - gap * (n - 1)) / n).coerceAtLeast(1f)
        data.forEachIndexed { i, b ->
            val v = (b.toInt() and 0xFF) / 255f
            val h = (size.height * (0.08f + 0.92f * v))
            val x = i * (w + gap)
            drawRoundRect(if ((i + 0.5f) / n <= progress) played else rest, Offset(x, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2, w / 2))
        }
    }
}

private val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)

/** Player card: waveform with seek, play/pause, back/forward 10 s and speed. */
@Composable
internal fun PlayerCard(state: PlaybackState, waveform: ByteArray?, durationMs: Long, onToggle: () -> Unit, onSeek: (Long) -> Unit, onSkip: (Long) -> Unit, onSpeed: (Float) -> Unit) {
    val colors = DialerTheme.colors
    val total = state.durationMs.takeIf { it > 0 } ?: durationMs
    val progress = if (total > 0) state.positionMs.toFloat() / total else 0f
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp)).background(colors.surface).padding(16.dp)) {
        if (state.error) {
            Text(stringResource(R.string.memory_play_error), style = DialerTheme.typography.footnote, color = colors.danger)
            Spacer(Modifier.height(8.dp))
        }
        Waveform(waveform, progress, onSeek = if (state.loaded) { f -> onSeek((f * total).toLong()) } else null)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(clock(state.positionMs), style = DialerTheme.typography.caption, color = colors.textSecondary)
            Spacer(Modifier.weight(1f))
            Text(clock(total), style = DialerTheme.typography.caption, color = colors.textSecondary)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            val next = SPEEDS[(SPEEDS.indexOf(state.speed).coerceAtLeast(0) + 1) % SPEEDS.size]
            Text(stringResource(R.string.memory_speed, speedText(state.speed)), style = DialerTheme.typography.footnote, color = colors.accent,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = state.loaded) { onSpeed(next) }.padding(horizontal = 8.dp, vertical = 10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SkipButton("−10", stringResource(R.string.memory_back10), state.loaded) { onSkip(-10_000) }
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(28.dp)).background(if (state.loaded) colors.accent else colors.accentSoft)
                        .clickable(enabled = state.loaded, role = Role.Button, onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (state.playing) DialerIcons.Hold else DialerIcons.Resume, stringResource(if (state.playing) R.string.memory_pause else R.string.memory_play),
                        tint = colors.onAccent, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(12.dp))
                SkipButton("+10", stringResource(R.string.memory_fwd10), state.loaded) { onSkip(10_000) }
            }
            Spacer(Modifier.width(64.dp))
        }
    }
}

private fun speedText(s: Float) = if (s % 1f == 0f) s.toInt().toString() else s.toString()

@Composable
private fun SkipButton(label: String, desc: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(DialerTheme.colors.keypadKey).clickable(enabled = enabled, onClick = onClick)
        .semantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Text(label, style = DialerTheme.typography.footnote, color = DialerTheme.colors.textPrimary)
    }
}

@Composable
internal fun ConfirmDialog(title: String, body: String?, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = body?.let { { Text(it) } },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm, color = if (destructive) DialerTheme.colors.danger else DialerTheme.colors.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.memory_cancel)) } },
    )
}

@Composable
internal fun TextInputDialog(title: String, initial: String, onDismiss: () -> Unit, singleLine: Boolean = true, label: String? = null, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = singleLine, label = label?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onDismiss(); onSave(text.trim()) }) { Text(stringResource(R.string.memory_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.memory_cancel)) } },
    )
}

/** Small rounded label (filters, kinds, statuses). */
@Composable
internal fun Chip(text: String, selected: Boolean, onClick: (() -> Unit)? = null) {
    val colors = DialerTheme.colors
    val pill = Modifier.clip(RoundedCornerShape(50)).background(if (selected) colors.accent else colors.keypadKey)
    if (onClick == null) {
        Text(text, style = DialerTheme.typography.footnote, color = if (selected) colors.onAccent else colors.textPrimary, maxLines = 1,
            modifier = pill.padding(horizontal = 12.dp, vertical = 7.dp))
        return
    }
    // The pill is about 30dp tall. The tap area reaches 9dp above and below it (48dp in all) without
    // taking that space in the layout, so rows of chips keep their spacing; the press effect stays on the pill.
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .layout { measurable, constraints ->
                val extra = ChipTouchOutset.roundToPx()
                val p = measurable.measure(constraints)
                layout(p.width, (p.height - 2 * extra).coerceAtLeast(0)) { p.place(0, -extra) }
            }
            .clickable(interaction, null, role = Role.Button, onClick = onClick)
            .padding(vertical = ChipTouchOutset),
    ) {
        Text(text, style = DialerTheme.typography.footnote, color = if (selected) colors.onAccent else colors.textPrimary, maxLines = 1,
            modifier = pill.indication(interaction, LocalIndication.current).padding(horizontal = 12.dp, vertical = 7.dp))
    }
}

private val ChipTouchOutset = 9.dp

internal val ScreenPadding = PaddingValues(bottom = 24.dp)

@Composable
internal fun rememberToggle() = remember { mutableStateOf(false) }
