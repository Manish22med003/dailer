package com.gitdailer.feature.calls.keypad

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.BareIconButton
import com.gitdailer.core.designsystem.component.CallButton
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.Keypad
import com.gitdailer.core.designsystem.component.highlighted
import com.gitdailer.core.designsystem.glass.glass
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.SimAccount
import com.gitdailer.core.ui.SimBadge
import com.gitdailer.core.ui.rememberCallLauncher
import com.gitdailer.feature.calls.R

@Composable
fun KeypadScreen(
    prefill: String?,
    onPrefillConsumed: () -> Unit,
    onAddContact: (String) -> Unit,
    onOpenContact: (String) -> Unit,
    contentPadding: PaddingValues,
    /** Shown in the number's menu only when the call assistant is on. */
    onAskAssistant: ((String) -> Unit)? = null,
    vm: KeypadViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val launcher = rememberCallLauncher()
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val resources = androidx.compose.ui.platform.LocalResources.current
    var assignFor by remember { mutableStateOf<Int?>(null) }
    var pickingFor by remember { mutableStateOf<Int?>(null) }
    val phonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val digit = pickingFor; pickingFor = null
        val uri = r.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && digit != null) {
                    vm.assignSpeedDial(digit, c.getString(0), c.getString(1))
                    Toast.makeText(context, resources.getString(R.string.speed_dial_set, digit, c.getString(1) ?: c.getString(0)), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    assignFor?.let { d ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { assignFor = null },
            title = { Text(stringResource(R.string.speed_dial_title, d)) },
            text = { Text(stringResource(R.string.speed_dial_body, d)) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = {
                assignFor = null; pickingFor = d
                runCatching { phonePicker.launch(android.content.Intent(android.content.Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
            }) { Text(stringResource(R.string.speed_dial_choose)) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { assignFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    LaunchedEffect(prefill) { if (prefill != null) { vm.setInput(prefill); onPrefillConsumed() } }
    LaunchedEffect(vm) {
        vm.eventFlow.collect { e ->
            when (e) {
                is KeypadEvent.Call -> launcher.call(e.request) { vm.onCallStarted() }
                KeypadEvent.VoicemailUnavailable -> Toast.makeText(context, R.string.voicemail_unavailable, Toast.LENGTH_LONG).show()
                KeypadEvent.NeedsCallPermission -> callPermission.launch(Manifest.permission.CALL_PHONE)
                is KeypadEvent.AssignSpeedDial -> assignFor = e.digit
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_START) vm.onStart()
            if (ev == Lifecycle.Event.ON_STOP) vm.onStop()
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); vm.onStop() }
    }

    Column(
        Modifier.fillMaxSize().padding(contentPadding).windowInsetsPadding(WindowInsets.statusBars),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Suggestions fill the flexible top area and scroll.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (state.input.isNotEmpty() && !state.canSearchContacts) {
                Text(
                    stringResource(R.string.contacts_permission_hint),
                    style = DialerTheme.typography.footnote, color = DialerTheme.colors.accent,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { contactsPermission.launch(Manifest.permission.READ_CONTACTS) }.padding(8.dp),
                )
            }
            if (state.suggestions.isNotEmpty()) {
                LazyColumn(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).glass(RoundedCornerShape(24.dp)),
                    reverseLayout = true,
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) {
                    items(state.suggestions, key = { it.contact.id.toString() + it.number }) { s ->
                        SuggestionRow(s, onCall = { vm.callSuggestion(s) }, onOpen = { onOpenContact(s.contact.lookupKey) })
                    }
                }
            }
        }
        NumberDisplay(state, onPaste = vm::paste, onAddContact = onAddContact, onAskAssistant = onAskAssistant)
        Spacer(Modifier.height(4.dp))
        val side = DialerTheme.look.oneHanded
        // One-handed: the keypad and call row shrink a little toward the chosen thumb; touch targets follow.
        val reach = if (side == com.gitdailer.core.model.OneHanded.OFF) Modifier else Modifier.graphicsLayer {
            scaleX = ONE_HANDED_SCALE; scaleY = ONE_HANDED_SCALE
            translationX = size.width * 0.06f * if (side == com.gitdailer.core.model.OneHanded.LEFT) -1f else 1f
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (side == com.gitdailer.core.model.OneHanded.LEFT) 0f else 1f, 1f)
        }
        Column(Modifier.fillMaxWidth().then(reach), horizontalAlignment = Alignment.CenterHorizontally) {
        Keypad(
            onPress = vm::press,
            onRelease = { },
            onLongPress = vm::longPress,
            longPressKeys = setOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '#'),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.size(DialerTheme.dimens.callButton), contentAlignment = Alignment.Center) {
                if (state.accounts.size > 1) SimSelector(state.accounts, state.selectedSim, vm::selectSim)
            }
            CallButton(
                onClick = vm::call,
                contentDescription = if (state.input.isEmpty()) stringResource(R.string.call) else stringResource(R.string.call_number, state.formatted),
            )
            Box(Modifier.size(DialerTheme.dimens.callButton), contentAlignment = Alignment.Center) {
                if (state.input.isNotEmpty()) {
                    BackspaceButton(onBackspace = vm::backspace, onClear = vm::clear)
                }
            }
        }
        }
        Spacer(Modifier.height(8.dp))
    }
}

private const val ONE_HANDED_SCALE = 0.84f

@Composable
private fun NumberDisplay(state: KeypadUiState, onPaste: (String) -> Unit, onAddContact: (String) -> Unit, onAskAssistant: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val colors = DialerTheme.colors
    Column(Modifier.fillMaxWidth().heightIn(min = 72.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box {
            @OptIn(ExperimentalFoundationApi::class)
            BasicText(
                text = state.formatted,
                style = DialerTheme.typography.dialedNumber.copy(color = colors.textPrimary, textAlign = TextAlign.Center),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = DialerTheme.typography.dialedNumber.fontSize),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).heightIn(min = 42.dp)
                    .combinedClickable(onClick = {}, onLongClick = { menu = true })
                    .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = state.input.toList().joinToString(" ") },
            )
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                DropdownMenuItem(text = { Text(stringResource(R.string.paste)) }, onClick = {
                    menu = false
                    clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.let(onPaste)
                })
                if (state.input.isNotEmpty()) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.copy)) }, onClick = {
                        menu = false
                        clipboard?.setPrimaryClip(ClipData.newPlainText("number", state.input))
                    })
                    if (onAskAssistant != null) DropdownMenuItem(text = { Text(stringResource(R.string.calls_ask_assistant)) }, onClick = {
                        menu = false
                        onAskAssistant(state.input)
                    })
                }
            }
        }
        when {
            state.exactMatch != null -> Text(
                state.exactMatch.displayName, style = DialerTheme.typography.callout, color = colors.textSecondary,
                modifier = Modifier.heightIn(min = 48.dp).wrapContentHeight(Alignment.CenterVertically),
            )
            state.input.count { it.isDigit() } >= 3 -> Text(
                stringResource(R.string.add_to_contacts),
                style = DialerTheme.typography.callout, color = colors.accent,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onAddContact(state.input) }.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 4.dp).wrapContentHeight(Alignment.CenterVertically),
            )
            // Same height as the two lines above, so the keypad doesn't move while typing.
            else -> Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
