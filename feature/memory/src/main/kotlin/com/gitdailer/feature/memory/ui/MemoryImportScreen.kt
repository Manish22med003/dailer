package com.gitdailer.feature.memory.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.recording.AudioImportManager
import com.gitdailer.data.memory.Source
import com.gitdailer.feature.memory.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** null = working, -1 = failed, otherwise the new conversation id. */
@HiltViewModel
class MemoryImportViewModel @Inject constructor(savedState: SavedStateHandle, private val importer: AudioImportManager) : ViewModel() {
    val result = MutableStateFlow<Long?>(null)

    init {
        val uri = savedState.get<String>("uri")?.takeIf { it.startsWith("content://") }
        viewModelScope.launch {
            result.value = if (uri == null) -1 else runCatching { importer.import(Uri.parse(uri), Source.SHARE) }.getOrDefault(-1L)
        }
    }
}

/** Audio shared to Git Dailer: encrypted into the library, matched to a call when possible, then opened. */
@Composable
fun MemoryImportScreen(onDone: (Long) -> Unit, onClose: () -> Unit, vm: MemoryImportViewModel = hiltViewModel()) {
    val r by vm.result.collectAsStateWithLifecycle()
    LaunchedEffect(r) { r?.takeIf { it > 0 }?.let(onDone) }
    Column(Modifier.fillMaxSize().background(DialerTheme.colors.background).windowInsetsPadding(WindowInsets.statusBars).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (r == null) {
            CircularProgressIndicator(Modifier.size(32.dp), color = DialerTheme.colors.accent)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.memory_importing), style = DialerTheme.typography.body, color = DialerTheme.colors.textSecondary)
        } else if (r == -1L) {
            Text(stringResource(R.string.memory_import_failed), style = DialerTheme.typography.title, color = DialerTheme.colors.textPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            PillButton(stringResource(R.string.memory_ok), onClose)
        }
    }
}
