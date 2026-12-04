package com.gitdailer.phone

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telephony.TelephonyManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.ui.CallRequest
import com.gitdailer.core.ui.rememberCallLauncher
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Forced update (owner decision): when Google Play has a newer version, the app asks for it with Play's
 * full-screen IMMEDIATE update and, if that is cancelled, locks everything except calls. Never locked:
 * incoming calls and the in-call screen (separate activity and service) and emergency dialling.
 * Only for installs from Google Play, never in debug builds. The app only asks Play whether an update
 * exists; nothing is sent anywhere else.
 */
object UpdatePolicy {
    const val PLAY_STORE = "com.android.vending"

    fun appliesTo(debug: Boolean, installer: String?): Boolean = !debug && installer == PLAY_STORE

    fun shouldForce(availability: Int, immediateAllowed: Boolean): Boolean =
        immediateAllowed && (availability == UpdateAvailability.UPDATE_AVAILABLE ||
            availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS)

    val type: Int = AppUpdateType.IMMEDIATE

    fun installer(context: Context): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        else @Suppress("DEPRECATION") context.packageManager.getInstallerPackageName(context.packageName)
    }.getOrNull()

    fun playListing(context: Context) = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** Full-screen "Update Git Dailer to continue", with emergency calling always available. */
@Composable
fun UpdateRequiredScreen(onUpdate: () -> Unit) {
    val colors = DialerTheme.colors
    var emergency by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp)) {
        Column(Modifier.align(Alignment.Center).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(DialerIcons.Info, null, tint = colors.accent, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.update_title), style = DialerTheme.typography.title, color = colors.textPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.update_body), style = DialerTheme.typography.body, color = colors.textSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            PillButton(stringResource(R.string.update_action), onUpdate, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            PillButton(stringResource(R.string.update_emergency), { emergency = true }, Modifier.fillMaxWidth(), style = PillStyle.Plain)
        }
    }
    if (emergency) EmergencyDialDialog { emergency = false }
}

/** Dials only numbers the network recognises as emergency numbers (112, 911, 108, 100…). */
@Composable
private fun EmergencyDialDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberCallLauncher()
    var number by remember { mutableStateOf("") }
    val isEmergency = number.isNotBlank() &&
        runCatching { context.getSystemService(TelephonyManager::class.java)?.isEmergencyNumber(number) == true }.getOrDefault(false)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_emergency)) },
        text = {
            OutlinedTextField(number, { v -> number = v.filter { it.isDigit() || it == '+' }.take(8) }, singleLine = true,
                label = { Text(stringResource(R.string.update_emergency_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        },
        confirmButton = {
            TextButton(onClick = { launcher.call(CallRequest(number, null)); onDismiss() }, enabled = isEmergency) {
                Text(stringResource(R.string.update_emergency_call))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
