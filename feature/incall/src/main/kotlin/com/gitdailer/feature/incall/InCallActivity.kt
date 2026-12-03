package com.gitdailer.feature.incall

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.theme.GitDailerTheme
import com.gitdailer.core.model.AppearanceSettings
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.telecom.CallUiIntents
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Full-screen call UI. Shown over the lock screen (showWhenLocked) but never dismisses the
 * keyguard on its own: unlocking stays the user's choice.
 */
@AndroidEntryPoint
class InCallActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var intents: CallUiIntents

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val appearance by settings.appearance.collectAsStateWithLifecycle(AppearanceSettings())
            GitDailerTheme(appearance.copy(themeMode = com.gitdailer.core.model.ThemeMode.DARK), systemReducedMotion = reducedMotion(this)) {
                InCallScreen(
                    onFinished = { finishAndRemoveTask() },
                    onAddCall = { runCatching { startActivity(intents.dial(this, "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                )
            }
        }
    }

    private fun reducedMotion(context: Context) =
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
}
