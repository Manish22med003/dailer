package com.gitdailer.phone.play

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import com.gitdailer.phone.dismissAppCallsAsk
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.gitdailer.data.local.AppDatabase
import com.gitdailer.data.local.CallArchiveEntity
import com.gitdailer.data.local.ContactNoteEntity
import com.gitdailer.data.local.KeystoreFieldCipher
import com.gitdailer.feature.incall.InCallActivity
import com.gitdailer.phone.MainActivity
import com.gitdailer.phone.MainViewModel
import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.CallsState
import com.gitdailer.telecom.core.Capability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.Security

/**
 * Google Play phone screenshots: 1080×1920 PNG (360×640 dp at xxhdpi), light theme, made-up demo
 * data only. Written to app/build/play-screenshots/. Run: ./gradlew :app:testDebugUnitTest --tests '*PlayScreenshots*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi")
class PlayScreenshots {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Before fun demo() {
        Security.removeProvider("AndroidKeyStore")
        Security.insertProviderAt(FakeAndroidKeyStore(), 1)
        Robolectric.setupContentProvider(DemoContactsProvider::class.java, ContactsContract.AUTHORITY)
        Robolectric.setupContentProvider(DemoCallLogProvider::class.java, CallLog.AUTHORITY)
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG, Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        val db = androidx.room.Room.databaseBuilder(app, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
        val now = System.currentTimeMillis()
        runBlocking {
            val enc = KeystoreFieldCipher().encrypt(Demo.note)
            db.notes().upsert(ContactNoteEntity(0, "demo-1", enc, now - 86_400_000, now - 86_400_000))

            val rows = (0 until 90).map { i ->
                val p = Demo.people[(i * 7 + i / 3) % 6]
                val type = listOf("OUTGOING", "INCOMING", "INCOMING", "MISSED", "OUTGOING")[i % 5]
                CallArchiveEntity(
                    date = now - i * 7L * 60 * 60 * 1000 / 2, number = p.normalized, type = type, normalizedNumber = p.normalized,
                    durationSeconds = if (type == "MISSED") 0 else (40L + (i * 97) % 1400), phoneAccountComponent = null, phoneAccountId = null,
                    cachedName = p.name, presentation = "ALLOWED",
                )
            }
            db.callArchive().insertAll(rows)
        }
        db.close()
    }

    private fun save(name: String) {
        compose.waitForIdle()
        val dir = File("build/play-screenshots").apply { mkdirs() }
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitText(text: String, substring: Boolean = false) =
        compose.waitUntil(8_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

    private fun skipOnboarding() {
        compose.waitUntil(8_000) {
            compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithContentDescription("Recents").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("Not now").performClick()
        compose.waitUntil(8_000) { compose.onAllNodesWithContentDescription("Recents").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun screens() {
        val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:2742"), app, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(dial).use {
            skipOnboarding()
            waitText("Asha Rao"); save("01-keypad")
            compose.onNodeWithContentDescription("Recents").performClick(); waitText("Vikram Shah"); save("02-recents")
            compose.onNodeWithContentDescription("Contacts").performClick(); waitText("Asha Rao")
            compose.onAllNodesWithText("Asha Rao")[0].performClick(); waitText("Summarise", substring = true)
            compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.55f) }
            compose.mainClock.advanceTimeBy(1_000); save("03-contact")
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithContentDescription("Recents").performClick(); compose.waitForIdle()
            run { compose.dismissAppCallsAsk(); compose.onNodeWithContentDescription("More options").performClick(); compose.waitForIdle(); compose.onNodeWithText("Call statistics").performClick() }; waitText("Talk time")
            save("05-statistics")
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            run { compose.dismissAppCallsAsk(); compose.onNodeWithContentDescription("More options").performClick(); compose.waitForIdle(); compose.onNodeWithText("Settings").performClick() }; waitText("Spam & protection")
            compose.onNodeWithText("Spam & protection").performClick(); compose.waitForIdle(); save("06-protection")

            // A demo call in the app's call state, then the in-call screen.
            it.onActivity { a ->
                val vm = ViewModelProvider(a)[MainViewModel::class.java]
                val flow = vm.calls.javaClass.declaredFields.map { f -> f.isAccessible = true; f.get(vm.calls) }.first { v -> v is MutableStateFlow<*> }
                @Suppress("UNCHECKED_CAST")
                (flow as MutableStateFlow<CallsState>).value = CallsState(listOf(CallSnapshot(
                    id = "demo", state = CallState.ACTIVE, isIncoming = true, number = "+919876501234", isHidden = false,
                    capabilities = setOf(Capability.HOLD, Capability.MUTE), simLabel = "Jio", connectedAtMillis = System.currentTimeMillis() - 187_000,
                    displayName = "Asha Rao", numberLabel = "Mobile", lookupKey = "demo-1", location = "India", isHdAudio = true,
                )))
            }
        }
        ActivityScenario.launch(InCallActivity::class.java).use {
            waitText("Asha Rao"); save("04-in-call")
        }
    }

}
