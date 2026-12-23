package com.gitdailer.feature.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.ai.AiEngineKind
import com.gitdailer.core.ai.NanoState
import com.gitdailer.core.ai.OnDeviceAi
import com.gitdailer.core.ai.ModelDownloadState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.designsystem.component.SettingsInfoRow
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SmartViewModel @Inject constructor(
    private val ai: OnDeviceAi,
    private val downloader: com.gitdailer.core.ai.ModelDownloader,
    private val accounts: com.gitdailer.core.common.AccountProvider,
    private val settings: com.gitdailer.data.preferences.SettingsRepository,
) : ViewModel() {
    /** AI is a Pro feature (always available in 1.0.0). */
    val isPro = settings.isPro.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, true)
    /** The owner's choice: AI asks for Google sign-in first (when the build turns it on). The AI still runs only on the phone. */
    fun needsSignIn(): Boolean = accounts.signInRequired && accounts.account.value == null
    /** [done] gets null on success, otherwise the message to show (R.string id; 0 when cancelled). */
    fun signIn(activity: android.app.Activity, done: (Int?) -> Unit) = viewModelScope.launch {
        val r = accounts.signIn(activity)
        done(if (r is com.gitdailer.core.common.SignInResult.Success) null else signInMessageRes(r))
    }
    val status = ai.status
    val download = downloader.state
    /** Size of Git Dailer's own model (call-history questions); 0 when not installed. */
    val headsBytes = downloader.installedBytes
    init { downloader.resume() }
    fun startDownload() = downloader.start()
    fun cancelDownload() = downloader.cancel()
    fun removeHeads() = downloader.remove()
    var busy by mutableStateOf(false); private set

    fun refresh() = viewModelScope.launch { ai.refresh() }
    fun setEnabled(on: Boolean) = viewModelScope.launch { ai.setEnabled(on) }
    fun downloadNano() = viewModelScope.launch { busy = true; runCatching { ai.downloadNano() }; busy = false }
    fun import(uri: Uri, done: (Boolean) -> Unit) = viewModelScope.launch { busy = true; val ok = ai.importModel(uri); busy = false; done(ok) }
    fun remove() = viewModelScope.launch { ai.removeModel() }
}

