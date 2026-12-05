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
    settings: com.gitdailer.data.preferences.SettingsRepository,
) : ViewModel() {
    val behaviour: StateFlow<com.gitdailer.core.model.BehaviourSettings> =
        settings.behaviour.stateIn(viewModelScope, SharingStarted.Eagerly, com.gitdailer.core.model.BehaviourSettings())
    fun poster(lookupKey: String?): kotlinx.coroutines.flow.Flow<com.gitdailer.data.local.CallerPoster?> =
        lookupKey?.let(posters::observe) ?: kotlinx.coroutines.flow.flowOf(null)

    private val _smart = kotlinx.coroutines.flow.MutableStateFlow<List<SmartReply>>(emptyList())
    /** Context-aware replies for the current incoming call; empty until [loadSmartReplies] runs. */
    val smartReplies: StateFlow<List<SmartReply>> = _smart

    private val briefs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.flow.MutableStateFlow<com.gitdailer.data.calllog.stats.CallBrief?>>()

    /** Context for the person on this call (last conversation, missed tries, latest note); computed once per call. */
    fun brief(c: CallSnapshot): StateFlow<com.gitdailer.data.calllog.stats.CallBrief?> = briefs.getOrPut(c.id) {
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
        if (smartFor == c.id) return
        smartFor = c.id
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
            val ctx = com.gitdailer.data.local.replies.ReplyContext(
                now = java.time.ZonedDateTime.now(), events = calendar.around(now), recentAttempts = attempts, isContact = c.lookupKey != null,
            )
            val rules = com.gitdailer.data.local.replies.SmartReplies.suggest(ctx)
            _smart.value = rules
            // Optional extra from the on-device model. Rule replies are already showing, so nothing waits on it;
            // it is added when ready (started at ring time, so usually before the sheet is opened).
            val extra = com.gitdailer.data.local.replies.SmartReplies.cleanAi(ai.complete(com.gitdailer.data.local.replies.SmartReplies.aiPrompt(ctx, rules), timeoutMs = 15_000))
            if (extra != null && smartFor == c.id && rules.none { it.text.equals(extra, true) }) _smart.value = rules + SmartReply(extra, null, SmartReply.Kind.AI)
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
        if (ReplyRules.telecomSends(c)) { controller.reject(c.id, text); return }
        controller.reject(c.id)
        runCatching {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + android.net.Uri.encode(c.number)))
                    .putExtra("sms_body", text).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { com.gitdailer.core.common.AppLog.w("no sms app for reply", it) }
    }

    fun replyWith(c: CallSnapshot, r: SmartReply) {
        declineWithMessage(c, r.text)
        val at = r.remindAt ?: return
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

/** The first release's English defaults; replaced by the new set only if the user never edited them. */
private val LEGACY_DEFAULTS = listOf("Can't talk now. What's up?", "I'll call you right back.", "I'll call you later.", "Can't talk now. Call me later?")
