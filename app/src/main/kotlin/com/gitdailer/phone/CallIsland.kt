package com.gitdailer.phone

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.feature.incall.InCallActivity
import com.gitdailer.telecom.CallController
import com.gitdailer.telecom.core.CallDuration
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.CallsState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A floating call pill at the top of the screen while a call is live and Git Dailer is in the background.
 * Compact it shows the timer and a voice level; tap to expand for mute, speaker, open and end.
 *
 * Uses the public "Display over other apps" permission, which the user grants in Android settings; without
 * it nothing is shown and the normal call notification stays the way back to the call. Android always draws
 * its own status bar above app overlays, so the pill sits just below it.
 */
@Singleton
class CallIsland @Inject constructor(
    @ApplicationContext private val context: Context,
    private val calls: CallController,
    private val settings: SettingsRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val foreground = MutableStateFlow(false)
    private var started = 0
    internal var view: ComposeView? = null
        private set
    private var owner: OverlayOwner? = null
    internal var params: WindowManager.LayoutParams? = null
        private set
    /** Expanded card vs compact pill. The window resizes only at the start (expand) or end (collapse) of the animation. */
    internal var expanded by mutableStateOf(false)
        private set
    private val density get() = context.resources.displayMetrics.density
    private fun px(dp: Int) = (dp * density).toInt()
    private val shrink = Runnable { if (!expanded) resizeWindow(false) }

    fun start(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) { started++; foreground.value = true }
            override fun onActivityStopped(a: Activity) { started = (started - 1).coerceAtLeast(0); foreground.value = started > 0 }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
        // Views may only be created on the main thread; the app scope runs on a background pool. Any failure is
        // logged and swallowed: the pill must never take down the dialer (or the call notification with it).
        val guard = CoroutineExceptionHandler { _, e -> AppLog.w("call pill failed", e); runCatching { hide() } }
        scope.launch(Dispatchers.Main.immediate + guard) {
            combine(calls.state.map(::isLive).distinctUntilChanged(), foreground, settings.behaviour.map { it.floatingCall }.distinctUntilChanged()) { live, fg, on ->
                shouldShow(live, fg, on)
            }.distinctUntilChanged().collect { show -> if (show) safeShow() else hide() }
        }
    }


    private fun safeShow() {
        try { show() } catch (e: Throwable) { AppLog.w("call pill not shown", e); runCatching { hide() } }
    }

    internal fun show() {
        if (view != null || !Settings.canDrawOverlays(context)) return
        val o = OverlayOwner().also { it.resume() }
        val v = ComposeView(context).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent { Island(calls, expanded, ::toggle, ::collapse, ::openCall) }
        }
        expanded = false
        val lp = WindowManager.LayoutParams(
            px(COMPACT_W), px(COMPACT_H),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = statusBarHeight() + (4 * context.resources.displayMetrics.density).toInt()
            title = "Git Dailer call"
        }
        try {
            wm.addView(v, lp); view = v; owner = o; params = lp
        } catch (e: Exception) {
            o.destroy(); throw e
        }
    }

    internal fun hide() {
        val v = view ?: return
        view = null
        v.removeCallbacks(shrink)
        runCatching { wm.removeViewImmediate(v) }
        params = null; expanded = false
        owner?.destroy(); owner = null
    }

    internal fun toggle() { if (expanded) collapse() else expand() }

    private fun expand() {
        view?.removeCallbacks(shrink)
        resizeWindow(true)
        expanded = true
    }

    private fun collapse() {
        if (!expanded) return
        expanded = false
        view?.postDelayed(shrink, ANIM_MS + 40L)
    }

    private fun resizeWindow(big: Boolean) {
        val v = view ?: return
        val lp = params ?: return
        val w = px(if (big) EXPANDED_W else COMPACT_W); val h = px(if (big) EXPANDED_H else COMPACT_H)
        if (lp.width == w && lp.height == h) return
        lp.width = w; lp.height = h
        runCatching { wm.updateViewLayout(v, lp) }
    }

    private fun openCall() {
        collapse()
        runCatching { context.startActivity(Intent(context, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun statusBarHeight(): Int {
        if (Build.VERSION.SDK_INT >= 30) {
            return wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars()).top
        }
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else (24 * context.resources.displayMetrics.density).toInt()
    }

    companion object {
        internal const val COMPACT_W = 172
        internal const val COMPACT_H = 36
        internal const val EXPANDED_W = 336
        internal const val EXPANDED_H = 172
        internal const val ANIM_MS = 220
        /** A live call that isn't ringing (ringing uses the full-screen call screen instead). */
        internal fun isLive(s: CallsState): Boolean {
            val p = s.primary ?: return false
            return s.hasCalls && !p.state.isIncomingRinging
        }
        internal fun shouldShow(live: Boolean, appInForeground: Boolean, enabled: Boolean) = live && !appInForeground && enabled
        fun canShow(context: Context) = Settings.canDrawOverlays(context)
        fun permissionIntent(context: Context): Intent =
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** Compose needs a lifecycle and saved-state owner; an overlay window has neither, so it gets this one. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this).apply { performRestore(null) }
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    fun resume() { registry.currentState = Lifecycle.State.RESUMED }
    fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
}

private val Green = Color(0xFF30D158)
private val Red = Color(0xFFFF453A)
private val Amber = Color(0xFFFFB340)

@Composable
private fun Island(controller: CallController, expanded: Boolean, toggle: () -> Unit, collapse: () -> Unit, openCall: () -> Unit) {
    val s by controller.state.collectAsState()
    val p = s.primary ?: return
    // An expanded card folds back on its own, so it never sits over other apps for long.
    LaunchedEffect(expanded, s.audio.muted, s.audio.isSpeaker) { if (expanded) { delay(6_000); collapse() } }
    val connectedAt = p.connectedAtMillis
    val elapsed by produceState(0L, connectedAt) {
        while (connectedAt != null) { value = (System.currentTimeMillis() - connectedAt) / 1000; delay(1000) }
    }
    val held = p.state == CallState.HOLDING
    val status = when {
        held -> stringResource(R.string.island_on_hold)
        connectedAt == null -> stringResource(R.string.pill_calling)
        else -> CallDuration.format(elapsed)
    }
    val tint = if (held) Amber else Green
    val talking = !held && connectedAt != null
    val name = p.displayName ?: p.number.takeUnless { p.isHidden || it.isBlank() } ?: stringResource(R.string.ongoing_call)

    val spec = tween<androidx.compose.ui.unit.Dp>(CallIsland.ANIM_MS, easing = FastOutSlowInEasing)
    val w by animateDpAsState(if (expanded) CallIsland.EXPANDED_W.dp else CallIsland.COMPACT_W.dp, spec, label = "w")
    val h by animateDpAsState(if (expanded) CallIsland.EXPANDED_H.dp else CallIsland.COMPACT_H.dp, spec, label = "h")
    val r by animateDpAsState(if (expanded) 32.dp else 18.dp, spec, label = "r")

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.size(w, h).clip(RoundedCornerShape(r)).background(Color.Black)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.island_expand), onClick = toggle),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Each layout is drawn at its final size and only faded, so nothing reflows while the shape animates.
            AnimatedVisibility(!expanded, enter = fadeIn(tween(120, delayMillis = 100)), exit = fadeOut(tween(70))) {
                Row(Modifier.requiredSize(CallIsland.COMPACT_W.dp, CallIsland.COMPACT_H.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(DialerIcons.Call, null, tint = tint, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(status, color = tint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                    Bars(active = talking, tint = tint)
                }
            }
            AnimatedVisibility(expanded, enter = fadeIn(tween(140, delayMillis = 90)), exit = fadeOut(tween(70))) {
                Column(Modifier.requiredSize(CallIsland.EXPANDED_W.dp, CallIsland.EXPANDED_H.dp).padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                            Icon(DialerIcons.Call, null, tint = tint, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = openCall)) {
                            Text(name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(status, color = tint, fontSize = 13.sp, maxLines = 1)
                        }
                        Bars(active = talking, tint = tint)
                    }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        RoundAction(if (s.audio.muted) DialerIcons.Mute else DialerIcons.Mic,
                            stringResource(if (s.audio.muted) R.string.island_unmute else R.string.island_mute), s.audio.muted) { controller.setMuted(!s.audio.muted) }
                        RoundAction(DialerIcons.Speaker, stringResource(R.string.island_speaker), s.audio.isSpeaker) { controller.toggleSpeaker() }
                        if (connectedAt != null) RoundAction(DialerIcons.Hold, stringResource(R.string.island_hold), held) { controller.toggleHold(p.id) }
                        RoundAction(DialerIcons.Keypad, stringResource(R.string.island_open), false, onClick = openCall)
                        RoundAction(DialerIcons.CallEnd, stringResource(R.string.island_end), false, background = Red) { collapse(); controller.end(p.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, on: Boolean, background: Color? = null, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(52.dp).clip(CircleShape)
                .background(background ?: if (on) Color.White else Color.White.copy(alpha = 0.16f))
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = if (on && background == null) Color.Black else Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, maxLines = 1)
    }
}

/** Four bars that move like a voice level while talking; still when held or connecting. */
@Composable
private fun Bars(active: Boolean, tint: Color) {
    val t = rememberInfiniteTransition(label = "bars")
    Row(Modifier.height(16.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(4) { i ->
            val v by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(listOf(480, 620, 540, 700)[i], delayMillis = i * 80,
                easing = if (i % 2 == 0) FastOutSlowInEasing else LinearEasing), RepeatMode.Reverse), label = "b$i")
            Box(Modifier.width(3.dp).fillMaxHeight(if (active) v else listOf(0.4f, 0.7f, 0.55f, 0.4f)[i]).clip(CircleShape).background(tint))
        }
    }
}

