package com.gitdailer.feature.incall

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.local.QuickResponsesRepository
import com.gitdailer.data.local.replies.SmartReply
import com.gitdailer.data.sim.SimRepository
import com.gitdailer.telecom.CallController
import com.gitdailer.telecom.ReminderScheduler
import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallsState
import com.gitdailer.telecom.core.InCallControls
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class InCallUiState(val calls: CallsState = CallsState(), val controls: InCallControls = InCallControls.from(CallsState()))

@HiltViewModel
class InCallViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val controller: CallController,
    private val numbers: PhoneNumbers,
    private val sims: SimRepository,
    private val quickResponses: QuickResponsesRepository,
    private val reminders: ReminderScheduler,
    private val callerMedia: com.gitdailer.data.local.CallerMediaRepository,
    private val calendar: com.gitdailer.data.local.replies.CalendarBusyReader,
    private val callLog: com.gitdailer.data.calllog.CallLogRepository,
    private val placer: com.gitdailer.telecom.CallPlacer,
    private val recorder: com.gitdailer.core.recording.RecordingManager,
    private val memorySettings: com.gitdailer.data.memory.MemorySettings,
    private val ai: com.gitdailer.core.ai.OnDeviceAi,
    private val notes: com.gitdailer.data.local.NotesRepository,
    private val posters: com.gitdailer.data.local.CallerPosterRepository,
    private val settings: com.gitdailer.data.preferences.SettingsRepository,
    private val callerContexts: com.gitdailer.core.common.CallerContextSource,
    private val kove: com.gitdailer.data.local.KoveReader,
    private val scamSignals: com.gitdailer.data.local.ScamSignalsRepository,
    private val sharedSpam: com.gitdailer.data.local.SharedSpamRepository,
    private val remindersRepo: com.gitdailer.data.local.RemindersRepository,
    private val ownerStatus: com.gitdailer.data.local.replies.ReplyStatusSource,
) : ViewModel() {
    val smartSettings: StateFlow<com.gitdailer.core.model.SmartSettings> =
        settings.smart.stateIn(viewModelScope, SharingStarted.Eagerly, com.gitdailer.core.model.SmartSettings())

    private val cards = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.flow.MutableStateFlow<SmartCard?>>()

    /**
     * 1.3 scam shield + "why" card for this call, worked out once per call on the phone (Pro). Never blocks;
     * any failure shows nothing.
     */
    fun smartCard(c: CallSnapshot): StateFlow<SmartCard?> = cards.getOrPut(c.id + "|" + c.lookupKey) { // the contact arrives a moment after the call: judge again once it is known
        kotlinx.coroutines.flow.MutableStateFlow<SmartCard?>(null).also { flow ->
            if (c.isHidden || c.number.isBlank() || c.isEmergency || c.isConference || c.isVoicemail) return@also
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val smart = settings.smartNow()
                    if (!settings.isPro.first() || (!smart.scamShield && !smart.whyCard)) return@runCatching
                    val now = System.currentTimeMillis()
                    val region = sims.regionIso(null)
                    val e164 = numbers.toE164(c.number, region)
                    val ctx = runCatching { callerContexts.callerContext(c.number) }.getOrNull()
                    val warning = if (!smart.scamShield) null else {
                        val clues = kove.rowsFor(c.number).map { com.gitdailer.domain.protection.ScamClue(it.verdict, it.reasonCode, it.atMs, true) } +
                            (e164?.let { scamSignals.forNumber(it, now - com.gitdailer.domain.protection.ScamShield.SMS_WINDOW_MS) }.orEmpty()
                                .map { com.gitdailer.domain.protection.ScamClue(it.verdict, it.reasonCode, it.at, false) })
                        val shared = smart.sharedSpamDownload && c.lookupKey == null && e164 != null && sharedSpam.find(e164) != null
                        com.gitdailer.domain.protection.ScamShield.assess(now, c.lookupKey != null, c.protectionReasons.map { it.code }, clues, ctx?.callerText, shared)
                    }
                    // Remember a scam pattern the caller used with the assistant, so Kove can warn about their texts too.
                    if (warning != null && e164 != null && com.gitdailer.domain.protection.ScamShield.fromText(ctx?.callerText) != null) {
                        runCatching { scamSignals.record(e164, "scam", "assistant_flagged", now) }
                    }
                    val promise = if (!smart.whyCard) null else remindersRepo.pending.first()
                        .filter { !it.done && it.kind == com.gitdailer.core.model.ReminderKind.CALLBACK && numbers.isSameNumber(it.number.orEmpty(), c.number, region) }
                        .minByOrNull { it.dueAt }
                    val card = SmartCard(
                        warning = warning,
                        why = if (smart.whyCard) ctx?.takeIf { it.note != null || it.category != null || it.callbackTime != null } else null,
                        promiseDueAt = promise?.dueAt,
                        promiseNote = promise?.note,
                        familyName = smart.familyContactName.ifBlank { null },
                        familyNumber = smart.familyContactNumber.takeIf { smart.familyMode && smart.familyScamAlert && it.isNotBlank() },
                    )
                    if (!card.isEmpty) flow.value = card
                }.onFailure { com.gitdailer.core.common.AppLog.w("smart card skipped", it) }
            }
        }
    }

    /** Family mode: tell the family contact about a scam call, through their SMS app or WhatsApp (no permission). */
    fun alertFamily(c: CallSnapshot, card: SmartCard, whatsapp: Boolean) {
        val to = card.familyNumber ?: return
        val text = context.getString(R.string.family_alert_text, title(c), format(c.number))
        val intent = if (whatsapp) {
            android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://wa.me/" + to.filter(Char::isDigit) + "?text=" + android.net.Uri.encode(text)))
        } else {
            android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + android.net.Uri.encode(to))).putExtra("sms_body", text)
        }
        runCatching { context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { com.gitdailer.core.common.AppLog.w("family alert: no app", it) }
    }

    val behaviour: StateFlow<com.gitdailer.core.model.BehaviourSettings> =
        settings.behaviour.stateIn(viewModelScope, SharingStarted.Eagerly, com.gitdailer.core.model.BehaviourSettings())
    fun poster(lookupKey: String?): kotlinx.coroutines.flow.Flow<com.gitdailer.data.local.CallerPoster?> =
        lookupKey?.let(posters::observe) ?: kotlinx.coroutines.flow.flowOf(null)

    private val _smart = kotlinx.coroutines.flow.MutableStateFlow<List<SmartReply>>(emptyList())
    /** Context-aware replies for the current incoming call; empty until [loadSmartReplies] runs. */
    val smartReplies: StateFlow<List<SmartReply>> = _smart

    private val briefs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.flow.MutableStateFlow<com.gitdailer.data.calllog.stats.CallBrief?>>()

    /** Context for the person on this call (last conversation, missed tries, latest note); computed once per call. */
    fun brief(c: CallSnapshot): StateFlow<com.gitdailer.data.calllog.stats.CallBrief?> = briefs.getOrPut(c.id + "|" + c.lookupKey) {
        kotlinx.coroutines.flow.MutableStateFlow<com.gitdailer.data.calllog.stats.CallBrief?>(null).also { flow ->
            if (c.isHidden || c.number.isBlank() || c.isEmergency || c.isConference) return@also
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val region = sims.regionIso(null)
                val history = runCatching {
                    callLog.since(System.currentTimeMillis() - 365L * 86_400_000L, 3000).filter { numbers.isSameNumber(it.number, c.number, region) }
                }.getOrDefault(emptyList())
                val note = c.lookupKey?.let { k -> runCatching { notes.notesFor(k).first().maxByOrNull { it.updatedAt }?.text }.getOrNull() }
                flow.value = com.gitdailer.data.calllog.stats.CallBriefBuilder.build(history, note).takeUnless { it.isEmpty }
            }
        }
    }

    private var smartFor: String? = null

    /** Loads once per call: started when the phone rings, so replies are ready when the sheet opens. */
    fun loadSmartReplies(c: CallSnapshot) {
        val key = c.id + "|" + c.lookupKey
        if (smartFor == key) return
        smartFor = key
        _smart.value = emptyList()
        if (c.isHidden || c.number.isBlank()) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val attempts = 1 + runCatching {
                callLog.since(now - 15 * 60_000L, 50).count { e ->
                    (e.type == com.gitdailer.core.model.CallType.MISSED || e.type == com.gitdailer.core.model.CallType.REJECTED) &&
                        numbers.isSameNumber(e.number, c.number, sims.regionIso(null))
                }
            }.getOrDefault(0)
            // Read from the store here: smartSettings.value may still be the default just after a cold start.
            val smart = runCatching { settings.smartNow() }.getOrDefault(com.gitdailer.core.model.SmartSettings())
            // "Right now I'm..." from the call assistant (kept on the phone, also read while the assistant is off).
            val status = runCatching { ownerStatus.replyStatus() }.getOrDefault(com.gitdailer.data.local.replies.ReplyStatus.NONE)
            val ctx = com.gitdailer.data.local.replies.ReplyContext(
                now = java.time.ZonedDateTime.now(), events = calendar.around(now), recentAttempts = attempts, isContact = c.lookupKey != null,
                replyLanguage = smart.replyLanguage, replyGender = smart.replyGender, status = status,
            )
            val bank = if (smart.replyLanguage == com.gitdailer.core.model.ReplyLanguage.ENGLISH) com.gitdailer.data.local.replies.ReplyBank.EMPTY
                else com.gitdailer.data.local.replies.ReplyBank.load(context.assets)
            val rules = com.gitdailer.data.local.replies.SmartReplies.suggest(ctx, bank)
            _smart.value = rules
            // Optional extra from the on-device model. Rule replies are already showing, so nothing waits on it;
            // it is added when ready (started at ring time, so usually before the sheet is opened).
            val extra = com.gitdailer.data.local.replies.SmartReplies.cleanAi(ai.complete(com.gitdailer.data.local.replies.SmartReplies.aiPrompt(ctx, rules), timeoutMs = 15_000))
            if (extra != null && smartFor == key && rules.none { it.text.equals(extra, true) }) _smart.value = rules + SmartReply(extra, null, SmartReply.Kind.AI)
        }
    }

    /** Declines with the message and, if it promised a call-back time, schedules a reminder to keep it. */
    /** Personal call recording: offered only when the user switched on the recording service (and accepted the notice). */
    val recording: StateFlow<com.gitdailer.core.recording.RecState> = recorder.state
    fun canRecordCalls(): Boolean = memorySettings.get().consentAccepted && com.gitdailer.core.recording.CallRecordingAccess.isEnabled(context)
    fun toggleRecording(c: CallSnapshot) {
        val r = recorder.state.value
        if (r is com.gitdailer.core.recording.RecState.Recording) {
            com.gitdailer.core.recording.RecordingService.send(context, com.gitdailer.core.recording.RecordingService.ACTION_STOP)
        } else {
            com.gitdailer.core.recording.RecordingService.start(context, com.gitdailer.data.memory.Source.CALL_MIC, c.lookupKey, c.displayName, c.number.takeUnless { c.isHidden })
        }
    }

    /** Auto-redial attempts per number while this screen is open. */
    private val redials = HashMap<String, Int>()
    fun redialAttempts(number: String) = redials[number] ?: 0
    fun redial(c: CallSnapshot) {
        redials[c.number] = redialAttempts(c.number) + 1
        viewModelScope.launch { placer.place(c.number, c.simKey, c.lookupKey) }
    }

    /**
     * Declines with a text. Telecom sends it itself when the phone's SMS app supports "respond via
     * message"; otherwise (common on OnePlus and others) the call is declined and the SMS app opens
     * with the text filled in, so the user only taps Send. No SMS permission is needed either way.
     */
    fun declineWithMessage(c: CallSnapshot, text: String) {
        val smart = smartSettings.value
        if (smart.busyReplies) autoRemind(c, text)
        if (ReplyRules.telecomSends(c)) { controller.reject(c.id, text); return }
        controller.reject(c.id)
        val sms = android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + android.net.Uri.encode(c.number)))
            .putExtra("sms_body", text).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        // 1.3 (K4): when Kove is installed, the reply opens in Kove; if that fails, the usual SMS app.
        val viaKove = smart.busyReplies && kove.installed() &&
            runCatching { context.startActivity(android.content.Intent(sms).setPackage(com.gitdailer.data.local.KoveContract.KOVE_PACKAGE)) }.isSuccess
        if (!viaKove) runCatching { context.startActivity(sms) }.onFailure { com.gitdailer.core.common.AppLog.w("no sms app for reply", it) }
    }

    private var remindedFor: String? = null

    /** Busy replies (Pro): a reply that promises a call back sets the reminder by itself, once per call. */
    private fun autoRemind(c: CallSnapshot, text: String) {
        if (remindedFor == c.id) return
        val inMs = CallbackTime.remindIn(text, java.time.ZonedDateTime.now()) ?: return
        remindedFor = c.id
        viewModelScope.launch {
            if (!settings.isPro.first()) return@launch
            reminders.remindToCallBack(c.number, c.displayName, c.lookupKey, inMs.coerceAtLeast(60_000), note = text)
        }
    }

    fun replyWith(c: CallSnapshot, r: SmartReply) {
        val at = r.remindAt
        if (at != null) remindedFor = c.id  // the reply's own time wins over the parsed one
        declineWithMessage(c, r.text)
        at ?: return
        viewModelScope.launch {
            reminders.remindToCallBack(c.number, c.displayName, c.lookupKey, (at - System.currentTimeMillis()).coerceAtLeast(60_000), note = r.text)
        }
    }

    fun media(lookupKey: String): kotlinx.coroutines.flow.Flow<com.gitdailer.data.local.CallerMedia?> = callerMedia.observe(lookupKey)

    val state: StateFlow<InCallUiState> = controller.state.map { InCallUiState(it, InCallControls.from(it)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, InCallUiState(controller.state.value, InCallControls.from(controller.state.value)))

    val responses = quickResponses.responses.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            quickResponses.ensureDefaults(
                listOf(R.string.default_reply_1, R.string.default_reply_2, R.string.default_reply_3, R.string.default_reply_4,
                    R.string.default_reply_5, R.string.default_reply_6).map(context::getString),
                previousDefaults = LEGACY_DEFAULTS,
            )
        }
    }

    fun title(c: CallSnapshot): String = when {
        c.isConference -> context.getString(R.string.conference)
        c.isVoicemail -> context.getString(R.string.voicemail)
        c.displayName != null -> c.displayName.orEmpty()
        c.networkName != null && !c.isHidden -> c.networkName.orEmpty()
        c.isEmergency -> context.getString(R.string.emergency_call)
        c.isHidden -> context.getString(R.string.private_number)
        else -> format(c.number)
    }

    fun format(n: String) = numbers.format(n, sims.regionIso(null))

    fun remind(c: CallSnapshot, inMillis: Long) {
        viewModelScope.launch { reminders.remindToCallBack(c.number, c.displayName, c.lookupKey, inMillis) }
        controller.reject(c.id)
    }
}

/** What the calling screen adds in 1.3: the scam warning and the "why" card. */
data class SmartCard(
    val warning: com.gitdailer.domain.protection.ScamWarning?,
    val why: com.gitdailer.core.common.CallerContext?,
    val promiseDueAt: Long?,
    val promiseNote: String?,
    val familyName: String?,
    val familyNumber: String?,
) {
    val isEmpty: Boolean get() = warning == null && why == null && promiseDueAt == null
}

/** The first release's English defaults; replaced by the new set only if the user never edited them. */
private val LEGACY_DEFAULTS = listOf("Can't talk now. What's up?", "I'll call you right back.", "I'll call you later.", "Can't talk now. Call me later?")
