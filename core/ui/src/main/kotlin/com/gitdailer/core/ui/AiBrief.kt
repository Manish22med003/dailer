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
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

/**
 * State of the tap-to-run summary. [Idle] when on-device AI is ready, [IdleBasic] when it isn't: the
 * summary is then built from calls and notes by plain code, so the card always gives an answer.
 * [Ready.ai] says who wrote the text; only AI text carries the AI label. [Unavailable] hides the card.
 */
sealed interface AiBrief {
    data object Unavailable : AiBrief
    data object Idle : AiBrief
    data object IdleBasic : AiBrief
    data object Working : AiBrief
    /** [refining]: the plain summary is shown while the on-device AI rewrites it in the background. */
    data class Ready(val text: String, val ai: Boolean = true, val refining: Boolean = false) : AiBrief
    data object Failed : AiBrief
}

object AiBriefs {
    /**
     * Shows the plain-code [basic] bullets at once (marked refining when AI may improve them), then the AI
     * version if it arrives in time; otherwise the plain one stays. Never throws.
     */
    suspend fun runFast(prompt: String?, basic: String?, aiReady: Boolean, emit: (AiBrief) -> Unit, complete: suspend (String) -> String?) {
        val refine = aiReady && prompt != null
        emit(if (basic != null) AiBrief.Ready(basic, ai = false, refining = refine) else if (refine) AiBrief.Working else AiBrief.Failed)
        if (!refine) return
        val written = runCatching { complete(prompt!!) }.getOrNull()
        emit(when {
            written != null -> AiBrief.Ready(written, ai = true)
            basic != null -> AiBrief.Ready(basic, ai = false)
            else -> AiBrief.Failed
        })
    }

    /** Tries the on-device AI with [prompt]; falls back to the plain-code [basic] summary, so the user always gets one. */
    suspend fun run(prompt: String?, basic: String?, complete: suspend (String) -> String?): AiBrief {
        val written = prompt?.let { runCatching { complete(it) }.getOrNull() }
        return when {
            written != null -> AiBrief.Ready(written, ai = true)
            basic != null -> AiBrief.Ready(basic, ai = false)
            else -> AiBrief.Failed
        }
    }
}

/** "Summarise with AI" card, always labelled as on-device AI. */
@Composable
fun AiBriefCard(brief: AiBrief, onRun: () -> Unit, modifier: Modifier = Modifier) {
    if (brief == AiBrief.Unavailable) return
    val colors = DialerTheme.colors
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        GroupedSection {
            Column(Modifier.fillMaxWidth().clickable(enabled = brief != AiBrief.Working && !(brief is AiBrief.Ready && brief.refining), onClick = onRun).padding(16.dp)) {
                val basic = brief == AiBrief.IdleBasic || (brief is AiBrief.Ready && !brief.ai)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (basic) DialerIcons.Dashboard else DialerIcons.Sparkle, null, tint = colors.accent)
                    Spacer(Modifier.padding(start = 10.dp))
                    Text(
                        stringResource(when {
                            brief is AiBrief.Ready -> if (brief.ai) R.string.ai_brief_title else R.string.ai_brief_title_basic
                            basic -> R.string.ai_brief_run_basic
                            else -> R.string.ai_brief_run
                        }),
                        style = DialerTheme.typography.bodyStrong, color = colors.accent,
                    )
                }
                val body = when (brief) {
                    is AiBrief.Ready -> brief.text
                    AiBrief.Working -> stringResource(R.string.ai_brief_working)
                    AiBrief.Failed -> stringResource(R.string.ai_brief_failed)
                    AiBrief.IdleBasic -> stringResource(R.string.ai_brief_hint_basic)
                    else -> stringResource(R.string.ai_brief_hint)
                }
                Spacer(Modifier.padding(top = 6.dp))
                Text(body, style = DialerTheme.typography.body, color = if (brief is AiBrief.Ready) colors.textPrimary else colors.textSecondary)
                if (brief == AiBrief.Working) {
                    Spacer(Modifier.padding(top = 8.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent)
                }
                if (brief is AiBrief.Ready && brief.refining) {
                    // Soft shimmer bar while the on-device AI rewrites the plain bullets.
                    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "refine")
                    val a by t.animateFloat(0.25f, 0.9f, androidx.compose.animation.core.infiniteRepeatable(
                        androidx.compose.animation.core.tween(800), androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
                    Spacer(Modifier.padding(top = 8.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth().graphicsLayer { alpha = a }, color = colors.accent, trackColor = colors.accent.copy(alpha = 0.12f))
                    Text(stringResource(R.string.ai_brief_refining), style = DialerTheme.typography.caption, color = colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
                } else if (brief is AiBrief.Ready) {
                    Text(stringResource(if (brief.ai) R.string.ai_brief_foot else R.string.ai_brief_foot_basic), style = DialerTheme.typography.caption, color = colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}
