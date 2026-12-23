package com.gitdailer.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.R
import com.gitdailer.core.designsystem.glass.glass
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

/** Large screen title placed as the first item of a scrolling list. */
@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = DialerTheme.dimens.gutter, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // One line, never wraps; large fonts or many actions ellipsize instead of clipping.
        Text(text, style = DialerTheme.typography.display, color = DialerTheme.colors.textPrimary, maxLines = 1, softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
        actions()
    }
}

/** Compact glass bar that fades in once the large title has scrolled away. */
@Composable
fun CollapsingGlassBar(
    title: String,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    navigation: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    alwaysVisible: Boolean = false,
) {
    val collapsed by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 60 }
    }
    val show = alwaysVisible || collapsed
    Box(modifier.fillMaxWidth()) {
        AnimatedVisibility(show, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxWidth().glass(RoundedCornerShape(0.dp), stroke = false)) {
                Spacer(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(52.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(52.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (navigation != null) navigation() else Spacer(Modifier.width(DialerTheme.dimens.gutter - 4.dp))
            val titleAlpha by androidx.compose.animation.core.animateFloatAsState(if (show) 1f else 0f, label = "barTitle")
            Box(Modifier.weight(1f).graphicsLayer { alpha = titleAlpha }, contentAlignment = Alignment.Center) {
                Text(title, style = DialerTheme.typography.headline, color = DialerTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

data class NavItem(val key: String, val label: String, val icon: ImageVector)

/** Floating glass navigation pill. */
@Composable
fun GlassNavigationBar(
    items: List<NavItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DialerTheme.colors
    val haptics = DialerTheme.haptics
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(58.dp)
                .glass(RoundedCornerShape(32.dp)),
        ) {
            val itemWidth = maxWidth / items.size
            val index = items.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
            val indicatorX by animateDpAsState(itemWidth * index, DialerTheme.motion.standard(), label = "nav")
            Box(
                Modifier
                    .offset { androidx.compose.ui.unit.IntOffset(indicatorX.roundToPx(), 0) }
                    .width(itemWidth)
                    .fillMaxSize()
                    .padding(6.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.accentSoft),
            )
            Row(Modifier.fillMaxSize()) {
                items.forEach { item ->
                    val selected = item.key == selectedKey
                    val tint by animateColorAsState(if (selected) colors.accent else colors.textSecondary, label = "navTint")
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(26.dp))
                            .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) {
                                if (!selected) haptics.tick()
                                onSelect(item.key)
                            }
                            .semantics { this.selected = selected; contentDescription = item.label },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(item.icon, null, tint = tint, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(2.dp))
                        Text(item.label, style = DialerTheme.typography.caption, color = tint, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = DialerTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.keypadKey)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(DialerIcons.Search, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = DialerTheme.typography.body, color = colors.textTertiary, maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = DialerTheme.typography.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).semantics { contentDescription = placeholder },
            )
        }
        if (value.isNotEmpty()) {
            // The icon keeps its 20dp slot in the row; the tap area around it is 48dp wide (and as tall as
            // the field allows) without moving anything, and the press effect stays on the icon.
            val clearInteraction = remember { MutableInteractionSource() }
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.requiredSize(48.dp).clickable(clearInteraction, null, role = Role.Button) { onValueChange("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        DialerIcons.Clear, stringResource(R.string.ds_clear_search), tint = colors.textTertiary,
                        modifier = Modifier.size(20.dp).clip(CircleShape).indication(clearInteraction, LocalIndication.current),
                    )
                }
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DialerTheme.colors
    val haptics = DialerTheme.haptics
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.keypadKey),
    ) {
        val w = maxWidth / options.size.coerceAtLeast(1)
        val x by animateDpAsState(w * selectedIndex, DialerTheme.motion.standard(), label = "seg")
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(x.roundToPx(), 0) }.width(w).fillMaxSize().padding(3.dp).clip(RoundedCornerShape(10.dp)).background(colors.surfaceElevated))
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).fillMaxSize()
                        .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) {
                            if (i != selectedIndex) haptics.tick()
                            onSelect(i)
                        }
                        .semantics { selected = i == selectedIndex },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = DialerTheme.typography.footnote.copy(fontWeight = DialerTheme.typography.headline.fontWeight),
                        color = if (i == selectedIndex) colors.textPrimary else colors.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = DialerTheme.colors
    Column(
        modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(colors.accentSoft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = colors.accent, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = DialerTheme.typography.title, color = colors.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, style = DialerTheme.typography.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            PillButton(actionLabel, onAction)
        }
    }
}

/** Inline explanation shown in place of content when a permission is missing. */
@Composable
fun PermissionPrompt(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) = EmptyState(icon, title, message, modifier, actionLabel, onAction)

/** Small inline banner (warnings, tips). */
@Composable
fun Banner(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    tone: BannerTone = BannerTone.Info,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = DialerTheme.colors
    val (bg, fg) = when (tone) {
        BannerTone.Info -> colors.accentSoft to colors.accent
        BannerTone.Warning -> colors.warningSoft to colors.warning
        BannerTone.Danger -> colors.dangerSoft to colors.danger
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp)).background(bg).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = DialerTheme.typography.footnote, color = colors.textPrimary, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                actionLabel, style = DialerTheme.typography.footnote.copy(fontWeight = DialerTheme.typography.headline.fontWeight), color = fg,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onAction).padding(6.dp),
            )
        }
    }
}

enum class BannerTone { Info, Warning, Danger }
