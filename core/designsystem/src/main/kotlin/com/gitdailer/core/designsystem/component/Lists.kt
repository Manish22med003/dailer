package com.gitdailer.core.designsystem.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

/** Standard list row: leading slot, title/subtitle, trailing slot. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialerRow(
    title: AnnotatedString,
    modifier: Modifier = Modifier,
    subtitle: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    titleColor: Color = DialerTheme.colors.textPrimary,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    minHeight: Dp = DialerTheme.dimens.rowHeight,
    /** Lists of people keep one line; settings and feature lists wrap so the whole label is readable. */
    titleMaxLines: Int = 1,
) {
    val clickable = if (onClick != null || onLongClick != null) {
        Modifier.combinedClickable(
            onClick = onClick ?: {},
            onLongClick = onLongClick,
            onClickLabel = onClickLabel,
            role = Role.Button,
        )
    } else Modifier
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .then(clickable)
            .padding(horizontal = DialerTheme.dimens.gutter, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(title, style = DialerTheme.typography.headline.copy(fontWeight = FontWeight.Medium), color = titleColor, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                subtitle()
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
    }
}

@Composable
fun DialerRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    titleColor: Color = DialerTheme.colors.textPrimary,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    titleMaxLines: Int = 1,
) = DialerRow(AnnotatedString(title), modifier, subtitle, leading, trailing, titleColor, onClick, onLongClick, onClickLabel, titleMaxLines = titleMaxLines)

@Composable
fun SubtitleText(text: String, modifier: Modifier = Modifier, color: Color = DialerTheme.colors.textSecondary) {
    Text(text, modifier = modifier, style = DialerTheme.typography.footnote, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = DialerTheme.dimens.gutter, end = DialerTheme.dimens.gutter, top = 18.dp, bottom = 6.dp)
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text.uppercase(), style = DialerTheme.typography.sectionLabel, color = DialerTheme.colors.textSecondary, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun RowSeparator(inset: Dp = DialerTheme.dimens.gutter + DialerTheme.dimens.avatarRow + 14.dp) {
    Box(Modifier.fillMaxWidth().padding(start = inset).height(0.5.dp).background(DialerTheme.colors.separator))
}

/** Grouped "card" section used in settings and profiles. */
@Composable
fun GroupedSection(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(DialerTheme.colors.surface),
    ) { content() }
}

@Composable
fun SettingsIcon(icon: ImageVector, tint: Color) {
    Box(
        Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(tint),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
}

@Composable
fun SettingsNavRow(
    title: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    iconTint: Color = DialerTheme.colors.accent,
    value: String? = null,
    subtitle: String? = null,
    destructive: Boolean = false,
    info: String? = null,
) {
    DialerRow(
        title = title,
        titleColor = if (destructive) DialerTheme.colors.danger else DialerTheme.colors.textPrimary,
        leading = icon?.let { { SettingsIcon(it, if (destructive) DialerTheme.colors.danger else iconTint) } },
        subtitle = subtitle?.let { { Text(it, style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary) } },
        titleMaxLines = 3,
        trailing = {
            if (info != null) RowInfo(title, info)
            if (value != null) Text(value, style = DialerTheme.typography.callout, color = DialerTheme.colors.textSecondary, maxLines = 1)
            Icon(DialerIcons.Chevron, null, tint = DialerTheme.colors.textTertiary)
        },
        onClick = onClick,
    )
}

/**
 * Owner, 26 Dec 2026: no explanation lines under settings rows. A row's explanation sits behind this small
 * info icon and opens in a dialog.
 */
@Composable
private fun RowInfo(title: String, text: String) {
    val show = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    BareIconButton(DialerIcons.InfoOutline, androidx.compose.ui.res.stringResource(com.gitdailer.core.designsystem.R.string.ds_about, title), { show.value = true }, tint = DialerTheme.colors.textTertiary)
    if (show.value) androidx.compose.material3.AlertDialog(
        onDismissRequest = { show.value = false },
        containerColor = DialerTheme.colors.surfaceElevated,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { show.value = false }) { Text(androidx.compose.ui.res.stringResource(com.gitdailer.core.designsystem.R.string.ds_done)) } },
    )
}

/** A status line in settings: the same look as [SettingsNavRow], but it is not a button and has no chevron. */
@Composable
fun SettingsInfoRow(
    title: String,
    icon: ImageVector? = null,
    iconTint: Color = DialerTheme.colors.accent,
    value: String? = null,
    subtitle: String? = null,
) {
    DialerRow(
        title = title,
        leading = icon?.let { { SettingsIcon(it, iconTint) } },
        subtitle = subtitle?.let { { Text(it, style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary) } },
        titleMaxLines = 3,
        trailing = value?.let { v -> { Text(v, style = DialerTheme.typography.callout, color = DialerTheme.colors.textSecondary, maxLines = 1) } },
    )
}

@Composable
fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    iconTint: Color = DialerTheme.colors.accent,
    subtitle: String? = null,
    enabled: Boolean = true,
    info: String? = null,
) {
    val colors = DialerTheme.colors
    DialerRow(
        title = title,
        titleColor = if (enabled) colors.textPrimary else colors.textTertiary,
        leading = icon?.let { { SettingsIcon(it, iconTint) } },
        subtitle = subtitle?.let { { Text(it, style = DialerTheme.typography.footnote, color = colors.textSecondary) } },
        titleMaxLines = 3,
        trailing = {
            if (info != null) RowInfo(title, info)
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = SwitchDefaults.colors(checkedTrackColor = colors.accent, checkedThumbColor = Color.White, checkedBorderColor = colors.accent),
            )
        },
        onClick = if (enabled) ({ onCheckedChange(!checked) }) else null,
    )
}

/** Highlights matched ranges (end-exclusive IntRanges) in accent semibold. */
@Composable
fun highlighted(text: String, ranges: List<IntRange>): AnnotatedString {
    val accent = DialerTheme.colors.accent
    return buildAnnotatedString {
        append(text)
        ranges.forEach { r ->
            val start = r.first.coerceIn(0, text.length)
            val end = (r.last + 1).coerceIn(start, text.length)
            if (end > start) addStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold), start, end)
        }
    }
}
