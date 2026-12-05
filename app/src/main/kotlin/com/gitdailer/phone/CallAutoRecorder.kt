package com.gitdailer.phone

import android.content.Context
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.core.recording.CallRecordingAccess
import com.gitdailer.core.recording.RecState
import com.gitdailer.core.recording.RecordingManager
import com.gitdailer.core.recording.RecordingService
import com.gitdailer.data.memory.MemorySettings
import com.gitdailer.data.memory.Source
import com.gitdailer.telecom.CallController
import com.gitdailer.telecom.core.CallState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Personal call recording: starts recording when a call connects (if the user turned on auto-record and the
 * recording Accessibility service), and always stops a call recording when the call ends.
 */
@Singleton
class CallAutoRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val calls: CallController,
    private val recorder: RecordingManager,
    private val settings: MemorySettings,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        val guard = CoroutineExceptionHandler { _, e -> AppLog.w("call recording", e) }
        scope.launch(Dispatchers.Main.immediate + guard) {
            calls.state.map { s -> s.primary?.takeIf { s.hasCalls && it.state == CallState.ACTIVE && !it.isEmergency } }
                .distinctUntilChanged { a, b -> a?.id == b?.id }
                .collect { active ->
                    val recording = (recorder.state.value as? RecState.Recording)?.takeIf { it.source == Source.CALL_MIC }
                    if (active == null) {
                        if (recording != null) RecordingService.send(context, RecordingService.ACTION_STOP)
                        return@collect
                    }
                    val p = settings.get()
                    if (recording == null && p.autoRecordCalls && p.consentAccepted && CallRecordingAccess.isEnabled(context)) {
                        RecordingService.start(context, Source.CALL_MIC, active.lookupKey, active.displayName, active.number.takeUnless { active.isHidden })
                    }
                }
        }
    }
}
