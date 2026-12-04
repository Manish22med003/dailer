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
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SmartViewModel @Inject constructor(private val ai: OnDeviceAi) : ViewModel() {
    val status = ai.status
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

    SettingsPageFrame(stringResource(R.string.smart_features), onBack) {
        item {
            GroupedSection {
                SettingsToggleRow(stringResource(R.string.ai_enable), s.enabled, vm::setEnabled, icon = DialerIcons.Sparkle, iconTint = SettingsIndigo,
                    subtitle = stringResource(
                        when (s.active) {
                            AiEngineKind.GEMINI_NANO -> R.string.ai_active_nano
                            AiEngineKind.LOCAL_MODEL -> R.string.ai_active_local
                            null -> if (s.enabled) R.string.ai_no_engine else R.string.ai_enable_sub
                        },
                    ))
            }
        }
        item { Footnote(stringResource(R.string.ai_privacy)) }
        item { SectionHeader(stringResource(R.string.ai_engines)) }
        item {
            GroupedSection {
                val nanoValue = stringResource(
                    when (s.nano) {
                        NanoState.READY -> R.string.ai_nano_ready
                        NanoState.DOWNLOADABLE -> R.string.ai_nano_download
                        NanoState.DOWNLOADING -> R.string.ai_nano_downloading
                        NanoState.UNAVAILABLE -> R.string.ai_nano_unavailable
                        NanoState.UNKNOWN -> R.string.ai_nano_checking
                    },
                )
                SettingsNavRow(
                    stringResource(R.string.ai_nano), { if (s.nano == NanoState.DOWNLOADABLE && !vm.busy) vm.downloadNano() },
                    icon = DialerIcons.Sparkle, iconTint = SettingsBlue, value = nanoValue, subtitle = stringResource(R.string.ai_nano_sub),
                )
                RowSeparator(inset = 60.dp)
                val name = s.localModelName
                if (name == null) {
                    SettingsNavRow(
                        stringResource(R.string.ai_local_import), { if (!vm.busy) picker.launch(arrayOf("*/*")) },
                        icon = DialerIcons.Download, iconTint = SettingsTeal,
                        value = if (vm.busy) stringResource(R.string.ai_importing) else null, subtitle = stringResource(R.string.ai_local_sub),
                    )
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.ai_local_get), {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MODEL_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }, icon = DialerIcons.Web, iconTint = SettingsGray, subtitle = stringResource(R.string.ai_local_get_sub))
                } else {
                    SettingsNavRow(name, {}, icon = DialerIcons.Download, iconTint = SettingsTeal, value = Formatter.formatShortFileSize(context, s.localModelBytes))
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.ai_local_remove), vm::remove, icon = DialerIcons.Delete, destructive = true)
                }
            }
        }
        item { Footnote(stringResource(R.string.ai_engines_note)) }
        item { SectionHeader(stringResource(R.string.smart_data)) }
        item {
            GroupedSection {
                SettingsToggleRow(
                    stringResource(R.string.smart_calendar), calendarGranted,
                    { on ->
                        if (on) calendarRequest.launch(Manifest.permission.READ_CALENDAR)
                        else runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
                    },
                    icon = DialerIcons.Calendar, iconTint = SettingsRed, subtitle = stringResource(R.string.smart_calendar_sub),
                )
            }
        }
        item { Footnote(stringResource(R.string.smart_works_without_ai)) }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

private const val MODEL_PAGE = "https://huggingface.co/litert-community/gemma-3-270m-it"
