package com.gitdailer.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gitdailer.core.designsystem.R
import com.gitdailer.core.designsystem.glass.glass
import com.gitdailer.core.designsystem.theme.DialerTheme

/** The primary round call button. */
@Composable
fun CallButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = stringResource(R.string.ds_call),
    size: Dp = DialerTheme.dimens.callButton,
    color: Color = DialerTheme.colors.call,
    icon: ImageVector = com.gitdailer.core.designsystem.icon.DialerIcons.Call,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = DialerTheme.haptics
    Box(
        modifier
            .size(size)
            .pressScale(interaction, 0.9f)
            .clip(CircleShape)
            .background(color)
            .alpha(if (enabled) 1f else 0.4f)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onLongClick = onLongClick?.let { l -> { haptics.longPress(); l() } },
                onClick = { haptics.confirm(); onClick() },
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.42f))
    }
}

/** Round icon button with soft or glass background. */
@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = DialerTheme.colors.textPrimary,
    background: Color = DialerTheme.colors.keypadKey,
    glass: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val base = modifier
        .defaultMinSize(DialerTheme.dimens.minTouch, DialerTheme.dimens.minTouch)
    Box(base, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size)
                .pressScale(interaction)
                .then(if (glass) Modifier.glass(CircleShape) else Modifier.clip(CircleShape).background(background))
                .alpha(if (enabled) 1f else 0.38f)
                .clickable(interaction, null, enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
        }
    }
}

/** Plain icon tap target without a background (toolbar actions). */
@Composable
fun BareIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = DialerTheme.colors.accent,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(DialerTheme.dimens.minTouch)
            .pressScale(interaction, 0.88f)
            .clip(CircleShape)
            .clickable(interaction, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .alpha(if (enabled) 1f else 0.38f),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp)) }
}

enum class PillStyle { Filled, Soft, Glass, Danger, Plain }

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PillStyle = PillStyle.Filled,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
) {
    val colors = DialerTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    val (bg, fg) = when (style) {
        PillStyle.Filled -> colors.accent to colors.onAccent
        PillStyle.Soft -> colors.accentSoft to colors.accent
        PillStyle.Glass -> Color.Transparent to colors.textPrimary
        PillStyle.Danger -> colors.dangerSoft to colors.danger
        PillStyle.Plain -> Color.Transparent to colors.accent
    }
    Row(
        modifier
            .defaultMinSize(minHeight = DialerTheme.dimens.minTouch)
            .pressScale(interaction, 0.96f)
            .then(if (style == PillStyle.Glass) Modifier.glass(shape) else Modifier.clip(shape).background(bg))
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(interaction, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = DialerTheme.typography.bodyStrong.copy(fontSize = DialerTheme.typography.callout.fontSize), color = fg, maxLines = 1)
    }
}

/** Vertical icon + label action used on profiles ("Call", "Message", …). */
@Composable
fun CapsuleAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlight: Boolean = false,
) {
    val colors = DialerTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .pressScale(interaction, 0.95f)
            .then(if (highlight) Modifier.clip(shape).background(colors.accent) else Modifier.glass(shape))
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(interaction, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = if (highlight) colors.onAccent else colors.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        // Shrinks a long label ("Message", "WhatsApp") to fit instead of cutting it to "Mes…".
        androidx.compose.foundation.text.BasicText(
            label,
            style = DialerTheme.typography.caption.copy(color = if (highlight) colors.onAccent else colors.accent, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = DialerTheme.typography.caption.fontSize),
        )
    }
}

/** In-call toggle control (Mute, Speaker…) with an "on" state. */
@Composable
fun ToggleControl(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 68.dp,
) {
    val colors = DialerTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val stateText = stringResource(if (checked) R.string.ds_on else R.string.ds_off)
    Column(
        modifier
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(interaction, null, enabled = enabled, role = Role.Switch, onClick = onClick)
            .semantics {
                contentDescription = label
                stateDescription = stateText
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(size)
                .pressScale(interaction, 0.92f)
                .clip(CircleShape)
                .background(if (checked) colors.textPrimary else Color.White.copy(alpha = if (colors.isDark) 0.12f else 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (checked) colors.background else colors.textPrimary, modifier = Modifier.size(size * 0.42f))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = DialerTheme.typography.caption, color = colors.textPrimary, maxLines = 1)
    }
}
