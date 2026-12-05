package com.gitdailer.feature.memory.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.component.SettingsToggleRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.recording.AudioImportManager
import com.gitdailer.core.recording.ModelState
import com.gitdailer.core.recording.OfflineModelManager
import com.gitdailer.core.recording.OnDeviceSpeechEngine
import com.gitdailer.data.memory.AsrEngine
import com.gitdailer.domain.memory.OfflineModel
import com.gitdailer.domain.memory.OfflineModelCatalog
import com.gitdailer.core.ui.ActionSheet
import com.gitdailer.core.ui.SheetAction
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.data.memory.MemoryArchive
import com.gitdailer.data.memory.MemoryPrefs
import com.gitdailer.data.memory.MemorySettings
import com.gitdailer.data.memory.PrivacyAndRetentionManager
import com.gitdailer.domain.memory.RetentionMode
import com.gitdailer.domain.memory.RetentionPolicy
import com.gitdailer.domain.memory.RetentionRule
import com.gitdailer.feature.memory.R
import com.gitdailer.feature.memory.pipeline.MemoryScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class MemorySettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: MemorySettings,
    private val repo: ConversationRepository,
    private val engine: OnDeviceSpeechEngine,
    private val models: OfflineModelManager,
    private val importer: AudioImportManager,
    private val archive: MemoryArchive,
    private val privacy: PrivacyAndRetentionManager,
    private val scheduler: MemoryScheduler,
) : ViewModel() {
    val prefs: StateFlow<MemoryPrefs> = settings.flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settings.get())
    val bytes = repo.observeAudioBytes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)
    val count = repo.observeCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val engineAvailable = engine.available()
    val modelStates: StateFlow<Map<String, ModelState>> = models.states
    fun downloadModel(id: String) = models.download(id)
    fun cancelModel(id: String) = models.cancel(id)
    fun deleteModel(id: String) = models.delete(id)
    fun setEngine(e: AsrEngine) = settings.setEngine(e)
    val callRecAvailable = com.gitdailer.core.recording.CallRecordingAccess.isAvailable(context)
    fun callRecEnabled() = com.gitdailer.core.recording.CallRecordingAccess.isEnabled(context)
    /** Opening Android's Accessibility settings from the notice counts as accepting it. */
    fun openCallRecSettings() { settings.setConsent(true); runCatching { context.startActivity(com.gitdailer.core.recording.CallRecordingAccess.settingsIntent()) } }
    fun setAutoRecord(on: Boolean) = settings.setAutoRecordCalls(on)
    /** Installed on-device languages, when Android reports them (Android 13+). */
    val installed = MutableStateFlow<List<String>?>(null)

    init { refreshLanguages() }

    private fun refreshLanguages() = viewModelScope.launch {
        if (Build.VERSION.SDK_INT >= 33 && engineAvailable) installed.value = runCatching { engine.languageSupport(settings.get().language)?.installed }.getOrNull()
    }

    fun setLock(on: Boolean) = settings.setLock(on)
    fun setAi(on: Boolean) = settings.setUseAi(on)
    fun setDetailed(on: Boolean) = settings.setDetailed(on)
    fun setLanguage(tag: String?) { settings.setLanguage(tag); refreshLanguages() }
    fun download(tag: String) = viewModelScope.launch { if (Build.VERSION.SDK_INT >= 33) engine.downloadLanguage(tag) }
    fun setRetention(r: RetentionRule) = viewModelScope.launch { settings.setRetention(r); privacy.applyRetention() }

    fun linkFolder(uri: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        settings.setRecorderFolder(uri.toString())
    }
    fun unlinkFolder() {
        settings.get().recorderFolder?.let { u -> runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(u), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        settings.setRecorderFolder(null)
    }
    fun scan(done: (Int) -> Unit) = viewModelScope.launch { done(importer.scanRecorderFolder()) }

    fun export(uri: Uri, passphrase: CharArray, audio: Boolean, done: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openOutputStream(uri)?.use { archive.export(it, passphrase, audio) } != null }.getOrDefault(false)
        }
        passphrase.fill(' '); done(ok)
    }

    fun restore(uri: Uri, passphrase: CharArray, done: (Int?) -> Unit) = viewModelScope.launch {
        val n = withContext(Dispatchers.IO) {
            val tmp = File(context.cacheDir, "restore.gdmx")
            try {
                context.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it) } } ?: return@withContext null
                runCatching { archive.import(tmp, passphrase) }.getOrNull()?.conversations
            } finally { tmp.delete() }
        }
        passphrase.fill(' ')
        if (n != null) scheduler.runMaintenanceNow()
        done(n)
    }

    fun deleteAll(done: () -> Unit) = viewModelScope.launch { privacy.deleteEverything(); done() }
}