/** On-device AI engines and the optional data smart features may use. */
@Composable
internal fun SmartPage(onBack: () -> Unit) {
    val vm: SmartViewModel = hiltViewModel()
    val s by vm.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.refresh() }
    var calendarGranted by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        calendarGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { }
    }
    val calendarRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { calendarGranted = it }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri) { ok ->
            Toast.makeText(context, if (ok) R.string.ai_model_imported else R.string.ai_model_import_failed, Toast.LENGTH_LONG).show()
        }
    }

    val res = androidx.compose.ui.platform.LocalResources.current
    val dl by vm.download.collectAsStateWithLifecycle()
    val headsBytes by vm.headsBytes.collectAsStateWithLifecycle()
    var confirmDownload by remember { mutableStateOf(false) }
    // Sign-in gate: the action to run once the user has signed in.
    var afterSignIn by remember { mutableStateOf<(() -> Unit)?>(null) }
    val gated: (() -> Unit) -> Unit = { action ->
        when {
            !vm.isPro.value -> Toast.makeText(context, R.string.pro_feature, Toast.LENGTH_LONG).show()
            vm.needsSignIn() -> afterSignIn = action
            else -> action()
        }
    }
    afterSignIn?.let { action ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { afterSignIn = null },
            title = { androidx.compose.material3.Text(stringResource(R.string.ai_signin_title)) },
            text = { androidx.compose.material3.Text(stringResource(R.string.ai_signin_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    afterSignIn = null
                    (context as? android.app.Activity)?.let { act ->
                        vm.signIn(act) { msg ->
                            when (msg) {
                                null -> action()
                                0 -> Toast.makeText(context, R.string.ai_signin_off, Toast.LENGTH_LONG).show()
                                else -> Toast.makeText(context, res.getString(msg) + " " + res.getString(R.string.ai_signin_off), Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }) { androidx.compose.material3.Text(stringResource(R.string.account_continue)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { afterSignIn = null; Toast.makeText(context, R.string.ai_signin_off, Toast.LENGTH_LONG).show() }) {
                    androidx.compose.material3.Text(stringResource(R.string.not_now))
                }
            },
        )
    }
    var confirmCancel by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    if (confirmDownload) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmDownload = false },
        title = { androidx.compose.material3.Text(stringResource(R.string.ai_get_confirm_title)) },
        text = { androidx.compose.material3.Text(stringResource(R.string.ai_get_confirm_body)) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmDownload = false; vm.startDownload() }) { androidx.compose.material3.Text(stringResource(R.string.ai_get_yes)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDownload = false }) { androidx.compose.material3.Text(stringResource(R.string.cancel)) } },
    )
    if (confirmRemove) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { androidx.compose.material3.Text(stringResource(R.string.ai_heads_remove_title)) },
        text = { androidx.compose.material3.Text(stringResource(R.string.ai_heads_remove_body)) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmRemove = false; vm.removeHeads() }) { androidx.compose.material3.Text(stringResource(R.string.ai_heads_remove_yes)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmRemove = false }) { androidx.compose.material3.Text(stringResource(R.string.cancel)) } },
    )
    if (confirmCancel) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmCancel = false },
        title = { androidx.compose.material3.Text(stringResource(R.string.ai_cancel_title)) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmCancel = false; vm.cancelDownload() }) { androidx.compose.material3.Text(stringResource(R.string.ai_cancel_yes)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmCancel = false }) { androidx.compose.material3.Text(stringResource(R.string.ai_cancel_keep)) } },
    )

    SettingsPageFrame(stringResource(R.string.smart_features), onBack) {
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.ai_enable), s.enabled, { on -> if (on) gated { vm.setEnabled(true) } else vm.setEnabled(false) }, icon = DialerIcons.Sparkle, iconTint = SettingsIndigo,
                    subtitle = stringResource(
                        when (s.active) {
                            AiEngineKind.GEMINI_NANO -> R.string.ai_active_nano
                            AiEngineKind.LOCAL_MODEL -> R.string.ai_active_local
                            null -> if (!s.enabled) R.string.ai_enable_sub else if (headsBytes > 0) R.string.ai_active_local else R.string.ai_no_engine
                        },
                    ))
            }
        }
        item { SectionHeader(stringResource(R.string.ai_engines)) }
        item {
            GroupedSection {
                if (s.nano != NanoState.UNAVAILABLE && s.nano != NanoState.UNKNOWN) {
                    SettingsNavRow(
                        stringResource(R.string.ai_nano), { if (s.nano == NanoState.DOWNLOADABLE && !vm.busy) vm.downloadNano() },
                        icon = DialerIcons.Sparkle, iconTint = SettingsBlue,
                        value = stringResource(when (s.nano) {
                            NanoState.READY -> R.string.ai_nano_ready
                            NanoState.DOWNLOADING -> R.string.ai_nano_downloading
                            else -> R.string.ai_nano_download
                        }),
                    )
                    RowSeparator(inset = 60.dp)
                }
                // Git Dailer's own model (call-history questions): get, progress, or installed with a way to remove it.
                when (val d = dl) {
                    is ModelDownloadState.Downloading -> {
                        val known = d.total > 0 // false while the list of files is being fetched
                        val pct = if (known) (d.bytes * 100 / d.total).toInt().coerceIn(0, 100) else 0
                        SettingsNavRow(stringResource(R.string.ai_downloading), { confirmCancel = true }, icon = DialerIcons.Download, iconTint = SettingsTeal,
                            value = if (d.waitingForNetwork) stringResource(R.string.ai_waiting_network) else if (known) "$pct%" else null,
                            subtitle = if (known) Formatter.formatShortFileSize(context, d.bytes) + " / " + Formatter.formatShortFileSize(context, d.total) else null)
                        val bar = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        if (known) androidx.compose.material3.LinearProgressIndicator(progress = { d.bytes.toFloat() / d.total }, modifier = bar)
                        else androidx.compose.material3.LinearProgressIndicator(modifier = bar)
                    }
                    ModelDownloadState.Installing -> SettingsInfoRow(stringResource(R.string.ai_installing), icon = DialerIcons.Download, iconTint = SettingsTeal)
                    else -> if (headsBytes > 0) {
                        SettingsInfoRow(stringResource(R.string.ai_model_installed), icon = DialerIcons.Sparkle, iconTint = SettingsTeal,
                            value = Formatter.formatShortFileSize(context, headsBytes))
                        RowSeparator(inset = 60.dp)
                        SettingsNavRow(stringResource(R.string.ai_heads_remove), { confirmRemove = true }, icon = DialerIcons.Delete, destructive = true)
                    } else SettingsNavRow(stringResource(R.string.ai_get), { gated { confirmDownload = true } },
                        icon = DialerIcons.Download, iconTint = SettingsTeal, value = stringResource(R.string.ai_get_size),
                        subtitle = if (dl == ModelDownloadState.Failed) stringResource(R.string.ai_get_failed) else null)
                }
                RowSeparator(inset = 60.dp)
                // A model file the user brought (or the one earlier versions downloaded).
                val name = s.localModelName
                if (name == null) {
                    SettingsNavRow(
                        stringResource(R.string.ai_local_import), { if (!vm.busy) picker.launch(arrayOf("*/*")) },
                        icon = DialerIcons.Add, iconTint = SettingsGreen,
                        value = if (vm.busy) stringResource(R.string.ai_importing) else null,
                    )
                } else {
                    SettingsInfoRow(name, icon = DialerIcons.Sparkle, iconTint = SettingsGreen,
                        value = Formatter.formatShortFileSize(context, s.localModelBytes))
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.ai_local_remove), vm::remove, icon = DialerIcons.Delete, destructive = true)
                }
            }
        }
        item { SectionHeader(stringResource(R.string.smart_data)) }
        item {
            GroupedSection {
                SettingsToggleRow(
                    stringResource(R.string.smart_calendar), calendarGranted,
                    { on ->
                        if (on) calendarRequest.launch(Manifest.permission.READ_CALENDAR)
                        else runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
                    },
                    icon = DialerIcons.Calendar, iconTint = SettingsRed,
                )
            }
        }
        item { Footnote(stringResource(R.string.ai_privacy)) }
        // Every AI feature and where to find it, so none is hidden.
        item { SectionHeader(stringResource(R.string.ai_features)) }
        item {
            GroupedSection {
                AI_FEATURES.forEachIndexed { i, (title, where) ->
                    if (i > 0) RowSeparator(inset = 60.dp)
                    androidx.compose.foundation.layout.Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        com.gitdailer.core.designsystem.component.SettingsIcon(DialerIcons.Sparkle, SettingsPurple)
                        Spacer(Modifier.width(16.dp))
                        androidx.compose.foundation.layout.Column {
                            androidx.compose.material3.Text(stringResource(title), style = DialerTheme.typography.body, color = DialerTheme.colors.textPrimary)
                            androidx.compose.material3.Text(stringResource(where), style = DialerTheme.typography.footnote, color = DialerTheme.colors.textSecondary)
                        }
                    }
                }
            }
        }
        item { Footnote(stringResource(R.string.ai_features_foot)) }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

