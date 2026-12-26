package com.gitdailer.core.ui

import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One of the app's own ringtones. The sound is made by tools/ringtones.py; nothing is borrowed. */
data class AppTone(val id: String, val name: Int, val raw: Int)

/**
 * Git Dailer's own ringtones (owner, 26 Dec 2026: ten of them). The phone itself rings for a call, so a tone
 * is copied once into the phone's Ringtones folder: that needs no permission, the phone can then play it, and
 * it also shows in the phone's own ringtone list under "On this device".
 */
object AppTones {
    val ALL = listOf(
        AppTone("sunrise", R.string.tone_sunrise, R.raw.tone_sunrise),
        AppTone("dewdrop", R.string.tone_dewdrop, R.raw.tone_dewdrop),
        AppTone("lantern", R.string.tone_lantern, R.raw.tone_lantern),
        AppTone("monsoon", R.string.tone_monsoon, R.raw.tone_monsoon),
        AppTone("pebble", R.string.tone_pebble, R.raw.tone_pebble),
        AppTone("aurora", R.string.tone_aurora, R.raw.tone_aurora),
        AppTone("velvet", R.string.tone_velvet, R.raw.tone_velvet),
        AppTone("kite", R.string.tone_kite, R.raw.tone_kite),
        AppTone("chime", R.string.tone_chime, R.raw.tone_chime),
        AppTone("pulse", R.string.tone_pulse, R.raw.tone_pulse),
    )

    private const val PREFS = "app_tones"
    fun fileName(context: Context, tone: AppTone) = "Git Dailer " + context.getString(tone.name) + ".ogg"

    /** The tone a saved ringtone address belongs to, or null when it is one of the phone's. */
    fun forUri(context: Context, uri: String?): AppTone? {
        if (uri == null) return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return ALL.firstOrNull { prefs.getString(it.id, null) == uri || uri.endsWith("/raw/tone_${it.id}") }
    }

    /** Copies [tone] into the phone's ringtones (once) and returns its address. Call off the main thread. */
    fun install(context: Context, tone: AppTone): Uri {
        val fallback = Uri.parse("android.resource://${context.packageName}/raw/tone_${tone.id}")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return fallback
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val resolver = context.contentResolver
        prefs.getString(tone.id, null)?.let { saved ->
            val still = runCatching { resolver.openAssetFileDescriptor(Uri.parse(saved), "r")?.use { it.length != 0L } }.getOrNull() == true
            if (still) return Uri.parse(saved)
        }
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName(context, tone))
                put(MediaStore.Audio.Media.TITLE, "Git Dailer " + context.getString(tone.name))
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/ogg")
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_RINGTONES + "/Git Dailer")
                put(MediaStore.Audio.Media.IS_RINGTONE, true)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return fallback
            resolver.openOutputStream(uri)!!.use { out -> context.resources.openRawResource(tone.raw).use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            prefs.edit().putString(tone.id, uri.toString()).apply()
            uri
        }.onFailure { AppLog.w("tone install failed", it) }.getOrDefault(fallback)
    }
}

/**
 * The ringtone chooser: the phone's default, the app's own tones (tap the round button to listen), and the
 * phone's own list. [onPick] gets the ringtone address, or null for the default.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RingtoneSheet(current: String?, onPick: (String?) -> Unit, onMore: () -> Unit, onDismiss: () -> Unit) {
    val colors = DialerTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf<String?>(null) }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    fun stop() { runCatching { player[0]?.release() }; player[0] = null; playing = null }
    DisposableEffect(Unit) { onDispose { stop() } }
    val mine = remember(current) { AppTones.forUri(context, current) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(stringResource(R.string.tone_title), style = DialerTheme.typography.title, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            ToneRow(stringResource(R.string.tone_default), current == null, null, false) { stop(); onPick(null); onDismiss() }
            AppTones.ALL.forEach { tone ->
                ToneRow(stringResource(tone.name), mine == tone, {
                    if (playing == tone.id) stop() else {
                        stop()
                        runCatching {
                            player[0] = MediaPlayer().apply {
                                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                                context.resources.openRawResourceFd(tone.raw).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                                setOnCompletionListener { stop() }
                                prepare(); start()
                            }
                            playing = tone.id
                        }
                    }
                }, playing == tone.id) {
                    stop()
                    scope.launch {
                        val uri = withContext(Dispatchers.IO) { AppTones.install(context, tone) }
                        onPick(uri.toString()); onDismiss()
                    }
                }
            }
            ToneRow(stringResource(R.string.tone_more), mine == null && current != null, null, false) { stop(); onMore(); onDismiss() }
        }
    }
}

@Composable
private fun ToneRow(name: String, selected: Boolean, onPlay: (() -> Unit)?, playing: Boolean, onClick: () -> Unit) {
    val colors = DialerTheme.colors
    Row(Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onPlay != null) Icon(
            if (playing) DialerIcons.Stop else DialerIcons.Resume, stringResource(if (playing) R.string.tone_stop else R.string.tone_listen, name), tint = colors.accent,
            modifier = Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onPlay).padding(10.dp),
        ) else Spacer(Modifier.width(48.dp))
        Spacer(Modifier.width(8.dp))
        Text(name, style = DialerTheme.typography.body, color = colors.textPrimary, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
        if (selected) Icon(DialerIcons.Check, null, tint = colors.accent, modifier = Modifier.padding(end = 12.dp).size(22.dp))
    }
}
