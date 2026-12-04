package com.gitdailer.phone

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders key screens to PNGs in app/build/screenshots for visual review (no assertions on pixels).
 * Default phone size; see ScreenshotCaptureSmall for a compact phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
open class ScreenshotCapture {
    @get:Rule val compose = createEmptyComposeRule()
    open val suffix = "phone"

    private fun save(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$suffix-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun skipOnboarding() {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithContentDescription("Recents").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty()) {
            save("0-onboarding")
            compose.onNodeWithText("Not now").performClick()
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Recents").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    @Test fun capture() {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+919876543210"), ApplicationProvider.getApplicationContext(), MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use {
            skipOnboarding()
            save("1-keypad")
            compose.onNodeWithContentDescription("Recents").performClick(); compose.waitForIdle(); save("2-recents")
            compose.onNodeWithContentDescription("Contacts").performClick(); compose.waitForIdle(); save("3-contacts")
            compose.onNodeWithContentDescription("Favourites").performClick(); compose.waitForIdle(); save("4-favourites")
            compose.onNodeWithContentDescription("Recents").performClick(); compose.waitForIdle()
            compose.onAllNodesWithContentDescription("Settings")[0].performClick(); compose.waitForIdle(); save("5-settings")
            compose.onNodeWithText("Appearance").performClick(); compose.waitForIdle(); save("6-appearance")
        }
    }
}

@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class ScreenshotCaptureSmall : ScreenshotCapture() {
    override val suffix = "small"
}
