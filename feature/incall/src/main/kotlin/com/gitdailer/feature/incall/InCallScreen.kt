package com.gitdailer.feature.incall

import androidx.compose.ui.semantics.liveRegion
import android.text.format.DateUtils

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gitdailer.core.designsystem.component.CallButton
import com.gitdailer.core.designsystem.component.ContactAvatar
import com.gitdailer.core.designsystem.component.PosterName
import androidx.compose.ui.draw.alpha
import com.gitdailer.core.designsystem.component.FullBleedPhoto
import com.gitdailer.core.designsystem.component.Keypad
import com.gitdailer.core.designsystem.component.PillButton
import com.gitdailer.core.designsystem.component.PillStyle
import com.gitdailer.core.designsystem.component.ToggleControl
import com.gitdailer.core.designsystem.glass.GlassScaffold
import com.gitdailer.core.designsystem.glass.glass
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.AvatarPalette
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.ReasonCode
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.ui.ActionSheet
import com.gitdailer.core.ui.SheetAction
import com.gitdailer.telecom.core.AudioRoute
import com.gitdailer.telecom.core.AudioRouteType
import com.gitdailer.telecom.core.CallDuration
import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.DisconnectKind
import kotlinx.coroutines.delay

@Composable
fun InCallScreen(onFinished: () -> Unit, onAddCall: () -> Unit, vm: InCallViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val s = ui.calls
    val controls = ui.controls
    val primary = s.primary ?: s.lastEnded
    var keypad by rememberSaveable { mutableStateOf(false) }
    var dtmf by rememberSaveable { mutableStateOf("") }
    var replySheet by remember { mutableStateOf(false) }
    var customReply by remember { mutableStateOf(false) }
    var remindSheet by remember { mutableStateOf(false) }
    var routeSheet by remember { mutableStateOf(false) }
    var manageSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(s.hasCalls, s.lastEnded) {
        if (!s.hasCalls && s.lastEnded == null) onFinished()
    }
    BackHandler(enabled = primary?.state?.isIncomingRinging == true) { /* don't drop an incoming call on back */ }
    if (primary == null) return
    LaunchedEffect(primary.state) { if (primary.state != CallState.ACTIVE) keypad = false }
    val mediaFlow = remember(primary.lookupKey, primary.isConference) {
        primary.lookupKey?.takeUnless { primary.isConference }?.let(vm::media) ?: kotlinx.coroutines.flow.flowOf(null)
    }
    val loadedMedia by mediaFlow.collectAsStateWithLifecycle(null)
    var mediaFailed by remember(loadedMedia) { mutableStateOf(false) }
    val media = loadedMedia?.takeUnless { mediaFailed }
    val behaviour by vm.behaviour.collectAsStateWithLifecycle()
    var photoSharp by remember(primary.photoUri) { mutableStateOf(false) }
    val fullScreenPhoto = behaviour.fullScreenPhotos && media == null && photoSharp && !primary.isConference

    GlassScaffold(
        Modifier.fillMaxSize(),
        background = {
            val look by remember(primary.lookupKey) { vm.poster(primary.lookupKey) }.collectAsStateWithLifecycle(null)
            CallBackground(primary, media, { mediaFailed = true }, photoSharp && behaviour.fullScreenPhotos, { photoSharp = it }, look?.filter?.name)
        },
        foreground = {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
                s.secondary?.let { sec ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).glass(RoundedCornerShape(18.dp))
                            .clickable(enabled = controls.canSwap, role = Role.Button) { vm.controller.swap() }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ContactAvatar(sec.displayName, sec.photoUri, sec.lookupKey ?: sec.number, 32.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(vm.title(sec), style = DialerTheme.typography.callout, color = Color.White, maxLines = 1)
                            Text(if (sec.state == CallState.HOLDING) stringResource(R.string.tap_to_swap) else statusText(context, sec, s.byId(sec.id)?.connectedAtMillis),
                                style = DialerTheme.typography.caption, color = Color.White.copy(alpha = 0.7f))
                        }
                    }
                }
                Header(primary, vm, Modifier.weight(1f), onManage = { manageSheet = true }, childCount = s.children(primary).size, hasMedia = media != null || fullScreenPhoto)
                if (keypad) {
                    Text(dtmf, style = DialerTheme.typography.title, color = Color.White, maxLines = 1, overflow = TextOverflow.StartEllipsis,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp), textAlign = TextAlign.Center)
                    Keypad(
                        onPress = { ch -> dtmf += ch; vm.controller.playDtmf(primary.id, ch) },
                        onRelease = { vm.controller.stopDtmf(primary.id) },
                        onLongPress = { },
                        longPressKeys = emptySet(),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                } else if (controls.showIncoming) {
                    IncomingActions(
                        // Shown for every real number: without Telecom's text support the SMS app finishes the reply.
                        canReply = ReplyRules.canReply(primary),
                        canRemind = !primary.isHidden && primary.number.isNotBlank(),
                        onReply = { replySheet = true },
                        onRemind = { remindSheet = true },
                    )
                } else if (com.gitdailer.telecom.core.RedialPolicy.offer(primary)) {
                    RedialBar(primary, vm, onClose = onFinished)
                } else if (primary.state != CallState.DISCONNECTED) {
                    if (primary.state == CallState.ACTIVE && !primary.isEmergency && vm.canRecordCalls()) {
                        val rec by vm.recording.collectAsStateWithLifecycle()
                        val on = rec is com.gitdailer.core.recording.RecState.Recording
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            SmallAction(if (on) DialerIcons.Stop else DialerIcons.Mic,
                                if (on) stringResource(R.string.record_stop, CallDuration.format((rec as com.gitdailer.core.recording.RecState.Recording).elapsedMs / 1000))
                                else stringResource(R.string.record_call)) { vm.toggleRecording(primary) }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    ControlTray(ui, vm, onKeypad = { keypad = true }, onAddCall = onAddCall, onAudio = {
                        if (s.audio.needsPicker) routeSheet = true else vm.controller.toggleSpeaker()
                    })
                }
                Spacer(Modifier.height(16.dp))
                BottomButtons(primary, controls.showIncoming, controls.callWaiting, keypad, vm, onHideKeypad = { keypad = false })
                Spacer(Modifier.height(24.dp))
            }
        },
    )

    primary.postDialWait?.let { tones ->
        AlertDialog(
            onDismissRequest = { vm.controller.postDialContinue(primary.id, false) },
            title = { Text(stringResource(R.string.post_dial_title)) },
            text = { Text(stringResource(R.string.post_dial_body, tones)) },
            confirmButton = { TextButton(onClick = { vm.controller.postDialContinue(primary.id, true) }) { Text(stringResource(R.string.send)) } },
            dismissButton = { TextButton(onClick = { vm.controller.postDialContinue(primary.id, false) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    // Prepare decline replies (and the slower on-device AI one) as soon as the phone rings.
    val ringingCall = primary?.takeIf { it.state.isIncomingRinging }
    LaunchedEffect(ringingCall?.id) { ringingCall?.let { vm.loadSmartReplies(it) } }
    val voiceAnswer by vm.behaviour.collectAsStateWithLifecycle()
    // Not during call waiting: the mic is busy with the live call and "answer" would be ambiguous.
    VoiceAnswerEffect(active = voiceAnswer.voiceAnswer && ringingCall != null && !controls.callWaiting) { cmd ->
        val id = ringingCall?.id ?: return@VoiceAnswerEffect
        if (cmd == VoiceCommand.ANSWER) vm.controller.answer(id) else vm.controller.reject(id)
    }
    if (replySheet || customReply) QuickReplySheet(vm, primary, customReply, { customReply = true }) { replySheet = false; customReply = false }
    if (remindSheet) {
        ActionSheet(stringResource(R.string.remind_title), null, listOf(15L, 60L, 180L).map { m ->
            SheetAction(stringResource(when (m) { 15L -> R.string.remind_15m; 60L -> R.string.remind_1h; else -> R.string.remind_3h }), DialerIcons.Bell) {
                vm.remind(primary, m * 60_000)
                Toast.makeText(context, R.string.reminder_set, Toast.LENGTH_SHORT).show()
            }
        }) { remindSheet = false }
    }
    if (routeSheet) {
        ActionSheet(stringResource(R.string.audio_route_title), null, s.audio.available.map { r ->
            SheetAction(routeLabel(context, r) + if (r.id == s.audio.current?.id) "  ✓" else "", routeIcon(r.type)) { vm.controller.selectRoute(r) }
        }) { routeSheet = false }
    }
    if (manageSheet) {
        val children = s.children(primary)
        ActionSheet(stringResource(R.string.conference), null, children.flatMap { c ->
            buildList {
                if (c.canSplit) add(SheetAction(stringResource(R.string.split) + " · " + vm.title(c), DialerIcons.Split) { vm.controller.split(c.id) })
                add(SheetAction(stringResource(R.string.hang_up_participant) + " · " + vm.title(c), DialerIcons.CallEnd, destructive = true) { vm.controller.end(c.id) })
            }
        }) { manageSheet = false }
    }
}

@Composable
private fun CallBackground(
    c: CallSnapshot, media: com.gitdailer.data.local.CallerMedia?, onMediaError: () -> Unit,
    photoSharp: Boolean = false, onPhotoSharp: (Boolean) -> Unit = {}, filter: String? = null,
) {
    val (top, bottom) = remember(c.lookupKey, c.number) { AvatarPalette.forKey(c.lookupKey ?: c.number) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top.copy(alpha = 0.9f), Color(0xFF050507), Color.Black)))) {
        if (media != null) {
            CallerMediaView(media, onError = onMediaError, filter = filter)
            // Keep name, timer and controls legible over any footage.
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.75f)))))
            return@Box
        }
        if (c.photoUri != null) {
            // A real contact photo fills the screen; a tiny thumbnail falls back to a soft blurred backdrop.
            FullBleedPhoto(c.photoUri.orEmpty(), Modifier.fillMaxSize().alpha(if (photoSharp) 1f else 0f), filter = filter, onSharp = onPhotoSharp)
            if (photoSharp) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent, Color.Black.copy(alpha = 0.2f), Color.Black.copy(alpha = 0.8f)))))
                return@Box
            }
            ContactAvatar(null, c.photoUri, c.lookupKey ?: c.number, 600.dp, Modifier.align(Alignment.TopCenter).blur(60.dp))
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, bottom.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.7f)))))
    }
}

