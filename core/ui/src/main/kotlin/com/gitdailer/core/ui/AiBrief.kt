package com.gitdailer.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

/** State of a tap-to-run on-device AI summary. [Unavailable] hides the card (AI off or not installed). */
sealed interface AiBrief {
    data object Unavailable : AiBrief
    data object Idle : AiBrief
    data object Working : AiBrief
    data class Ready(val text: String) : AiBrief
    data object Failed : AiBrief
}

/** "Summarise with AI" card, always labelled as on-device AI. */
@Composable
fun AiBriefCard(brief: AiBrief, onRun: () -> Unit, modifier: Modifier = Modifier) {
    if (brief == AiBrief.Unavailable) return
    val colors = DialerTheme.colors
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        GroupedSection {
            Column(Modifier.fillMaxWidth().clickable(enabled = brief != AiBrief.Working, onClick = onRun).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(DialerIcons.Sparkle, null, tint = colors.accent)
                    Spacer(Modifier.padding(start = 10.dp))
                    Text(
                        stringResource(if (brief is AiBrief.Ready) R.string.ai_brief_title else R.string.ai_brief_run),
                        style = DialerTheme.typography.bodyStrong, color = colors.accent,
                    )
                }
                val body = when (brief) {
                    is AiBrief.Ready -> brief.text
                    AiBrief.Working -> stringResource(R.string.ai_brief_working)
                    AiBrief.Failed -> stringResource(R.string.ai_brief_failed)
                    else -> stringResource(R.string.ai_brief_hint)
                }
                Spacer(Modifier.padding(top = 6.dp))
                Text(body, style = DialerTheme.typography.body, color = if (brief is AiBrief.Ready) colors.textPrimary else colors.textSecondary)
                if (brief == AiBrief.Working) {
                    Spacer(Modifier.padding(top = 8.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent)
                }
                if (brief is AiBrief.Ready) {
                    Text(stringResource(R.string.ai_brief_foot), style = DialerTheme.typography.caption, color = colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}
