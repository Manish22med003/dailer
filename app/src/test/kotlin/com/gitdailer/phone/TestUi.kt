package com.gitdailer.phone

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick

/** The one-time "calls from other apps" screen (1.2.1) may cover the home screen; answer it with Not now. */
internal fun ComposeTestRule.dismissAppCallsAsk() {
    waitForIdle()
    if (onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty()) onAllNodesWithText("Not now")[0].performClick()
    waitForIdle()
}