@Composable
private fun Header(c: CallSnapshot, vm: InCallViewModel, modifier: Modifier, onManage: () -> Unit, childCount: Int, hasMedia: Boolean = false) {
    val context = LocalContext.current
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        c.simLabel?.let {
            Text(stringResource(R.string.via, it), style = DialerTheme.typography.caption, color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp))
            Spacer(Modifier.height(16.dp))
        }
        if (!hasMedia) {
            // The ringing pulse lives on the Answer/Decline buttons (owner, 1.2.1 device test), not on the face.
            ContactAvatar(c.displayName, c.photoUri, c.lookupKey ?: c.number, 104.dp)
            Spacer(Modifier.height(18.dp))
        }
        val behaviour by vm.behaviour.collectAsStateWithLifecycle()
        val poster by remember(c.lookupKey) { vm.poster(c.lookupKey) }.collectAsStateWithLifecycle(null)
        val showNumber = poster?.showNumber ?: behaviour.showSavedNumbers
        if (hasMedia && !c.isConference && c.displayName != null) {
            // Calling card: big styled name over the full-screen picture.
            PosterName(vm.title(c), poster?.font?.name ?: "CLASSIC", Color(poster?.color ?: 0xFFFFFFFFL), Modifier.semantics { heading() })
        } else {
            Text(vm.title(c), style = DialerTheme.typography.display, color = Color.White, textAlign = TextAlign.Center, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
        }
        val series = remember(c.number) { com.gitdailer.core.phonenumber.IndiaCallerSeries.classify(c.number) }
        val detail = listOfNotNull(
            if (c.displayName != null && !c.isHidden && !c.isConference) {
                (if (showNumber) listOfNotNull(c.numberLabel, vm.format(c.number)) else listOfNotNull(c.numberLabel)).joinToString(" · ").ifBlank { null }
            } else null,
            if (c.displayName == null && c.networkName != null && !c.isHidden) vm.format(c.number) + " · " + stringResource(R.string.name_from_network) else null,
            when (series) {
                com.gitdailer.core.phonenumber.IndiaCallerSeries.Kind.TELEMARKETING -> stringResource(R.string.series_telemarketing)
                com.gitdailer.core.phonenumber.IndiaCallerSeries.Kind.REGISTERED_SERVICE -> stringResource(R.string.series_service)
                null -> null
            },
            if (c.displayName == null) c.location else null,
            if (c.isConference && childCount > 0) pluralStringResource(R.plurals.conference_participants, childCount, childCount) else null,
        ).filter { it.isNotBlank() }
        detail.forEach { Text(it, style = DialerTheme.typography.callout, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center) }
        Spacer(Modifier.height(8.dp))
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(c.state) { while (c.state == CallState.ACTIVE) { now = System.currentTimeMillis(); delay(1000) } }
        Text(statusText(context, c, c.connectedAtMillis, now), style = DialerTheme.typography.callTimer, color = Color.White.copy(alpha = 0.9f))
        val badges = listOfNotNull(if (c.isHdAudio) stringResource(R.string.hd_call) else null, if (c.isWifi) stringResource(R.string.wifi_call) else null)
        if (badges.isNotEmpty()) Text(badges.joinToString(" · "), style = DialerTheme.typography.caption, color = Color.White.copy(alpha = 0.6f))
        ProtectionNotice(c)
        // 1.3: live scam warning (ringing and during the call) and the "why" card (while ringing).
        val card by remember(c.id, c.lookupKey) { vm.smartCard(c) }.collectAsStateWithLifecycle()
        card?.warning?.let { w -> if (c.state != CallState.DISCONNECTED) ScamBanner(w, card!!.familyNumber != null, card!!.familyName) { wa -> vm.alertFamily(c, card!!, wa) } }
        if (c.state.isIncomingRinging || c.state == CallState.DIALING || c.state == CallState.CONNECTING) {
            val brief by remember(c.id, c.lookupKey) { vm.brief(c) }.collectAsStateWithLifecycle()
            brief?.let { BriefCard(it) }
            card?.let { if (c.state.isIncomingRinging && (it.why != null || it.promiseDueAt != null)) WhyCard(it) }
        }
        if (c.isConference && childCount > 0) {
            Spacer(Modifier.height(10.dp))
            PillButton(stringResource(R.string.manage), onManage, style = PillStyle.Glass)
        }
    }
}

