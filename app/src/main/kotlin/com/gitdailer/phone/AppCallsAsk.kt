package com.gitdailer.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

/**
 * Asked once (after the update, and right after onboarding for new users): show WhatsApp / Teams / Meet /
 * Signal / Telegram calls in Recents? Allow opens Android's Notification access screen; Not now never asks
 * again (Settings → Recents: calls from other apps has the switch).
 */
@Composable
internal fun AppCallsAsk(onAllow: () -> Unit, onNotNow: () -> Unit) {
    val colors = DialerTheme.colors
    Dialog(onDismissRequest = onNotNow) {
        GroupedSection {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(DialerIcons.Recents, null, tint = colors.accent, modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.app_calls_ask_title), style = DialerTheme.typography.title, color = colors.textPrimary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.app_calls_ask_body), style = DialerTheme.typography.body, color = colors.textSecondary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                listOf(R.string.app_calls_ask_point1, R.string.app_calls_ask_point2, R.string.app_calls_ask_point3).forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                        Icon(DialerIcons.Check, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(p), style = DialerTheme.typography.footnote, color = colors.textPrimary)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(stringResource(R.string.app_calls_ask_later), onNotNow, Modifier.weight(1f), style = PillStyle.Soft)
                    PillButton(stringResource(R.string.app_calls_ask_allow), onAllow, Modifier.weight(1f))
                }
            }
        }
    }
}