private enum class Dialog { NONE, RETENTION, LANGUAGE, EXPORT, RESTORE, DELETE_ALL, ENGINE, CALL_REC }

@Composable
fun MemorySettingsScreen(onBack: () -> Unit, vm: MemorySettingsViewModel = hiltViewModel()) {
    val p by vm.prefs.collectAsStateWithLifecycle()
    MemoryGate(p.lockEnabled) { SettingsContent(vm, p, onBack) }
}

@Composable
private fun SettingsContent(vm: MemorySettingsViewModel, p: MemoryPrefs, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = DialerTheme.colors
    val bytes by vm.bytes.collectAsStateWithLifecycle()
    val installed by vm.installed.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf(Dialog.NONE) }
    var model by remember { mutableStateOf<OfflineModel?>(null) }
    val modelStates by vm.modelStates.collectAsStateWithLifecycle()
    val anyModel = modelStates.values.any { it == ModelState.Installed }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    val resources = androidx.compose.ui.platform.LocalResources.current
    fun toast(res: Int, vararg args: Any) = Toast.makeText(context, resources.getString(res, *args), Toast.LENGTH_SHORT).show()

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::linkFolder) }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if (uri != null) { pendingUri = uri; dialog = Dialog.EXPORT } }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { pendingUri = uri; dialog = Dialog.RESTORE } }
    val languageLabel = LANGUAGES.firstOrNull { it.first == p.language }?.second ?: stringResource(R.string.memory_language_auto)

    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
        MemoryTopBar(stringResource(R.string.memory_settings), onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding) {
            item {
                Text(stringResource(R.string.memory_set_privacy_line), style = DialerTheme.typography.footnote, color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            item { SectionHeader(stringResource(R.string.memory_set_section_record)) }
            item {
                GroupedSection {
                    if (vm.callRecAvailable) {
                        val on = remember(dialog) { vm.callRecEnabled() }
                        SettingsNavRow(stringResource(R.string.memory_callrec), { dialog = Dialog.CALL_REC }, DialerIcons.Call, colors.call,
                            value = stringResource(when { !on -> R.string.memory_callrec_off; p.autoRecordCalls -> R.string.memory_callrec_auto; else -> R.string.memory_callrec_manual }))
                        RowSeparator(inset = 60.dp)
                    }
                    SettingsNavRow(stringResource(R.string.memory_set_folder), { folderPicker.launch(null) },
                        DialerIcons.Download, colors.accent, value = if (p.recorderFolder == null) stringResource(R.string.memory_set_folder_none) else folderName(p.recorderFolder!!))
                    if (p.recorderFolder != null) {
                        RowSeparator(inset = 60.dp)
                        SettingsNavRow(stringResource(R.string.memory_set_folder_scan), { vm.scan { n -> toast(R.string.memory_scan_result, n) } }, DialerIcons.Restore, colors.accent)
                        RowSeparator(inset = 60.dp)
                        SettingsNavRow(stringResource(R.string.memory_set_folder_unlink), vm::unlinkFolder, DialerIcons.Close, colors.danger, destructive = true)
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.memory_set_section_process)) }
            item {
                GroupedSection {
                    ValueRow(stringResource(R.string.memory_set_engine), DialerIcons.Mic, stringResource(if (vm.engineAvailable || anyModel) R.string.memory_engine_yes else R.string.memory_engine_no))
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.memory_set_engine_choice), { dialog = Dialog.ENGINE }, DialerIcons.Sparkle, colors.accent, value = engineLabel(p.engine))
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.memory_set_language), { dialog = Dialog.LANGUAGE }, DialerIcons.Globe, colors.accent, value = languageLabel)
                    val tag = p.language
                    if (vm.engineAvailable && tag != null && Build.VERSION.SDK_INT >= 33 && installed?.none { it.equals(tag, true) } != false) {
                        RowSeparator(inset = 60.dp)
                        SettingsNavRow(stringResource(R.string.memory_set_download), { vm.download(tag); toast(R.string.memory_set_download_started) }, DialerIcons.Download, colors.accent)
                    }
                    RowSeparator(inset = 60.dp)
                    SettingsToggleRow(stringResource(R.string.memory_set_detailed), p.detailedSummaries, vm::setDetailed, DialerIcons.Note, colors.accent)
                    RowSeparator(inset = 60.dp)
                    SettingsToggleRow(stringResource(R.string.memory_set_ai), p.useAi, vm::setAi, DialerIcons.Sparkle, colors.accent)
                }
            }
            item { SectionHeader(stringResource(R.string.memory_set_section_models)) }
            item {
                GroupedSection {
                    OfflineModelCatalog.MODELS.forEachIndexed { i, m ->
                        if (i > 0) RowSeparator(inset = 60.dp)
                        val s = modelStates[m.id] ?: ModelState.NotInstalled
                        SettingsNavRow(m.label, { model = m }, if (s == ModelState.Installed) DialerIcons.Check else DialerIcons.Download, colors.accent,
                            value = modelValue(s, m))
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.memory_set_section_privacy)) }
            item {
                GroupedSection {
                    SettingsToggleRow(stringResource(R.string.memory_set_lock), p.lockEnabled, { on ->
                        if (on && !MemoryLock.canLock(context)) return@SettingsToggleRow
                        if (on) vm.setLock(true) else MemoryLock.authenticate(context) { ok -> if (ok) vm.setLock(false) }
                    }, DialerIcons.Lock, colors.accent, enabled = MemoryLock.canLock(context))
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.memory_set_retention), { dialog = Dialog.RETENTION }, DialerIcons.Privacy, colors.accent, value = retentionLabel(p.retention))
                    RowSeparator(inset = 60.dp)
                    ValueRow(stringResource(R.string.memory_set_storage), DialerIcons.Dashboard,
                        stringResource(R.string.memory_free_space, bytesLabel(context, bytes), bytesLabel(context, remember(bytes) { runCatching { context.noBackupFilesDir.usableSpace }.getOrDefault(0L) })))
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.memory_set_export), { exportPicker.launch("conversations.gdmx") }, DialerIcons.Backup, colors.accent)
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.memory_set_import), { restorePicker.launch(arrayOf("*/*")) }, DialerIcons.Restore, colors.accent)
                    RowSeparator(inset = 60.dp)
                    SettingsNavRow(stringResource(R.string.memory_set_delete_all), { dialog = Dialog.DELETE_ALL }, DialerIcons.Delete, colors.danger, destructive = true)
                }
            }
        }
    }

    when (dialog) {
        Dialog.RETENTION -> ActionSheet(stringResource(R.string.memory_set_retention), stringResource(R.string.memory_ret_explain), RetentionPolicy.PRESETS.map { r ->
            SheetAction(retentionLabel(r), if (r == p.retention) DialerIcons.Check else DialerIcons.Privacy, destructive = r.mode == RetentionMode.DELETE_ALL) { vm.setRetention(r) }
        }, onDismiss = { if (dialog == Dialog.RETENTION) dialog = Dialog.NONE })
        Dialog.LANGUAGE -> ActionSheet(stringResource(R.string.memory_set_language), actions = LANGUAGES.map { (tag, label) ->
            SheetAction(label ?: stringResource(R.string.memory_language_auto), if (p.language == tag) DialerIcons.Check else DialerIcons.Globe) { vm.setLanguage(tag) }
        }, onDismiss = { if (dialog == Dialog.LANGUAGE) dialog = Dialog.NONE })
        Dialog.EXPORT -> PassphraseDialog(withAudio = true, onDismiss = { dialog = Dialog.NONE }) { pass, audio ->
            pendingUri?.let { vm.export(it, pass, audio) { ok -> toast(if (ok) R.string.memory_backup_done else R.string.memory_backup_failed) } }
        }
        Dialog.RESTORE -> PassphraseDialog(withAudio = false, onDismiss = { dialog = Dialog.NONE }) { pass, _ ->
            pendingUri?.let { vm.restore(it, pass) { n -> if (n != null) toast(R.string.memory_restore_done, n) else toast(R.string.memory_restore_failed) } }
        }
        Dialog.DELETE_ALL -> ConfirmDialog(stringResource(R.string.memory_set_delete_all), stringResource(R.string.memory_delete_all_body), stringResource(R.string.memory_delete),
            { vm.deleteAll { MemoryLock.onStop() } }, { dialog = Dialog.NONE }, destructive = true)
        Dialog.ENGINE -> ActionSheet(stringResource(R.string.memory_set_engine_choice), actions = AsrEngine.entries.map { e ->
            SheetAction(engineLabel(e), if (p.engine == e) DialerIcons.Check else DialerIcons.Mic) { vm.setEngine(e) }
        }, onDismiss = { if (dialog == Dialog.ENGINE) dialog = Dialog.NONE })
        Dialog.CALL_REC -> {
            val on = vm.callRecEnabled()
            ActionSheet(stringResource(R.string.memory_callrec), stringResource(R.string.memory_callrec_explain), listOfNotNull(
                SheetAction(stringResource(if (on) R.string.memory_callrec_manage else R.string.memory_callrec_turn_on), DialerIcons.Settings) { vm.openCallRecSettings() },
                if (on) SheetAction(stringResource(if (p.autoRecordCalls) R.string.memory_callrec_auto_off else R.string.memory_callrec_auto_on),
                    if (p.autoRecordCalls) DialerIcons.Check else DialerIcons.Mic) { vm.setAutoRecord(!p.autoRecordCalls) } else null,
            ), onDismiss = { if (dialog == Dialog.CALL_REC) dialog = Dialog.NONE })
        }
        Dialog.NONE -> Unit
    }
    model?.let { m ->
        val s = modelStates[m.id] ?: ModelState.NotInstalled
        val actions = when (s) {
            ModelState.Installed -> listOf(SheetAction(stringResource(R.string.memory_model_delete), DialerIcons.Delete, destructive = true) { vm.deleteModel(m.id) })
            is ModelState.Downloading, ModelState.Installing -> listOf(SheetAction(stringResource(R.string.memory_cancel), DialerIcons.Close) { vm.cancelModel(m.id) })
            else -> listOf(SheetAction(stringResource(R.string.memory_model_download, bytesLabel(context, m.zipBytes)), DialerIcons.Download) { vm.downloadModel(m.id) })
        }
        ActionSheet(m.label, stringResource(R.string.memory_model_explain, OfflineModelCatalog.SOURCE_HOST, bytesLabel(context, m.unpackedBytes)), actions,
            onDismiss = { model = null })
    }
}

