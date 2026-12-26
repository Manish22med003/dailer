package com.gitdailer.phone

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
            run { compose.dismissAppCallsAsk(); compose.onNodeWithContentDescription("More options").performClick(); compose.waitForIdle(); compose.onNodeWithText("Settings").performClick() }; compose.waitForIdle(); save("5-settings")
            compose.onNodeWithText("Appearance").performClick(); compose.waitForIdle(); save("6-appearance")
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            compose.onNodeWithText("Smart features").performClick(); compose.waitForIdle(); save("6b-smart")
        }
    }

    @Test fun captureIcon() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File("build/screenshots").apply { mkdirs() }
        listOf("launcher" to R.mipmap.ic_launcher).forEach { (name, id) ->
            val d = ctx.getDrawable(id)!!
            val bmp = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            d.setBounds(0, 0, 432, 432); d.draw(c)
            File(dir, "icon-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun captureEditor() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.WRITE_CONTACTS)
        ActivityScenario.launch(MainActivity::class.java).use {
            skipOnboarding()
            compose.onNodeWithContentDescription("Contacts").performClick(); compose.waitForIdle()
            compose.onAllNodesWithContentDescription("New contact")[0].performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Save").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle(); save("9-new-contact")
        }
    }

    @Test fun captureAfterCallNote() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val intent = AppCallUiIntents().postCallNote(app, "+919876500001", "Mom", "lk-mom", System.currentTimeMillis(), voice = false)
        ActivityScenario.launch<MainActivity>(intent).use {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty() || compose.onAllNodesWithText("Call note").fetchSemanticsNodes().isNotEmpty()
            }
            if (compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("Not now").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Call note").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("What did you agree?", substring = true)
                .performTextInput("She wants the revised quote by email. Call her back tomorrow at 5 to confirm the delivery date.")
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Call back:", substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle(); save("10-after-call-note")
        }
    }

    /** 26 Dec 2026 improvements: Recents menu, quick response editor, scam shield page, calls from other apps. */
    @Test fun captureImprovements() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.READ_CONTACTS)
        ActivityScenario.launch(MainActivity::class.java).use {
            skipOnboarding()
            compose.onNodeWithContentDescription("Recents").performClick(); compose.waitForIdle()
            compose.dismissAppCallsAsk(); compose.onNodeWithContentDescription("More options").performClick(); compose.waitForIdle(); save("20-recents-menu")
            compose.onNodeWithText("Settings").performClick(); compose.waitForIdle()
            compose.onNodeWithText("Quick responses").performScrollTo().performClick(); compose.waitForIdle(); save("21-quick-responses")
            compose.onNodeWithText("Add response").performScrollTo().performClick(); compose.waitForIdle(); save("22-response-editor")
            // Close the editor sheet, then leave the page: back until the settings list shows again.
            var tries = 0
            while (compose.onAllNodesWithText("Appearance").fetchSemanticsNodes().isEmpty() && tries++ < 3) {
                it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            }
            runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performScrollToNode(androidx.compose.ui.test.hasText("Scam shield & family")) }; compose.onAllNodesWithText("Scam shield & family")[0].performClick(); compose.waitForIdle(); save("23-safety")
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performScrollToNode(androidx.compose.ui.test.hasText("Recents: calls from other apps")) }; compose.onAllNodesWithText("Recents: calls from other apps")[0].performClick(); compose.waitForIdle(); save("24-app-calls")
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performScrollToNode(androidx.compose.ui.test.hasText("Account")) }; compose.onAllNodesWithText("Account")[0].performClick(); compose.waitForIdle(); save("25-account")
        }
    }

    /** Seeds the private statistics archive with sample calls and renders the dashboard. */
    @Test fun captureStats() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.READ_CONTACTS)
        val db = androidx.room.Room.databaseBuilder(app, com.gitdailer.data.local.AppDatabase::class.java, com.gitdailer.data.local.AppDatabase.NAME)
            .addMigrations(*com.gitdailer.data.local.AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
        val now = System.currentTimeMillis()
        val people = listOf("+919876500001" to "Mom", "+919876500002" to "Rahul", "+919876500003" to "Office", "+14155550100" to null)
        val rows = (0 until 60).map { i ->
            val (num, name) = people[(i * 7 + i / 3) % people.size]
            val type = listOf("OUTGOING", "INCOMING", "INCOMING", "MISSED", "OUTGOING")[i % 5]
            com.gitdailer.data.local.CallArchiveEntity(
                date = now - i * 9L * 60 * 60 * 1000 / 3, number = num, type = type, normalizedNumber = num,
                durationSeconds = if (type == "MISSED") 0 else (30L + (i * 97) % 1500), phoneAccountComponent = null, phoneAccountId = null,
                cachedName = name, presentation = "ALLOWED",
            )
        }
        kotlinx.coroutines.runBlocking { db.callArchive().insertAll(rows) }
        db.close()
        ActivityScenario.launch(MainActivity::class.java).use {
            skipOnboarding()
            compose.onNodeWithContentDescription("Recents").performClick(); compose.waitForIdle()
            run { compose.dismissAppCallsAsk(); compose.onNodeWithContentDescription("Insights").performClick(); compose.waitForIdle(); compose.onNodeWithText("Statistics").performClick() }
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Talk time").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle(); save("7-stats-week")
            compose.onNodeWithText("Month").performClick(); compose.waitForIdle(); save("8-stats-month")
            compose.onNodeWithText("Who did I talk to most this month?").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("is at the top", substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle(); save("8b-stats-ask")
            compose.onNodeWithContentDescription("Clear question").performClick()
            compose.onNodeWithText("Missed calls this week").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("This week · Missed", substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle(); save("8c-stats-ask-missed")
        }
    }
}

@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class ScreenshotCaptureSmall : ScreenshotCapture() {
    override val suffix = "small"

}
