package com.gitdailer.phone

import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Launches the real activity with the real Hilt graph on Robolectric: catches crashes on start,
 * missing bindings and broken navigation. It does not exercise Telecom (that needs a device).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class MainActivitySmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun firstRunShowsOnboardingThenTabs() {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithContentDescription("Recents").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Welcome to Git Dailer").assertIsDisplayed()
            compose.onNodeWithText("Not now").performClick()
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Keypad").fetchSemanticsNodes().isNotEmpty() }

        // Every tab composes without crashing (permissions are not granted here: degraded states).
        for (tab in listOf("Favourites", "Recents", "Contacts", "Keypad")) {
            compose.onNodeWithContentDescription(tab).performClick()
            compose.waitForIdle()
        }
    }

    @Test fun everySettingsPageOpens() {
        // DataStore is a process-wide singleton, so onboarding may already be complete from another test.
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithContentDescription("Recents").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("Not now").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Recents").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Recents").performClick()
        run { compose.dismissAppCallsAsk(); compose.onNodeWithContentDescription("More options").performClick(); compose.waitForIdle(); compose.onNodeWithText("Settings").performClick() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Appearance").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()

        fun back() { compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
        fun visit(page: String, home: String) {
            if (compose.onAllNodesWithText(page).fetchSemanticsNodes().isEmpty())
                runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performScrollToNode(androidx.compose.ui.test.hasText(page)) }
            if (compose.onAllNodesWithText(page).fetchSemanticsNodes().isEmpty()) error("missing $page:\n" + compose.onRoot(useUnmergedTree = false).printToString(maxDepth = 30))
            compose.onAllNodesWithText(page)[0].performScrollTo().performClick()
            compose.waitForIdle()
            compose.onAllNodesWithText(page)[0].assertExists()
            back()
            compose.waitUntil(5_000) { compose.onAllNodesWithText(home).fetchSemanticsNodes().isNotEmpty() }
        }
        listOf("Appearance", "Calling", "Quick responses", "Spam & protection", "Smart features", "Reminders", "Duplicate contacts", "Backup & restore")
            .forEach { visit(it, home = "Appearance") }
        // Support groups the help pages.
        // The settings list is lazy: scroll it until the row is composed.
        compose.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performScrollToNode(androidx.compose.ui.test.hasText("Support"))
        compose.onAllNodesWithText("Support")[0].performClick()
        // 1.7: the error report moved into About; Support shows the "Diagnostics to improve services" switch instead.
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Permissions").fetchSemanticsNodes().isNotEmpty() }
        listOf("Permissions", "About", "Open-source licences").forEach { visit(it, home = "Permissions") }
        compose.onAllNodesWithText("Diagnostics to improve services")[0].assertExists()
        compose.onAllNodesWithText("About")[0].performScrollTo().performClick(); compose.waitForIdle()
        visit("Error report", home = "Error report")
    }

}