private fun SuggestionRow(s: Suggestion, onCall: () -> Unit, onOpen: () -> Unit) {
    val colors = DialerTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.call_number, s.contact.displayName), onClick = onCall)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ContactAvatar(s.contact.displayName, s.contact.thumbnailUri, s.contact.lookupKey, 34.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(highlighted(s.contact.displayName, s.nameRanges), style = DialerTheme.typography.bodyStrong, color = colors.textPrimary, maxLines = 1)
            Text(s.formattedNumber, style = DialerTheme.typography.footnote, color = if (s.numberRange != null) colors.accent else colors.textSecondary, maxLines = 1)
        }
        BareIconButton(DialerIcons.InfoOutline, stringResource(R.string.open_contact_desc, s.contact.displayName), onOpen, tint = DialerTheme.colors.textTertiary)
    }
}

@Composable
private fun BackspaceButton(onBackspace: () -> Unit, onClear: () -> Unit) {
    val haptics = DialerTheme.haptics
    Box(
        Modifier.size(56.dp).clip(RoundedCornerShape(28.dp))
            .combinedClickable(
                onClickLabel = stringResource(R.string.backspace),
                onLongClickLabel = stringResource(R.string.backspace_clear),
                onLongClick = { haptics.longPress(); onClear() },
                onClick = { haptics.keyPress(); onBackspace() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(DialerIcons.Backspace, stringResource(R.string.backspace), tint = DialerTheme.colors.textSecondary, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun SimSelector(accounts: List<SimAccount>, selected: SimAccount?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val colors = DialerTheme.colors
    Box {
        Column(
            Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = stringResource(R.string.sim_choose_for_call)) { open = true }.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (selected != null) SimBadge(selected, 24) else Icon(DialerIcons.Sim, null, tint = colors.textSecondary)
            Text(selected?.shortLabel() ?: stringResource(R.string.sim_auto), style = DialerTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(colors.surfaceElevated)) {
            DropdownMenuItem(
                text = { Column { Text(stringResource(R.string.sim_auto)); Text(stringResource(R.string.sim_auto_desc), style = DialerTheme.typography.caption, color = colors.textSecondary) } },
                leadingIcon = { Icon(DialerIcons.Sim, null) },
                onClick = { open = false; onSelect(null) },
            )
            accounts.forEach { a ->
                DropdownMenuItem(text = { Text(a.label) }, leadingIcon = { SimBadge(a, 22) }, onClick = { open = false; onSelect(a.key) })
            }
        }
    }
}