private val AI_FEATURES = listOf(
    R.string.aif_insights to R.string.aif_insights_where,
    R.string.aif_health to R.string.aif_health_where,
    R.string.aif_quiet to R.string.aif_quiet_where,
    R.string.aif_promises to R.string.aif_promises_where,
    R.string.aif_missed_draft to R.string.aif_missed_draft_where,
    R.string.aif_tidy to R.string.aif_tidy_where,
    R.string.aif_translate to R.string.aif_translate_where,
    R.string.aif_birthday to R.string.aif_birthday_where,
    R.string.aif_contact_ask to R.string.aif_contact_ask_where,
    R.string.aif_search to R.string.aif_search_where,
    R.string.aif_oneline to R.string.aif_oneline_where,
    R.string.aif_purpose to R.string.aif_purpose_where,
    R.string.aif_summary to R.string.aif_summary_where,
    R.string.aif_wrapped to R.string.aif_wrapped_where,
    R.string.aif_replies to R.string.aif_replies_where,
    R.string.aif_followups to R.string.aif_followups_where,
    R.string.aif_notes to R.string.aif_notes_where,
    R.string.aif_minutes to R.string.aif_minutes_where,
    R.string.aif_ask to R.string.aif_ask_where,
    R.string.aif_brief to R.string.aif_brief_where,
    R.string.aif_spam to R.string.aif_spam_where,
)
