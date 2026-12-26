package com.gitdailer.feature.settings

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.gitdailer.core.designsystem.component.Banner
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SubtitleText
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.ui.rememberPermissionAction

private data class PermissionItem(
    @StringRes val title: Int,
    val permissions: List<String>,
    /** For special access granted in system settings rather than by a runtime dialog. */
    val settingsIntent: ((Context) -> Intent)? = null,
    val isGranted: (Context) -> Boolean,
)

private fun granted(c: Context, vararg p: String) = p.all { ContextCompat.checkSelfPermission(c, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }

private fun appDetails(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))

private fun permissionItems(): List<PermissionItem> = buildList {
    add(PermissionItem(R.string.perm_phone, listOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)) {
        granted(it, Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
    })
    add(PermissionItem(R.string.perm_call_log, listOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG)) {
        granted(it, Manifest.permission.READ_CALL_LOG)
    })
    add(PermissionItem(R.string.perm_contacts, listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)) {
        granted(it, Manifest.permission.READ_CONTACTS)
    })
    if (Build.VERSION.SDK_INT >= 33) add(PermissionItem(R.string.perm_notifications, listOf(Manifest.permission.POST_NOTIFICATIONS)) {
        granted(it, Manifest.permission.POST_NOTIFICATIONS)
    })
    if (Build.VERSION.SDK_INT >= 31) add(PermissionItem(R.string.perm_bluetooth, listOf(Manifest.permission.BLUETOOTH_CONNECT)) {
        granted(it, Manifest.permission.BLUETOOTH_CONNECT)
    })
    if (Build.VERSION.SDK_INT >= 34) add(PermissionItem(
        R.string.perm_fullscreen, emptyList(),
        settingsIntent = { c -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", c.packageName, null)) },
    ) { it.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true })
}

@Composable
internal fun PermissionsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val items = remember { permissionItems() }
    SettingsPageFrame(stringResource(R.string.permissions), onBack) {
        item { Footnote(stringResource(R.string.permissions_intro)) }
        item {
            @Suppress("UNUSED_EXPRESSION") tick // re-read grant state on resume
            GroupedSection {
                items.forEachIndexed { i, p ->
                    val ok = p.isGranted(context)
                    // Call log goes through the default-phone-app request first (Play policy).
                    val request = when {
                        p.title == R.string.perm_call_log -> com.gitdailer.core.ui.rememberCallLogAction { tick++ }
                        p.permissions.isNotEmpty() -> rememberPermissionAction(p.permissions) { tick++ }
                        else -> null
                    }
                    SettingsNavRow(
                        title = stringResource(p.title),
                        value = stringResource(if (ok) R.string.granted else R.string.not_granted),
                        onClick = {
                            when {
                                ok || p.settingsIntent != null -> openSettings(context, p.settingsIntent?.invoke(context) ?: appDetails(context))
                                request != null -> request()
                            }
                        },
                    )
                    if (i < items.lastIndex) RowSeparator(inset = 16.dp)
                }
            }
        }
    }
}

