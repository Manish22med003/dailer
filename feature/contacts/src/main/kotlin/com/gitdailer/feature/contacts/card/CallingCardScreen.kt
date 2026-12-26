package com.gitdailer.feature.contacts.card

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.gitdailer.core.ui.ActionSheet
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PosterName
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.ui.SheetAction
import com.gitdailer.core.designsystem.component.posterStyle
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.AvatarPalette
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.data.local.CallerMediaKind
import com.gitdailer.data.local.CallerMediaResult
import com.gitdailer.data.local.CallerPoster
import com.gitdailer.data.local.PosterFont
import com.gitdailer.feature.contacts.R

/** Apple-style calling card: picture, name style and number visibility, with a live preview. */
@Composable
fun CallingCardScreen(onClose: () -> Unit, vm: CallingCardViewModel = hiltViewModel()) {
    val colors = DialerTheme.colors
    val context = LocalContext.current
    val contact by vm.contact.collectAsStateWithLifecycle()
    val media by vm.callerMedia.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val defaultShow by vm.showNumbersByDefault.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.setMedia(uri) { r ->
            val msg = when (r) {
                is CallerMediaResult.Saved -> null
                CallerMediaResult.TooLarge -> R.string.caller_media_too_large
                CallerMediaResult.Unsupported -> R.string.caller_media_unsupported
                CallerMediaResult.Failed -> R.string.caller_media_failed
            }
            if (msg != null) Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }
    val name = contact?.displayName.orEmpty()
    val number = contact?.phones?.firstOrNull()?.number.orEmpty()
    val showNumber = draft.showNumber ?: defaultShow

    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BareIconButton(DialerIcons.Close, stringResource(R.string.card_cancel), onClose)
            Text(stringResource(R.string.card_title), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(48.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // Live preview, shaped like the phone's calling screen.
            Box(
                Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally).widthIn(max = 260.dp).fillMaxWidth(0.62f).aspectRatio(9f / 17f)
                    .clip(RoundedCornerShape(28.dp)).clickable(role = Role.Button, onClickLabel = stringResource(R.string.card_change_picture)) { sheet = true },
            ) {
                CardBackground(media, contact?.photoUri ?: contact?.thumbnailUri, vm.lookupKey, draft.filter.name)
                Column(Modifier.fillMaxWidth().padding(top = 36.dp, start = 10.dp, end = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    PosterName(name.ifBlank { "Name" }, draft.font.name, Color(draft.color), size = 30.sp)
                    if (showNumber && number.isNotBlank()) Text(number, style = DialerTheme.typography.footnote, color = Color.White.copy(alpha = 0.8f))
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.card_preview_calling), style = DialerTheme.typography.caption, color = Color.White.copy(alpha = 0.75f))
                }
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(46.dp)) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFFFF3B30)))
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF34C759)))
                }
            }
            Text(
                stringResource(R.string.card_tap_to_change), style = DialerTheme.typography.footnote, color = colors.textTertiary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )

            // Owner, 26 Dec 2026: picture filters as on a photo app. Each tile shows the real picture with that look.
            SectionHeader(stringResource(R.string.card_filter))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.gitdailer.data.local.PosterFilter.entries.forEach { f ->
                    val on = f == draft.filter
                    val label = stringResource(when (f) {
                        com.gitdailer.data.local.PosterFilter.NONE -> R.string.card_filter_none
                        com.gitdailer.data.local.PosterFilter.MONO -> R.string.card_filter_mono
                        com.gitdailer.data.local.PosterFilter.WARM -> R.string.card_filter_warm
                        com.gitdailer.data.local.PosterFilter.COOL -> R.string.card_filter_cool
                        com.gitdailer.data.local.PosterFilter.VIVID -> R.string.card_filter_vivid
                        com.gitdailer.data.local.PosterFilter.FADE -> R.string.card_filter_fade
                    })
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(64.dp, 84.dp).clip(RoundedCornerShape(14.dp))
                                .border(if (on) 3.dp else 0.dp, if (on) colors.accent else Color.Transparent, RoundedCornerShape(14.dp))
                                .clickable(role = Role.RadioButton) { vm.setFilter(f) }.semantics { selected = on; contentDescription = label },
                        ) { CardBackground(media, contact?.photoUri ?: contact?.thumbnailUri, vm.lookupKey, f.name, shade = false) }
                        Text(label, style = DialerTheme.typography.caption, color = if (on) colors.accent else colors.textSecondary, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            SectionHeader(stringResource(R.string.card_font))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PosterFont.entries.forEach { f ->
                    val on = f == draft.font
                    Box(
                        Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(if (on) colors.accentSoft else colors.surface)
                            .border(if (on) 2.dp else 0.dp, if (on) colors.accent else Color.Transparent, RoundedCornerShape(16.dp))
                            .clickable(role = Role.RadioButton) { vm.setFont(f) }.semantics { selected = on; contentDescription = f.name.lowercase() },
                        contentAlignment = Alignment.Center,
                    ) { Text("Aa", style = posterStyle(f.name, 24.sp, colors.textPrimary).copy(shadow = null)) }
                }
            }
            SectionHeader(stringResource(R.string.card_color))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CallerPoster.COLORS.forEach { c ->
                    val on = c == draft.color
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).border(if (on) 3.dp else 1.dp, if (on) colors.accent else colors.separator, CircleShape)
                            .padding(if (on) 5.dp else 0.dp).clip(CircleShape).background(Color(c))
                            .clickable(role = Role.RadioButton) { vm.setColor(c) }.semantics { selected = on; contentDescription = "colour" },
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            GroupedSection {
                SettingsNavRow(stringResource(R.string.card_picture), { sheet = true }, icon = DialerIcons.Video,
                    value = stringResource(when (media?.kind) {
                        CallerMediaKind.VIDEO -> R.string.caller_media_video
                        CallerMediaKind.ANIMATED -> R.string.caller_media_gif
                        CallerMediaKind.IMAGE -> R.string.caller_media_photo
                        null -> R.string.card_contact_photo
                    }))
                RowSeparator(inset = 60.dp)
                SettingsToggleRow(stringResource(R.string.card_show_number), showNumber, vm::setShowNumber, icon = DialerIcons.Keypad)
            }
            Spacer(Modifier.height(16.dp))
        }
        PillButton(stringResource(R.string.card_done), { vm.save(onClose) }, Modifier.fillMaxWidth().padding(16.dp))
    }

    if (sheet) {
        ActionSheet(stringResource(R.string.card_picture), null, buildList {
            add(SheetAction(stringResource(R.string.caller_media_choose), DialerIcons.Video) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            })
            if (media != null) add(SheetAction(stringResource(R.string.card_use_contact_photo), DialerIcons.Contacts) { vm.removeMedia() })
        }) { sheet = false }
    }
}

@Composable
private fun CardBackground(media: com.gitdailer.data.local.CallerMedia?, photoUri: String?, key: String, filter: String? = null, shade: Boolean = true) {
    val look = com.gitdailer.core.designsystem.component.posterColorFilter(filter)
    val (top, _) = remember(key) { AvatarPalette.forKey(key) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, Color(0xFF0B0B0F))))) {
        when {
            media != null && media.kind != CallerMediaKind.VIDEO ->
                AsyncImage(media.file, null, contentScale = ContentScale.Crop, colorFilter = look, modifier = Modifier.fillMaxSize())
            media?.kind == CallerMediaKind.VIDEO -> {
                if (photoUri != null) AsyncImage(photoUri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Icon(DialerIcons.Video, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(36.dp))
            }
            photoUri != null -> AsyncImage(photoUri, null, contentScale = ContentScale.Crop, colorFilter = look, modifier = Modifier.fillMaxSize())
            else -> ContactAvatar(null, null, key, 96.dp, Modifier.align(Alignment.Center))
        }
        if (shade) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
    }
}