@Composable
private fun engineLabel(e: AsrEngine): String = stringResource(when (e) {
    AsrEngine.AUTO -> R.string.memory_engine_auto
    AsrEngine.PHONE -> R.string.memory_engine_phone
    AsrEngine.OFFLINE -> R.string.memory_engine_offline
})

@Composable
private fun modelValue(s: ModelState, m: OfflineModel): String {
    val context = LocalContext.current
    return when (s) {
        ModelState.Installed -> stringResource(R.string.memory_model_installed)
        ModelState.Installing -> stringResource(R.string.memory_model_installing)
        ModelState.Failed -> stringResource(R.string.memory_model_failed)
        is ModelState.Downloading -> if (s.waitingForNetwork) stringResource(R.string.memory_model_waiting)
            else stringResource(R.string.memory_model_percent, if (s.total > 0) (s.bytes * 100 / s.total).toInt() else 0)
        ModelState.NotInstalled -> bytesLabel(context, m.zipBytes)
    }
}

private fun folderName(uri: String): String = Uri.decode(uri).substringAfterLast(':').substringAfterLast('/').ifBlank { "…" }

@Composable
private fun retentionLabel(r: RetentionRule): String = when (r.mode) {
    RetentionMode.KEEP_ALL -> stringResource(R.string.memory_ret_keep)
    RetentionMode.TRANSCRIPT_ONLY -> stringResource(R.string.memory_ret_transcript, r.afterDays)
    RetentionMode.SUMMARY_ONLY -> stringResource(R.string.memory_ret_summary, r.afterDays)
    RetentionMode.DELETE_ALL -> stringResource(R.string.memory_ret_delete, r.afterDays)
}

@Composable
private fun PassphraseDialog(withAudio: Boolean, onDismiss: () -> Unit, onOk: (CharArray, Boolean) -> Unit) {
    var pass by remember { mutableStateOf("") }
    var audio by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.memory_passphrase)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.memory_passphrase_body))
                OutlinedTextField(pass, { pass = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                if (withAudio) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(audio, { audio = it })
                    Text(stringResource(R.string.memory_include_audio))
                }
            }
        },
        confirmButton = { TextButton(enabled = pass.length >= 8, onClick = { onDismiss(); onOk(pass.toCharArray(), audio); pass = "" }) { Text(stringResource(R.string.memory_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.memory_cancel)) } },
    )
}

@Composable
private fun ValueRow(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, value: String) {
    com.gitdailer.core.designsystem.component.DialerRow(title, titleMaxLines = 3,
        leading = { com.gitdailer.core.designsystem.component.SettingsIcon(icon, DialerTheme.colors.accent) },
        trailing = { Text(value, style = DialerTheme.typography.callout, color = DialerTheme.colors.textSecondary, maxLines = 1) })
}