private fun openSettings(context: Context, intent: Intent) {
    try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {
        runCatching { context.startActivity(appDetails(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

@Composable
internal fun DiagnosticsPage(onBack: () -> Unit, appVersion: String) {
    val vm: SettingsViewModel = hiltViewModel()
    val context = LocalContext.current
    var report by remember { mutableStateOf(vm.diagnostics()) }
    val device = "Git Dailer $appVersion · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"
    SettingsPageFrame(stringResource(R.string.diagnostics), onBack) {
        item { SectionHeader(stringResource(R.string.diagnostics_device)) }
        item { Footnote(device) }
        item {
            GroupedSection {
                SelectionContainer {
                    Text(
                        report.ifBlank { stringResource(R.string.diagnostics_empty) },
                        style = DialerTheme.typography.caption.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        color = DialerTheme.colors.textSecondary,
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                    )
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                PillButton(stringResource(R.string.diagnostics_share), {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Git Dailer diagnostics")
                        .putExtra(Intent.EXTRA_TEXT, device + "\n\n" + report)
                    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, Modifier.fillMaxWidth(), icon = DialerIcons.Share, enabled = report.isNotBlank())
                Spacer(Modifier.height(10.dp))
                PillButton(stringResource(R.string.diagnostics_clear), { vm.clearDiagnostics(); report = "" }, Modifier.fillMaxWidth(), style = PillStyle.Soft, enabled = report.isNotBlank())
            }
        }
    }
}

@Composable
internal fun AboutPage(onBack: () -> Unit, appVersion: String, onLicences: () -> Unit, onDiagnostics: () -> Unit = {}) {
    // Owner, 26 Dec 2026: no paragraphs on the page; they open from the info icon.
    var info by rememberSaveable { mutableStateOf(false) }
    if (info) AlertDialog(
        onDismissRequest = { info = false }, title = { Text(stringResource(R.string.about_privacy)) },
        text = { Text(stringResource(R.string.about_privacy_body) + "\n\n" + stringResource(R.string.about_free_forever)) },
        confirmButton = { TextButton(onClick = { info = false }) { Text(stringResource(R.string.done)) } },
    )
    SettingsPageFrame(stringResource(R.string.about), onBack, actions = {
        com.gitdailer.core.designsystem.component.BareIconButton(DialerIcons.InfoOutline, stringResource(R.string.about_privacy), { info = true })
    }) {
        item {
            GroupedSection {
                DialerRow(stringResource(R.string.version), trailing = { Text(appVersion, color = DialerTheme.colors.textSecondary, style = DialerTheme.typography.callout) })
                RowSeparator(inset = 16.dp)
                SettingsNavRow(stringResource(R.string.licences), onLicences)
                RowSeparator(inset = 16.dp)
                val context = androidx.compose.ui.platform.LocalContext.current
                SettingsNavRow(stringResource(R.string.privacy_policy), { com.gitdailer.core.common.Links.open(context, com.gitdailer.core.common.Links.PRIVACY) })
                RowSeparator(inset = 16.dp)
                SettingsNavRow(stringResource(R.string.delete_account_data), { com.gitdailer.core.common.Links.open(context, com.gitdailer.core.common.Links.DELETE_ACCOUNT) })
                RowSeparator(inset = 16.dp)
                SettingsNavRow(stringResource(R.string.diagnostics), onDiagnostics)
            }
        }
    }
}

private data class Library(val name: String, val owner: String, val licence: String, @RawRes val text: Int, val adapted: Boolean = false)

private val LIBRARIES = listOf(
    Library("OpenDialer", "The OpenDialer authors", "Apache License 2.0", R.raw.license_apache_2_0, adapted = true),
    Library("Android Open Source Project — Dialer", "The Android Open Source Project", "Apache License 2.0", R.raw.license_apache_2_0, adapted = true),
    Library("AndroidX & Jetpack Compose", "The Android Open Source Project", "Apache License 2.0", R.raw.license_apache_2_0),
    Library("Kotlin & kotlinx.coroutines", "JetBrains s.r.o.", "Apache License 2.0", R.raw.license_apache_2_0),
    Library("Dagger & Hilt", "The Dagger Authors", "Apache License 2.0", R.raw.license_apache_2_0),
    Library("libphonenumber", "Google LLC", "Apache License 2.0", R.raw.license_apache_2_0),
    Library("Coil", "Coil Contributors", "Apache License 2.0", R.raw.license_apache_2_0),
    Library("Haze", "Chris Banes", "Apache License 2.0", R.raw.license_apache_2_0),
    Library("Vosk speech recognition", "Alpha Cephei Inc", "Apache License 2.0", R.raw.license_apache_2_0),
    Library("Kaldi speech recognition toolkit", "The Kaldi authors", "Apache License 2.0", R.raw.license_apache_2_0),
    Library("Java Native Access (JNA)", "The JNA authors", "Apache License 2.0", R.raw.license_apache_2_0),
    Library("Inter typeface", "The Inter Project Authors", "SIL Open Font License 1.1", R.raw.license_ofl_1_1),
)

@Composable
internal fun LicencesPage(onBack: () -> Unit) {
    val resources = LocalResources.current
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    SettingsPageFrame(stringResource(R.string.licences), onBack) {
        item {
            GroupedSection {
                LIBRARIES.forEachIndexed { i, lib ->
                    DialerRow(
                        title = lib.name,
                        onClick = { open = i },
                        onClickLabel = stringResource(R.string.licence_view),
                    )
                    if (i < LIBRARIES.lastIndex) RowSeparator(inset = 16.dp)
                }
            }
        }
    }
    open?.let { i ->
        val lib = LIBRARIES[i]
        val text = remember(lib.text) { runCatching { resources.openRawResource(lib.text).bufferedReader().use { it.readText() } }.getOrDefault("") }
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(lib.name) },
            text = {
                // The author, the licence and "adapted" moved here from the list (the page shows names only).
                Text(listOfNotNull(lib.owner, lib.licence, if (lib.adapted) stringResource(R.string.licence_modified) else null).joinToString(" · ") + "\n\n" + text, Modifier.verticalScroll(rememberScrollState()), style = DialerTheme.typography.caption.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp))
            },
            confirmButton = { TextButton(onClick = { open = null }) { Text(stringResource(R.string.done)) } },
        )
    }
}
