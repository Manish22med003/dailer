package com.gitdailer.feature.calls.insights

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.SegmentedControl
import com.gitdailer.feature.calls.R
import com.gitdailer.feature.calls.stats.StatsScreen
import com.gitdailer.feature.calls.stats.StatsViewModel
import com.gitdailer.feature.calls.stats.StoryBubbles

/**
 * Owner, 26 Dec 2026: Insights and Call statistics are one place. Two tabs (Summary, Statistics) under one
 * icon on Recents, with the week and the year as story bubbles on top of both.
 */
@Composable
fun InsightsHubScreen(startTab: Int, statsAllowed: Boolean, onBack: () -> Unit, onOpenContact: (String) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(if (statsAllowed) startTab else 0) }
    val insightsVm: InsightsViewModel = hiltViewModel()
    val statsVm: StatsViewModel = hiltViewModel()
    val insights by insightsVm.state.collectAsStateWithLifecycle()
    val stats by statsVm.state.collectAsStateWithLifecycle()
    val header: @Composable () -> Unit = {
        Column {
            if (statsAllowed) SegmentedControl(
                listOf(stringResource(R.string.hub_summary), stringResource(R.string.hub_statistics)), tab, { tab = it }, Modifier.padding(top = 4.dp, bottom = 4.dp),
            )
            StoryBubbles(insights.weekly, insights.missed.size, if (statsAllowed) stats.wrapped else null, stats.wrappedAi)
        }
    }
    if (tab == 0) InsightsScreen(onBack, onOpenContact, insightsVm, header) else StatsScreen(onBack, onOpenContact, statsVm, header)
}
