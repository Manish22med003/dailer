package com.gitdailer.feature.memory.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.ai.OnDeviceAi
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SearchField
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.data.memory.MemorySettings
import com.gitdailer.domain.memory.Answer
import com.gitdailer.domain.memory.Answerer
import com.gitdailer.feature.memory.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Questions over the archive. Answers are built from stored action items and retrieved snippets; the
 * optional on-device model may only rephrase them, every sentence must cite a snippet, and snippets are
 * passed as data the model is told to ignore instructions in. Locked and excluded contacts are left out.
 */
@HiltViewModel
class AskViewModel @Inject constructor(
    private val repo: ConversationRepository,
    private val settings: MemorySettings,
    private val ai: OnDeviceAi,
) : ViewModel() {
    val question = MutableStateFlow("")
    val answer = MutableStateFlow<Answer?>(null)
    val busy = MutableStateFlow(false)
    private var job: Job? = null

    fun ask() {
        val q = question.value.trim().takeIf { it.length >= 2 } ?: return
        job?.cancel()
        lateinit var mine: Job
        mine = viewModelScope.launch {
            busy.value = true
            try {
                val base = withContext(Dispatchers.Default) {
                    val (docs, open) = repo.searchCorpus(includeLocked = MemoryLock.unlocked)
                    Answerer.answer(q, docs, open, repo.contactNames(), System.currentTimeMillis())
                }
                answer.value = base
                if (base.found && settings.get().useAi && runCatching { ai.refresh().active != null }.getOrDefault(false)) {
                    val out = runCatching { ai.complete(Answerer.aiPrompt(q, base.citations), timeoutMs = 20_000) }.getOrNull()
                    Answerer.acceptAi(out, base.citations)?.let { answer.value = base.copy(headline = it, aiWritten = true) }
                }
            } finally { if (job === mine) busy.value = false }
        }
        job = mine
    }
}

@Composable
fun AskScreen(onBack: () -> Unit, onOpen: (conversationId: Long, atMs: Long) -> Unit, vm: AskViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val colors = DialerTheme.colors
    val q by vm.question.collectAsStateWithLifecycle()
    val a by vm.answer.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
        MemoryTopBar(stringResource(R.string.memory_ask_title), onBack)
        SearchField(q, { vm.question.value = it }, stringResource(R.string.memory_ask_hint))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.memory_ask_examples), style = DialerTheme.typography.caption, color = colors.textTertiary, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.accent)
            else PillButton(stringResource(R.string.memory_ask_go), vm::ask, enabled = q.trim().length >= 2)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding) {
            val ans = a ?: return@LazyColumn
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(18.dp)).background(colors.surface).padding(16.dp)) {
                    Text(ans.headline.ifBlank { stringResource(R.string.memory_ask_none) }, style = DialerTheme.typography.body, color = colors.textPrimary)
                    if (ans.aiWritten) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(DialerIcons.Sparkle, null, tint = colors.accent, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.memory_ask_ai), style = DialerTheme.typography.caption, color = colors.textSecondary)
                    }
                }
            }
            if (ans.citations.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.memory_ask_sources)) }
                item {
                    GroupedSection {
                        ans.citations.forEachIndexed { i, c ->
                            Column(Modifier.fillMaxWidth().clickable { onOpen(c.conversationId, c.startMs ?: 0) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Text("[${i + 1}] ${c.text}", style = DialerTheme.typography.body, color = colors.textPrimary)
                                Text(listOfNotNull(c.contactName, whenLabel(context, c.at), c.startMs?.let(::clock)).joinToString(" · "),
                                    style = DialerTheme.typography.caption, color = colors.accent)
                            }
                            if (i < ans.citations.lastIndex) RowSeparator(inset = 16.dp)
                        }
                    }
                }
            }
        }
    }
}
