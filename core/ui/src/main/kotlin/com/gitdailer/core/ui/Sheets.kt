package com.gitdailer.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.gitdailer.core.designsystem.theme.DialerTheme

data class SheetAction(val label: String, val icon: ImageVector, val destructive: Boolean = false, val onClick: () -> Unit)

/** Glassy bottom action sheet (long-press menus). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(title: String?, subtitle: String? = null, actions: List<SheetAction>, onDismiss: () -> Unit) {
    val colors = DialerTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.surfaceElevated) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
            if (title != null) {
                Text(title, style = DialerTheme.typography.headline, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 24.dp))
                if (subtitle != null) Text(subtitle, style = DialerTheme.typography.footnote, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 24.dp))
                Spacer(Modifier.size(8.dp))
            }
            actions.forEach { a ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { onDismiss(); a.onClick() }.padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (a.destructive) colors.danger else colors.textPrimary
                    Icon(a.icon, null, tint = tint, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(a.label, style = DialerTheme.typography.body, color = tint)
                }
            }
        }
    }
}

/**
 * Returns an action that requests [permissions]; once the system stops showing the dialog
 * (permanently denied), the same action opens the app's settings page instead.
 */
@Composable
fun rememberPermissionAction(permissions: List<String>, onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        askedOnce = true
        onResult(result.values.all { it } && result.isNotEmpty())
    }
    return {
        val activity = context.findActivity()
        val missing = permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        val blocked = askedOnce && activity != null && missing.none { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
        when {
            missing.isEmpty() -> onResult(true)
            blocked -> runCatching { context.startActivity(appSettingsIntent(context.packageName)) }
            else -> launcher.launch(missing.toTypedArray())
        }
    }
}

/**
 * Asks for call-log access the way Google Play requires: only the default phone app may hold it, so
 * when Git Dailer isn't the default yet this first asks to become the phone app, then (if accepted)
 * for the call log. Declining the role never leads to a call-log prompt.
 */
@Composable
fun rememberCallLogAction(onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val role = remember { com.gitdailer.core.common.RoleManagerDialerRole(context.applicationContext) }
    val askPermission = rememberPermissionAction(com.gitdailer.core.common.AppPermission.CALL_LOG.permissions, onResult)
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (role.isHeld()) askPermission() else onResult(false)
    }
    return {
        val intent = if (role.isHeld()) null else role.requestIntent()
        when {
            role.isHeld() -> askPermission()
            intent != null -> runCatching { roleLauncher.launch(intent) }.onFailure { onResult(false) }
            else -> onResult(false)
        }
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
