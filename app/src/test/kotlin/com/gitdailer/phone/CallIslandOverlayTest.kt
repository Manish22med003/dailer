package com.gitdailer.phone

import android.app.Application
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.telecom.CallController
import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.CallsState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSettings
import java.lang.reflect.Proxy

/** The pill must show and draw during a live call without crashing the app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class CallIslandOverlayTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val state = MutableStateFlow(CallsState(listOf(
        CallSnapshot(id = "c", state = CallState.ACTIVE, isIncoming = false, number = "+911234567890", isHidden = false,
            connectedAtMillis = System.currentTimeMillis() - 65_000, displayName = "Asha"),
    )))

    // equals/hashCode must answer: Compose compares the controller when it recomposes, and a null from the
    // handler crashed later tests in the same run.
    private val controller = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(CallController::class.java)) { p, m, a ->
        when (m.name) { "getState" -> state; "equals" -> p === a?.get(0); "hashCode" -> System.identityHashCode(p); "toString" -> "FakeCallController"; else -> null }
    } as CallController

    // SettingsRepository only reads it in start(); show() doesn't, so a stub store is enough here.
    private val settings: SettingsRepository = SettingsRepository::class.java.constructors.first().let { c ->
        c.newInstance(Proxy.newProxyInstance(javaClass.classLoader, arrayOf(c.parameterTypes.first())) { p, m, a ->
            when (m.name) { "equals" -> p === a?.get(0); "hashCode" -> System.identityHashCode(p); "toString" -> "FakeStore"; else -> null }
        })
    } as SettingsRepository

    @Test fun showsAndDrawsDuringALiveCallThenHides() {
        ShadowSettings.setCanDrawOverlays(true)
        val island = CallIsland(app, controller, settings, CoroutineScope(Dispatchers.Main))
        island.show()
        shadowOf(Looper.getMainLooper()).idle()
        val v = island.view!!
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(v.measuredWidth).isGreaterThan(0)
        val density = app.resources.displayMetrics.density
        assertThat(island.params!!.width).isEqualTo((CallIsland.COMPACT_W * density).toInt())
        // Expanding grows the window first, then animates inside it.
        island.toggle()
        assertThat(island.expanded).isTrue()
        assertThat(island.params!!.width).isEqualTo((CallIsland.EXPANDED_W * density).toInt())
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
        // Collapsing animates first; the window shrinks only after the animation.
        island.toggle()
        assertThat(island.expanded).isFalse()
        assertThat(island.params!!.width).isEqualTo((CallIsland.EXPANDED_W * density).toInt())
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
        assertThat(island.params!!.width).isEqualTo((CallIsland.COMPACT_W * density).toInt())
        island.hide()
        assertThat(island.view).isNull()
    }

    @Test fun withoutOverlayPermissionNothingIsShown() {
        ShadowSettings.setCanDrawOverlays(false)
        val island = CallIsland(app, controller, settings, CoroutineScope(Dispatchers.Main))
        island.show()
        assertThat(island.view).isNull()
    }
}
