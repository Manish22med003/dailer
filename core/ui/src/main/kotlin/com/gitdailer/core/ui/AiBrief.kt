package com.gitdailer.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    // Owner, 26 Dec 2026: the summary is always open (no tap to make it) and each fact is its own small card
    // with a picture, not a paragraph.
    androidx.compose.runtime.LaunchedEffect(brief == AiBrief.Idle || brief == AiBrief.IdleBasic) {
        if (brief == AiBrief.Idle || brief == AiBrief.IdleBasic) onRun()
    }
    val basic = brief == AiBrief.IdleBasic || (brief is AiBrief.Ready && !brief.ai)
    val busy = brief == AiBrief.Working || (brief is AiBrief.Ready && brief.refining)
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (basic) DialerIcons.Dashboard else DialerIcons.Sparkle, null, tint = colors.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.padding(start = 8.dp))
            Text(stringResource(if (basic) R.string.ai_brief_title_basic else R.string.ai_brief_title), style = DialerTheme.typography.bodyStrong, color = colors.accent, modifier = Modifier.weight(1f))
            if (brief is AiBrief.Ready && !brief.refining) Icon(
                DialerIcons.Resume, stringResource(R.string.ai_brief_refresh), tint = colors.textTertiary,
                modifier = Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(onClick = onRun).padding(10.dp),
            )
        }
        when (brief) {
            is AiBrief.Ready -> BriefFacts.split(brief.text).forEach { fact ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).background(colors.surface).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val (icon, tint) = when (BriefFacts.kind(fact)) {
                        BriefFacts.Kind.TOTAL -> DialerIcons.Call to Color(0xFF34C759)
                        BriefFacts.Kind.LAST -> DialerIcons.Recents to Color(0xFF0A84FF)
                        BriefFacts.Kind.HABIT -> DialerIcons.Calendar to Color(0xFFBF5AF2)
                        BriefFacts.Kind.TREND -> DialerIcons.Dashboard to Color(0xFFFF9F0A)
                        BriefFacts.Kind.MISSED -> DialerIcons.Missed to Color(0xFFFF453A)
                        BriefFacts.Kind.OTHER -> DialerIcons.Sparkle to colors.accent
                    }
                    androidx.compose.foundation.layout.Box(Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.padding(start = 12.dp))
                    Text(fact, style = DialerTheme.typography.body, color = colors.textPrimary)
                }
            }
            AiBrief.Failed -> Text(stringResource(R.string.ai_brief_failed), style = DialerTheme.typography.body, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 8.dp).clickable(onClick = onRun))
            else -> Unit
        }
        if (busy) {
            val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "refine")
            val a by t.animateFloat(0.25f, 0.9f, androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(800), androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 8.dp).graphicsLayer { alpha = a }, color = colors.accent, trackColor = colors.accent.copy(alpha = 0.12f))
        }
    }
}

/** The summary text cut into single facts, each with the picture that fits it. */
object BriefFacts {
    enum class Kind { TOTAL, LAST, HABIT, TREND, MISSED, OTHER }

    /** One fact per bullet or line; a paragraph the AI wrote is cut at its sentences. */
    fun split(text: String): List<String> {
        val lines = text.lines().map { it.trim().removePrefix("•").removePrefix("-").removePrefix("*").trim() }.filter { it.isNotEmpty() }
        return if (lines.size > 1) lines else lines.flatMap { it.split(Regex("(?<=[.!?।])\\s+")) }.map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun kind(fact: String): Kind {
        val f = fact.lowercase()
        return when {
            "didn't connect" in f || "missed" in f || "no answer" in f -> Kind.MISSED
            "last talked" in f || "last spoke" in f || "last call" in f -> Kind.LAST
            "more than" in f || "less than" in f || " vs " in f -> Kind.TREND
            "usually" in f || "most often" in f -> Kind.HABIT
            "conversation" in f || "in total" in f || "calls" in f -> Kind.TOTAL
            else -> Kind.OTHER
        }
    }
}
