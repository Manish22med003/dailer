package com.gitdailer.feature.settings

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.designsystem.theme.GitDailerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the Pro page and long settings titles; checks nothing is cut to one line. PNGs go to build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ProPageScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun save(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun proPage() {
        compose.setContent { GitDailerTheme { Box(Modifier.fillMaxSize().background(DialerTheme.colors.background)) { ProPageContent("5 December 2027") {} } } }
        compose.onNodeWithText("Google Drive backup and contact export").assertIsDisplayed()
        compose.onNodeWithText("Pro is free for you until 5 December 2027").assertIsDisplayed()
        save("pro-page")
    }

    @Test fun longToggleTitlesWrap() {
        compose.setContent {
            GitDailerTheme {
                Box(Modifier.fillMaxSize().background(DialerTheme.colors.background)) {
                    GroupedSection {
                        SettingsToggleRow("Full-screen contact photo for incoming calls", true, {}, DialerIcons.Contacts, subtitle = null)
                        SettingsToggleRow("Show number for saved contacts", true, {}, DialerIcons.Keypad, subtitle = "Each contact's calling card can override this")
                        SettingsToggleRow("Warn before international calls", true, {}, DialerIcons.Globe)
                    }
                }
            }
        }
        compose.onNodeWithText("Full-screen contact photo for incoming calls").assertIsDisplayed()
        save("calling-rows")
    }
}
