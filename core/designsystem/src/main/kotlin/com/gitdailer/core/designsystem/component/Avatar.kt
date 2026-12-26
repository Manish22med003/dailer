package com.gitdailer.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.AvatarPalette
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.designsystem.theme.InterFamily

/**
 * Contact avatar: photo when available, else initials on a deterministic gradient, else a
 * person glyph (unknown numbers). Decorative for accessibility: the row reads the name.
 */
@Composable
fun ContactAvatar(
    name: String?,
    photoUri: String?,
    colorKey: String,
    size: Dp,
    modifier: Modifier = Modifier,
    initials: String? = null,
) {
    val colors = DialerTheme.colors
    var photoFailed by remember(photoUri) { mutableStateOf(false) }
    val (top, bottom) = remember(colorKey) { AvatarPalette.forKey(colorKey) }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(top, bottom)))
            .border(0.5.dp, colors.glassStroke, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val text = initials ?: name?.let { com.gitdailer.core.model.Initials.of(it) }
        if (!text.isNullOrBlank() && text.first().isLetter()) {
            Text(
                text = text,
                color = Color.White,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.38f).sp,
                maxLines = 1,
            )
        } else {
            Icon(DialerIcons.Person, contentDescription = null, tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(size * 0.55f))
        }
        if (photoUri != null && !photoFailed) {
            AsyncImage(
                model = photoUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { photoFailed = true },
                modifier = Modifier.size(size).clip(CircleShape),
            )
        }
    }
}

/**
 * A contact photo filling its bounds (calling screen). Reports through [onSharp] whether the
 * picture is large enough to show full screen; small thumbnails would look blurry when stretched.
 */
@Composable
fun FullBleedPhoto(photoUri: String, modifier: Modifier = Modifier, minPixels: Int = 320, filter: String? = null, onSharp: (Boolean) -> Unit) {
    AsyncImage(
        model = photoUri,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { s -> val img = s.result.image; onSharp(minOf(img.width, img.height) >= minPixels) },
        onError = { onSharp(false) },
        colorFilter = posterColorFilter(filter),
        modifier = modifier,
    )
}
