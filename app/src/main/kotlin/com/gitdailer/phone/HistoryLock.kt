package com.gitdailer.phone

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

/**
 * In-memory unlock state for "Lock call history". Unlocking lasts while the app is in use and
 * expires a minute after it leaves the screen. Only call history is gated: the keypad, contacts
 * and calling (emergency numbers included) never are.
 */
object HistoryLock {
    private const val GRACE_MS = 60_000L
    var unlocked by mutableStateOf(false)
        private set
    private var stoppedAt = 0L

    fun onStop() { stoppedAt = SystemClock.elapsedRealtime() }
    fun onStart() {
        if (unlocked && stoppedAt != 0L && SystemClock.elapsedRealtime() - stoppedAt > GRACE_MS) unlocked = false
    }

    /** With no screen lock there is nothing to check against, so locking would only lock the owner out. */
    fun canLock(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    fun authenticate(context: Context) {
        if (!canLock(context)) { unlocked = true; return }
        val builder = BiometricPrompt.Builder(context).setTitle(context.getString(R.string.lock_prompt))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION") builder.setDeviceCredentialAllowed(true)
        }
        runCatching {
            builder.build().authenticate(CancellationSignal(), context.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { unlocked = true }
                })
        }
    }
}

/** Shows [content] when the lock is off or unlocked; otherwise a calm locked state with an Unlock button. */
@Composable
fun HistoryGate(enabled: Boolean, padding: PaddingValues = PaddingValues(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    if (!enabled || HistoryLock.unlocked || !HistoryLock.canLock(context)) { content(); return }
    Column(
        Modifier.fillMaxSize().padding(padding).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(DialerIcons.Lock, null, tint = DialerTheme.colors.accent, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.lock_title), style = DialerTheme.typography.title, color = DialerTheme.colors.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.lock_desc), style = DialerTheme.typography.body, color = DialerTheme.colors.textSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        PillButton(stringResource(R.string.lock_unlock), onClick = { HistoryLock.authenticate(context) }, icon = DialerIcons.Lock)
    }
}