/** "Last talked 3 days ago · 12 min" plus the latest note, so you pick up knowing the context. */
@Composable
private fun BriefCard(b: com.gitdailer.data.calllog.stats.CallBrief) {
    val res = androidx.compose.ui.platform.LocalResources.current
    val lines = buildList {
        b.lastTalkedAt?.let { at ->
            val ago = DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
            val mins = (b.lastTalkSeconds + 59) / 60
            add(res.getString(R.string.brief_last_talked, ago.replaceFirstChar { it.lowercase() }, mins))
        } ?: add(res.getString(R.string.brief_never_talked))
        if (b.missedSince > 0) add(res.getQuantityString(R.plurals.brief_missed, b.missedSince, b.missedSince))
    }
    Spacer(Modifier.height(12.dp))
    Column(
        Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(lines.joinToString(" · "), style = DialerTheme.typography.footnote, color = Color.White.copy(alpha = 0.9f), textAlign = TextAlign.Center)
        b.note?.let {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(DialerIcons.Note, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(it, style = DialerTheme.typography.footnote, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Scam shield: a plain warning, never a block. Family mode can tell the family contact. */
@Composable
private fun ScamBanner(w: com.gitdailer.domain.protection.ScamWarning, canAlert: Boolean, familyName: String?, onAlert: (whatsapp: Boolean) -> Unit) {
    val colors = DialerTheme.colors
    val res = androidx.compose.ui.platform.LocalResources.current
    val title = res.getString(when (w.kind) {
        com.gitdailer.domain.protection.ScamKind.DIGITAL_ARREST -> R.string.scam_digital_arrest
        com.gitdailer.domain.protection.ScamKind.POLICE_CBI -> R.string.scam_police
        com.gitdailer.domain.protection.ScamKind.COURIER_CUSTOMS -> R.string.scam_courier
        com.gitdailer.domain.protection.ScamKind.ACCOUNT_BLOCKED -> R.string.scam_account_blocked
        com.gitdailer.domain.protection.ScamKind.KYC -> R.string.scam_kyc
        com.gitdailer.domain.protection.ScamKind.OTP -> R.string.scam_otp
        com.gitdailer.domain.protection.ScamKind.SMS_SCAM -> R.string.scam_sms
        com.gitdailer.domain.protection.ScamKind.BLOCKED_IN_KOVE -> R.string.scam_blocked_in_kove
        com.gitdailer.domain.protection.ScamKind.SHARED_SPAM -> R.string.scam_shared_list
        com.gitdailer.domain.protection.ScamKind.SPAM_CALLER -> R.string.scam_spam_caller
    })
    val source = when {
        w.fromKove && w.minutesAgo != null -> res.getString(R.string.scam_from_kove, w.minutesAgo)
        else -> null
    }
    val serious = w.kind != com.gitdailer.domain.protection.ScamKind.SHARED_SPAM && w.kind != com.gitdailer.domain.protection.ScamKind.SPAM_CALLER &&
        w.kind != com.gitdailer.domain.protection.ScamKind.BLOCKED_IN_KOVE
    Spacer(Modifier.height(10.dp))
    Column(
        Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(16.dp)).background(colors.warning.copy(alpha = if (serious) 0.32f else 0.2f))
            .padding(horizontal = 14.dp, vertical = 10.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(DialerIcons.Warning, null, tint = colors.warning, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = DialerTheme.typography.footnote, color = Color.White)
        }
        source?.let { Text(it, style = DialerTheme.typography.caption, color = Color.White.copy(alpha = 0.85f)) }
        if (serious) Text(stringResource(R.string.scam_advice), style = DialerTheme.typography.caption, color = Color.White.copy(alpha = 0.85f))
        if (serious && canAlert) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(stringResource(R.string.family_alert_sms, familyName ?: stringResource(R.string.family_someone)), { onAlert(false) }, style = PillStyle.Glass)
                PillButton(stringResource(R.string.family_alert_whatsapp), { onAlert(true) }, style = PillStyle.Glass)
            }
        }
    }
}

/** Why they may be calling: the assistant's last note about them, a call-back you promised, the last call's tag. */
@Composable
private fun WhyCard(card: SmartCard) {
    val res = androidx.compose.ui.platform.LocalResources.current
    Spacer(Modifier.height(8.dp))
    Column(
        Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        card.promiseDueAt?.let { due ->
            val whenText = DateUtils.getRelativeTimeSpanString(due, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(DialerIcons.Bell, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(res.getString(R.string.why_promise, whenText), style = DialerTheme.typography.footnote, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        card.why?.let { w ->
            val head = listOfNotNull(
                w.at?.let { DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString() },
                w.category?.replace('_', ' ')?.replaceFirstChar { it.uppercase() },
            ).joinToString(" · ")
            Text(res.getString(R.string.why_assistant_head, head).trim().trimEnd('·', ' '), style = DialerTheme.typography.caption, color = Color.White.copy(alpha = 0.7f))
            w.note?.let { Text(res.getString(R.string.why_ai_note, it), style = DialerTheme.typography.footnote, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            w.callbackTime?.let { Text(res.getString(R.string.why_callback, it), style = DialerTheme.typography.caption, color = Color.White.copy(alpha = 0.85f)) }
        }
    }
}

@Composable
private fun ProtectionNotice(c: CallSnapshot) {
    val colors = DialerTheme.colors
    val reason = c.protectionReasons.firstOrNull()?.code
    val text = when {
        c.protection == RuleAction.WARN && reason != null -> stringResource(R.string.caution, reasonText(reason))
        c.protection == RuleAction.SILENCE && reason != null -> stringResource(R.string.silenced, reasonText(reason))
        c.verified == false && c.state.isIncomingRinging -> stringResource(R.string.not_verified_warning)
        c.verified == true && c.state.isIncomingRinging -> stringResource(R.string.verified)
        else -> null
    } ?: return
    val warn = c.protection != null || c.verified == false
    Spacer(Modifier.height(12.dp))
    Row(
        Modifier.clip(RoundedCornerShape(14.dp)).background((if (warn) colors.warning else colors.verified).copy(alpha = 0.22f)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (warn) DialerIcons.Warning else DialerIcons.Verified, null, tint = if (warn) colors.warning else colors.verified, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(text, style = DialerTheme.typography.footnote, color = Color.White)
            // Why it looks like spam, in plain words (the two strongest reasons).
            val why = c.protectionReasons.firstOrNull { it.code == ReasonCode.LIKELY_SPAM }?.detail?.let(::spamWhy).orEmpty()
            if (why.isNotEmpty()) Text(why.take(2).map { stringResource(it) }.joinToString(" · "), style = DialerTheme.typography.caption, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

/** Reasons in the spam score's detail ("87|TELEMARKETING_SERIES,…"), as string ids, strongest first. */
internal fun spamWhy(detail: String): List<Int> = detail.substringAfter('|', "").split(',').mapNotNull { n ->
    when (n) {
        "TELEMARKETING_SERIES" -> R.string.why_telemarketing
        "PREMIUM_OR_SHARED_COST" -> R.string.why_premium
        "LOOKS_LIKE_OWN_NUMBER" -> R.string.why_lookalike
        "FAILED_VERIFICATION" -> R.string.why_unverified
        "CAMPAIGN_BURST" -> R.string.why_campaign
        "INTERNATIONAL_ONE_RING" -> R.string.why_one_ring
        "REPORTED_PREFIX" -> R.string.why_reported_block
        "LEARNED_SPAM_BLOCK" -> R.string.why_learned
        "REPEATED_SHORT" -> R.string.why_repeated
        "INTERNATIONAL_UNKNOWN" -> R.string.why_international
        "VOIP" -> R.string.why_voip
        "NEVER_ANSWERED_BEFORE" -> R.string.why_never_answered
        "NIGHT_CALL" -> R.string.why_night
        else -> null
    }
}

@Composable
private fun reasonText(code: ReasonCode): String = stringResource(
    when (code) {
        ReasonCode.HIDDEN_NUMBER -> R.string.incall_reason_hidden
        ReasonCode.UNKNOWN_NUMBER -> R.string.incall_reason_unknown
        ReasonCode.NETWORK_VERIFICATION_FAILED -> R.string.incall_reason_unverified
        ReasonCode.REPEATED_SHORT_CALLS -> R.string.incall_reason_repeated
        ReasonCode.FIRST_TIME_CALLER -> R.string.incall_reason_first_time
        ReasonCode.LIKELY_SPAM -> R.string.incall_reason_likely_spam
        ReasonCode.QUIET_HOURS -> R.string.reason_quiet
        ReasonCode.REPEAT_CALL_BREAKTHROUGH -> R.string.incall_reason_repeat_call
        ReasonCode.SHARED_SPAM_LIST -> R.string.incall_reason_shared_list
        ReasonCode.FAMILY_MODE -> R.string.incall_reason_family
        ReasonCode.USER_BLOCK_RULE, ReasonCode.PREFIX_RULE, ReasonCode.COUNTRY_RULE -> R.string.incall_reason_rule
        else -> R.string.reason_other
    },
)

internal fun statusText(context: Context, c: CallSnapshot, connectedAt: Long?, now: Long = System.currentTimeMillis()): String = when (c.state) {
    CallState.RINGING, CallState.SIMULATED_RINGING -> c.simLabel?.let { context.getString(R.string.incoming_via, it) } ?: context.getString(R.string.incoming_call)
    CallState.DIALING, CallState.NEW, CallState.SELECT_PHONE_ACCOUNT -> context.getString(R.string.calling)
    CallState.CONNECTING, CallState.PULLING_CALL -> context.getString(R.string.connecting)
    CallState.HOLDING -> context.getString(R.string.on_hold)
    CallState.DISCONNECTING -> context.getString(R.string.ending)
    CallState.DISCONNECTED -> when (c.disconnect?.kind) {
        DisconnectKind.BUSY -> context.getString(R.string.busy)
        DisconnectKind.ERROR, DisconnectKind.RESTRICTED -> c.disconnect?.description ?: context.getString(R.string.call_failed)
        else -> context.getString(R.string.call_ended) + (connectedAt?.let { " · " + CallDuration.format((now - it) / 1000) } ?: "")
    }
    else -> connectedAt?.let { CallDuration.format((now - it) / 1000) } ?: "0:00"
}

@Composable
private fun IncomingActions(canReply: Boolean, canRemind: Boolean, onReply: () -> Unit, onRemind: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 40.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        if (canRemind) SmallAction(DialerIcons.Bell, stringResource(R.string.remind_me), onRemind)
        if (canReply) SmallAction(DialerIcons.Message, stringResource(R.string.message), onReply)
    }
}

/** Handled by the main activity: opens the conversation recorder for this call. */

@Composable
private fun SmallAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        Text(label, style = DialerTheme.typography.caption, color = Color.White)
    }
}

@Composable
private fun ControlTray(ui: InCallUiState, vm: InCallViewModel, onKeypad: () -> Unit, onAddCall: () -> Unit, onAudio: () -> Unit) {
    val c = ui.controls
    val audio = ui.calls.audio
    val primary = ui.calls.primary ?: return
    val audioIcon = when (audio.current?.type) {
        AudioRouteType.BLUETOOTH -> DialerIcons.Bluetooth
        AudioRouteType.WIRED_HEADSET -> DialerIcons.Headset
        else -> DialerIcons.Speaker
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).glass(RoundedCornerShape(32.dp)).padding(vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ToggleControl(DialerIcons.Mute, stringResource(R.string.mute), audio.muted, { vm.controller.setMuted(!audio.muted) }, enabled = c.canMute)
            ToggleControl(DialerIcons.Keypad, stringResource(R.string.keypad), false, onKeypad, enabled = c.canKeypad)
            ToggleControl(audioIcon, stringResource(if (audio.needsPicker) R.string.audio else R.string.speaker),
                audio.isSpeaker || audio.current?.type == AudioRouteType.BLUETOOTH, onAudio, enabled = c.canAudioRoute)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (c.canSwap) ToggleControl(DialerIcons.Swap, stringResource(R.string.swap), false, { vm.controller.swap() })
            else ToggleControl(DialerIcons.AddCall, stringResource(R.string.add_call), false, onAddCall, enabled = c.canAddCall)
            if (c.canMerge) ToggleControl(DialerIcons.Merge, stringResource(R.string.merge), false, { vm.controller.merge(primary.id) })
            else ToggleControl(if (c.isHeld) DialerIcons.Resume else DialerIcons.Hold, stringResource(if (c.isHeld) R.string.resume else R.string.hold),
                c.isHeld, { vm.controller.toggleHold(primary.id) }, enabled = c.canHold || c.isHeld)
        }
    }
}

@Composable
private fun BottomButtons(c: CallSnapshot, incoming: Boolean, callWaiting: Boolean, keypad: Boolean, vm: InCallViewModel, onHideKeypad: () -> Unit) {
    val colors = DialerTheme.colors
    if (c.state == CallState.DISCONNECTED) return
    if (incoming) {
        if (callWaiting) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(stringResource(R.string.hold_and_answer), { vm.controller.answer(c.id) }, Modifier.fillMaxWidth(), icon = DialerIcons.Hold)
                PillButton(stringResource(R.string.end_and_answer), { vm.controller.endAndAnswer(c.id) }, Modifier.fillMaxWidth(), style = PillStyle.Glass, icon = DialerIcons.Call)
                PillButton(stringResource(R.string.decline), { vm.controller.reject(c.id) }, Modifier.fillMaxWidth(), style = PillStyle.Danger, icon = DialerIcons.CallEnd)
            }
        } else {
            val b by vm.behaviour.collectAsStateWithLifecycle()
            if (b.slideToAnswer) {
                SlideToAnswer(onAnswer = { vm.controller.answer(c.id) }, onDecline = { vm.controller.reject(c.id) })
            } else Row(Modifier.fillMaxWidth().padding(horizontal = 40.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                RingPulse(active = true, color = colors.endCall) {
                    LabeledCall(stringResource(R.string.decline), colors.endCall, DialerIcons.CallEnd) { vm.controller.reject(c.id) }
                }
                RingPulse(active = true, color = colors.call) {
                    LabeledCall(stringResource(R.string.answer), colors.call, DialerIcons.Call) { vm.controller.answer(c.id) }
                }
            }
        }
        return
    }
    Box(Modifier.fillMaxWidth()) {
        CallButton({ vm.controller.end(c.id) }, Modifier.align(Alignment.Center), contentDescription = stringResource(R.string.end_call), color = colors.endCall, icon = DialerIcons.CallEnd)
        if (keypad) TextButton(onClick = onHideKeypad, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp)) {
            Text(stringResource(R.string.hide_keypad), color = Color.White)
        }
    }
}

@Composable
private fun LabeledCall(label: String, color: Color, icon: ImageVector, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CallButton(onClick, contentDescription = label, color = color, icon = icon)
        Spacer(Modifier.height(6.dp))
        Text(label, style = DialerTheme.typography.footnote, color = Color.White)
    }
}

/** [custom] lives in the caller: the sheet closes itself before an action runs, so state kept here would be lost with it. */
@Composable
private fun QuickReplySheet(vm: InCallViewModel, c: CallSnapshot, custom: Boolean, onCustom: () -> Unit, onDismiss: () -> Unit) {
    val responses by vm.responses.collectAsStateWithLifecycle()
    if (custom) {
        var text by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.quick_reply_title)) },
            text = { OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 2) },
            confirmButton = { TextButton(onClick = { vm.declineWithMessage(c, text.trim()); onDismiss() }, enabled = text.isNotBlank()) { Text(stringResource(R.string.send)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        )
        return
    }
    LaunchedEffect(c.id, c.lookupKey) { vm.loadSmartReplies(c) }
    val smart by vm.smartReplies.collectAsStateWithLifecycle()
    val texts = responses.map { it.text }.ifEmpty { vm.controller.cannedResponses(c.id) }.filter { t -> smart.none { it.text == t } }
    ActionSheet(stringResource(R.string.quick_reply_title), null,
        smart.map { r ->
            SheetAction(r.text, if (r.kind == com.gitdailer.data.local.replies.SmartReply.Kind.AI) DialerIcons.Sparkle else if (r.remindAt != null) DialerIcons.Bell else DialerIcons.Message) {
                vm.replyWith(c, r)
            }
        } +
            texts.map { t -> SheetAction(t, DialerIcons.Message) { vm.declineWithMessage(c, t) } } +
            SheetAction(stringResource(R.string.custom_message), DialerIcons.Edit) { onCustom() },
    ) { onDismiss() }
}

private fun routeLabel(context: Context, r: AudioRoute): String = r.name ?: context.getString(
    when (r.type) {
        AudioRouteType.EARPIECE -> R.string.route_phone
        AudioRouteType.SPEAKER -> R.string.route_speaker
        AudioRouteType.WIRED_HEADSET -> R.string.route_wired
        AudioRouteType.BLUETOOTH -> R.string.route_bluetooth
        AudioRouteType.STREAMING -> R.string.route_streaming
    },
)

private fun routeIcon(t: AudioRouteType): ImageVector = when (t) {
    AudioRouteType.EARPIECE -> DialerIcons.Earpiece
    AudioRouteType.SPEAKER -> DialerIcons.Speaker
    AudioRouteType.WIRED_HEADSET -> DialerIcons.Headset
    AudioRouteType.BLUETOOTH -> DialerIcons.Bluetooth
    AudioRouteType.STREAMING -> DialerIcons.Speaker
}

/** Redial after a call that didn't connect. A busy line redials by itself after a short countdown (cancellable). */
@Composable
private fun RedialBar(c: CallSnapshot, vm: InCallViewModel, onClose: () -> Unit) {
    val auto = remember(c.id) { com.gitdailer.telecom.core.RedialPolicy.auto(c, vm.redialAttempts(c.number)) }
    var cancelled by remember(c.id) { mutableStateOf(false) }
    var left by remember(c.id) { mutableStateOf(com.gitdailer.telecom.core.RedialPolicy.COUNTDOWN_S) }
    LaunchedEffect(c.id, cancelled) {
        if (!auto || cancelled) return@LaunchedEffect
        while (left > 0) { kotlinx.coroutines.delay(1000); left-- }
        vm.redial(c)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        com.gitdailer.core.designsystem.component.PillButton(
            if (auto && !cancelled) stringResource(R.string.redial_in, left) else stringResource(R.string.redial),
            { cancelled = true; vm.redial(c) }, Modifier.weight(1f), icon = DialerIcons.Call,
        )
        com.gitdailer.core.designsystem.component.PillButton(
            stringResource(if (auto && !cancelled) R.string.cancel else R.string.close), { if (auto && !cancelled) cancelled = true else onClose() },
            Modifier.weight(1f), style = com.gitdailer.core.designsystem.component.PillStyle.Soft,
        )
    }
}

/**
 * Ringtone visualiser: while a call rings, soft rings ripple out from the photo with a "ba-dum" beat,
 * in time with the usual ring-and-vibrate rhythm (about 1 s on, 1 s off). Still when motion is reduced.
 */
@Composable
private fun RingPulse(active: Boolean, color: Color = DialerTheme.colors.accent, content: @Composable () -> Unit) {
    val reduced = DialerTheme.motion.reduced
    Box(contentAlignment = Alignment.TopCenter) {
        if (active && reduced) {
            // Motion off: a still, soft halo, so a ringing call is still marked.
            androidx.compose.foundation.Canvas(Modifier.size(72.dp)) {
                val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
                val r = size.minDimension / 2 + 14.dp.toPx()
                drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(
                    0.55f to color.copy(alpha = 0.28f), 1f to Color.Transparent, center = c, radius = r), radius = r, center = c)
            }
        } else if (active) {
            val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "ring")
            val phase by t.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(2600, easing = androidx.compose.animation.core.LinearEasing)), label = "phase")
            // Soft glow that swells out from the round button and fades: filled radial gradients, no hard outline.
            androidx.compose.foundation.Canvas(Modifier.size(72.dp)) {
                val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
                val r0 = size.minDimension / 2
                listOf(0f, 0.5f).forEach { start ->
                    val p = (phase - start + 1f) % 1f
                    val eased = 1f - (1f - p) * (1f - p)
                    val r = r0 + eased * 26.dp.toPx()
                    val a = 0.30f * (1f - p) * (1f - p)
                    drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(
                        0f to color.copy(alpha = a * 0.35f), (r0 / r).coerceIn(0f, 0.95f) to color.copy(alpha = a), 1f to Color.Transparent,
                        center = c, radius = r), radius = r, center = c)
                }
            }
        }
        content()
    }
}

