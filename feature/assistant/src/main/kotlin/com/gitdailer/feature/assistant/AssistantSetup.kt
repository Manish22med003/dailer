package com.gitdailer.feature.assistant

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme

/** The guided setup's screens, in order. One question per screen. */
private enum class Step { WELCOME, YOU, NUMBER, WHEN, TURN_ON, DONE }

/**
 * Full-screen guided setup for the Call assistant (premium onboarding). One question per screen,
 * one big button, no small print. Shown by [CallAssistantScreen] until it is finished.
 */
@Composable
internal fun AssistantSetupWizard(vm: CallAssistantViewModel, onClose: () -> Unit) {
    val colors = DialerTheme.colors
    val s by vm.settings.collectAsStateWithLifecycle()
    val simList by vm.simList.collectAsStateWithLifecycle()
    val oneTap by vm.oneTap.collectAsStateWithLifecycle()
    val numbers by vm.numbers.collectAsStateWithLifecycle()
    val numbersLoaded by vm.numbersLoaded.collectAsStateWithLifecycle()

    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    var name by rememberSaveable(s.profile.ownerName) { mutableStateOf(s.profile.ownerName) }
    var voice by rememberSaveable(s.profile.voice) { mutableStateOf(s.profile.voice) }
    var picked by rememberSaveable(s.number) { mutableStateOf(s.number) }
    var typed by rememberSaveable { mutableStateOf("") }
    var noAnswer by rememberSaveable { mutableStateOf(true) }
    var busy by rememberSaveable { mutableStateOf(true) }
    var off by rememberSaveable { mutableStateOf(true) }
    var putThrough by rememberSaveable { mutableStateOf(true) }
    var myNumber by rememberSaveable(s.profile.myNumber) { mutableStateOf(s.profile.myNumber) }
    var simKey by rememberSaveable(simList) { mutableStateOf(simList.firstOrNull()?.key ?: "") }
    var error by remember { mutableStateOf<Int?>(null) }
    var working by remember { mutableStateOf(false) }

    val types = buildSet { if (noAnswer) add(ForwardType.NO_ANSWER); if (busy) add(ForwardType.BUSY); if (off) add(ForwardType.UNREACHABLE) }
    fun back() { error = null; if (step == Step.WELCOME) onClose() else if (step != Step.TURN_ON || oneTap == null) step = Step.entries[step.ordinal - 1] }
    BackHandler { back() }
    LaunchedEffect(step) { if (step == Step.NUMBER && !numbersLoaded) vm.loadNumbers() }

    Box(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars).imePadding()) {
        Column(Modifier.fillMaxSize()) {
            // Top bar: back + progress dots.
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BareIconButton(DialerIcons.Back, stringResource(R.string.assistant_back), ::back)
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Step.entries.forEach { st ->
                        Box(Modifier.size(if (st == step) 8.dp else 6.dp).clip(CircleShape)
                            .background(if (st.ordinal <= step.ordinal) colors.accent else colors.separator))
                    }
                }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(48.dp))
            }

            AnimatedContent(step, Modifier.weight(1f), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "setup") { st ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(40.dp))
                    when (st) {
                        Step.WELCOME -> {
                            Box(Modifier.size(88.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                                androidx.compose.material3.Icon(DialerIcons.Sparkle, null, Modifier.size(44.dp), tint = colors.accent)
                            }
                            Spacer(Modifier.height(28.dp))
                            Title(stringResource(R.string.setup_welcome_title))
                            Spacer(Modifier.height(12.dp))
                            Lead(stringResource(R.string.setup_welcome_lead))
                        }
                        Step.YOU -> {
                            Title(stringResource(R.string.setup_you_title))
                            Spacer(Modifier.height(28.dp))
                            OutlinedTextField(name, { name = it.take(AssistantProfile.MAX_NAME); error = null }, Modifier.fillMaxWidth(), singleLine = true,
                                placeholder = { Text(stringResource(R.string.setup_name_hint)) }, isError = error != null,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), shape = RoundedCornerShape(16.dp),
                                textStyle = DialerTheme.typography.title)
                            Spacer(Modifier.height(24.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AssistantVoice.entries.forEach { v ->
                                    ChoiceCard(stringResource(if (v == AssistantVoice.MALE) R.string.assistant_voice_male else R.string.assistant_voice_female),
                                        selected = voice == v, modifier = Modifier.weight(1f)) { voice = v }
                                }
                            }
                        }
                        Step.NUMBER -> {
                            Title(stringResource(R.string.setup_number_title))
                            Spacer(Modifier.height(28.dp))
                            val list = numbers
                            when {
                                !numbersLoaded -> Lead(stringResource(R.string.assistant_loading))
                                list != null -> list.forEach { n ->
                                    ChoiceCard(formatNumber(n), selected = picked == n, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) { picked = n; typed = ""; error = null }
                                }
                                else -> OutlinedTextField(typed.ifEmpty { picked }, { typed = it; picked = ""; error = null }, Modifier.fillMaxWidth(), singleLine = true,
                                    placeholder = { Text("+91…") }, isError = error != null, shape = RoundedCornerShape(16.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), textStyle = DialerTheme.typography.title)
                            }
                        }
                        Step.WHEN -> {
                            Title(stringResource(R.string.setup_when_title))
                            Spacer(Modifier.height(28.dp))
                            ToggleCard(stringResource(R.string.assistant_no_answer), noAnswer) { noAnswer = it }
                            ToggleCard(stringResource(R.string.assistant_busy), busy) { busy = it }
                            ToggleCard(stringResource(R.string.assistant_unreachable), off) { off = it }
                            Spacer(Modifier.height(12.dp))
                            ToggleCard(stringResource(R.string.setup_put_through), putThrough) { putThrough = it }
                            if (putThrough) {
                                OutlinedTextField(myNumber, { myNumber = it.take(16); error = null }, Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true,
                                    placeholder = { Text(stringResource(R.string.assistant_my_number)) }, isError = error != null,
                                    shape = RoundedCornerShape(16.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                            }
                            if (simList.size > 1) {
                                Spacer(Modifier.height(20.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    simList.forEach { sim -> ChoiceCard(sim.shortLabel(), selected = simKey == sim.key, modifier = Modifier.weight(1f)) { simKey = sim.key } }
                                }
                            }
                        }
                        Step.TURN_ON -> {
                            val run = oneTap
                            Title(stringResource(when {
                                run == null -> R.string.setup_turn_on_title
                                run.failed -> R.string.setup_failed_title
                                run.done -> R.string.setup_confirm_title
                                else -> R.string.setup_working_title
                            }))
                            Spacer(Modifier.height(28.dp))
                            if (run != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    (1..run.total).forEach { i ->
                                        val doneStep = i < run.step || (run.done && !run.failed)
                                        Box(Modifier.size(44.dp).clip(CircleShape).background(if (doneStep) colors.accent else colors.surface)
                                            .border(2.dp, if (i == run.step && !run.done) colors.accent else colors.separator, CircleShape),
                                            contentAlignment = Alignment.Center) {
                                            if (doneStep) androidx.compose.material3.Icon(DialerIcons.Check, null, Modifier.size(22.dp), tint = colors.onAccent)
                                        }
                                    }
                                }
                            }
                        }
                        Step.DONE -> {
                            Box(Modifier.size(88.dp).clip(CircleShape).background(colors.accent), contentAlignment = Alignment.Center) {
                                androidx.compose.material3.Icon(DialerIcons.Check, null, Modifier.size(44.dp), tint = colors.onAccent)
                            }
                            Spacer(Modifier.height(28.dp))
                            Title(stringResource(R.string.setup_done_title))
                            Spacer(Modifier.height(12.dp))
                            Lead(stringResource(R.string.setup_done_lead, AssistantProfile.cleanName(name) ?: ""))
                        }
                    }
                    error?.let { Spacer(Modifier.height(16.dp)); Text(stringResource(it), color = colors.danger, style = DialerTheme.typography.body, textAlign = TextAlign.Center) }
                }
            }

            // One big button at the bottom.
            val run = oneTap
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp)) {
                when (step) {
                    Step.WELCOME -> BigButton(stringResource(R.string.setup_get_started)) { step = Step.YOU }
                    Step.YOU -> BigButton(stringResource(R.string.setup_continue), enabled = !working) {
                        if (AssistantProfile.cleanName(name) == null) { error = R.string.assistant_name_needed; return@BigButton }
                        working = true
                        vm.saveProfile(s.profile.copy(ownerName = name, voice = voice)) { ok -> working = false; if (ok) step = Step.NUMBER else error = R.string.assistant_name_needed }
                    }
                    Step.NUMBER -> BigButton(stringResource(R.string.setup_continue), enabled = !working && (picked.isNotBlank() || typed.isNotBlank())) {
                        working = true
                        val fromList = numbers != null && typed.isBlank()
                        vm.chooseNumber(if (fromList) picked else typed.ifBlank { picked }, fromList) { ok ->
                            working = false
                            if (ok) step = Step.WHEN else error = if (fromList) R.string.setup_number_taken else R.string.assistant_number_invalid
                        }
                    }
                    Step.WHEN -> BigButton(stringResource(R.string.setup_continue), enabled = types.isNotEmpty()) {
                        val mine = AssistantCodes.normalise(myNumber)
                        if (putThrough && mine == null) { error = R.string.assistant_number_invalid; return@BigButton }
                        vm.setTransfer(urgent = putThrough, vip = putThrough)
                        vm.saveProfile(s.profile.copy(ownerName = name, voice = voice, myNumber = mine.orEmpty())) {}
                        step = Step.TURN_ON
                    }
                    Step.TURN_ON -> when {
                        run == null -> BigButton(stringResource(R.string.assistant_turn_on)) { vm.startAssistant(simKey, types) }
                        !run.done -> BigButton(stringResource(R.string.setup_working_button), enabled = false) {}
                        run.failed -> BigButton(stringResource(R.string.setup_try_again)) { vm.confirmOneTap(false); }
                        else -> {
                            BigButton(stringResource(R.string.setup_yes_worked)) { vm.confirmSetup(simKey, types); step = Step.DONE }
                            Spacer(Modifier.height(8.dp))
                            PillButton(stringResource(R.string.setup_no_try_again), { vm.confirmOneTap(false) }, Modifier.fillMaxWidth(), style = PillStyle.Plain)
                        }
                    }
                    Step.DONE -> BigButton(stringResource(R.string.setup_finish)) { vm.markSetupDone() }
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = DialerTheme.typography.headline, color = DialerTheme.colors.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Lead(text: String) {
    Text(text, style = DialerTheme.typography.body, color = DialerTheme.colors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    PillButton(text, onClick, Modifier.fillMaxWidth().height(56.dp), style = PillStyle.Filled, enabled = enabled)
}

@Composable
private fun ChoiceCard(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = DialerTheme.colors
    Box(modifier.height(64.dp).clip(RoundedCornerShape(18.dp)).background(if (selected) colors.accent.copy(alpha = 0.12f) else colors.surface)
        .border(2.dp, if (selected) colors.accent else colors.separator, RoundedCornerShape(18.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Text(text, style = DialerTheme.typography.bodyStrong, color = if (selected) colors.accent else colors.textPrimary)
    }
}

@Composable
private fun ToggleCard(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val colors = DialerTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(64.dp).clip(RoundedCornerShape(18.dp)).background(colors.surface)
        .clickable { onChange(!on) }.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, modifier = Modifier.weight(1f))
        Box(Modifier.size(28.dp).clip(CircleShape).background(if (on) colors.accent else colors.surface)
            .border(2.dp, if (on) colors.accent else colors.separator, CircleShape), contentAlignment = Alignment.Center) {
            if (on) androidx.compose.material3.Icon(DialerIcons.Check, null, Modifier.size(16.dp), tint = colors.onAccent)
        }
    }
}

/** "+917965862152" → "+91 79658 62152" for display. */
internal fun formatNumber(n: String): String =
    if (n.startsWith("+91") && n.length == 13) "+91 ${n.substring(3, 8)} ${n.substring(8)}" else n