/** Optional "slide to answer": drag the phone right to answer, left to decline (Settings → Calling). */
@Composable
private fun SlideToAnswer(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val colors = DialerTheme.colors
    val haptics = DialerTheme.haptics
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val offset = remember { androidx.compose.animation.core.Animatable(0f) }
    var done by remember { mutableStateOf(false) }
    val answerLabel = stringResource(R.string.answer)
    val slideLabel = stringResource(R.string.slide_to_answer)
    val declineLabel = stringResource(R.string.decline)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 28.dp).height(76.dp)
        .clip(RoundedCornerShape(38.dp)).background(Color.White.copy(alpha = 0.14f))) {
        val thumb = 64.dp
        val maxPx = with(androidx.compose.ui.platform.LocalDensity.current) { (maxWidth - thumb).toPx() / 2 - 6.dp.toPx() }
        Row(Modifier.fillMaxSize().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(DialerIcons.CallEnd, null, tint = colors.endCall)
            Text(stringResource(R.string.slide_to_answer), style = DialerTheme.typography.footnote, color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Icon(DialerIcons.Call, null, tint = colors.call)
        }
        val f = (offset.value / maxPx).coerceIn(-1f, 1f)
        Box(
            Modifier.align(Alignment.Center).graphicsLayer { translationX = offset.value }.size(thumb).clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (f < 0) androidx.compose.ui.graphics.lerp(Color.White, colors.endCall, -f) else androidx.compose.ui.graphics.lerp(Color.White, colors.call, f))
                .pointerInput(maxPx) {
                    detectHorizontalDragGestures(
                        onDragCancel = { scope.launch { if (!done) offset.animateTo(0f, androidx.compose.animation.core.spring()) } },
                        onDragEnd = {
                            scope.launch {
                                when {
                                    done -> Unit
                                    offset.value > maxPx * 0.8f -> { done = true; haptics.confirm(); onAnswer() }
                                    offset.value < -maxPx * 0.8f -> { done = true; haptics.confirm(); onDecline() }
                                    else -> offset.animateTo(0f, androidx.compose.animation.core.spring())
                                }
                            }
                        },
                    ) { _, d -> scope.launch { offset.snapTo((offset.value + d).coerceIn(-maxPx, maxPx)) } }
                }
                .semantics {
                    // Screen readers can't drag: offer Answer and Decline as actions.
                    contentDescription = slideLabel
                    customActions = listOf(
                        androidx.compose.ui.semantics.CustomAccessibilityAction(answerLabel) { onAnswer(); true },
                        androidx.compose.ui.semantics.CustomAccessibilityAction(declineLabel) { onDecline(); true },
                    )
                },
            contentAlignment = Alignment.Center,
        ) { Icon(DialerIcons.Call, null, tint = if (kotlin.math.abs(f) > 0.3f) Color.White else colors.call) }
    }
}
