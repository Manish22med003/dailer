package com.gitdailer.feature.incall

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.local.QuickResponsesRepository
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
) : ViewModel() {
    fun media(lookupKey: String): kotlinx.coroutines.flow.Flow<com.gitdailer.data.local.CallerMedia?> = callerMedia.observe(lookupKey)

    val state: StateFlow<InCallUiState> = controller.state.map { InCallUiState(it, InCallControls.from(it)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, InCallUiState(controller.state.value, InCallControls.from(controller.state.value)))

    val responses = quickResponses.responses.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            quickResponses.ensureDefaults(listOf(
                context.getString(R.string.default_reply_1), context.getString(R.string.default_reply_2),
                context.getString(R.string.default_reply_3), context.getString(R.string.default_reply_4),
            ))
        }
    }

    fun title(c: CallSnapshot): String = when {
        c.isConference -> context.getString(R.string.conference)
        c.isVoicemail -> context.getString(R.string.voicemail)
        c.displayName != null -> c.displayName.orEmpty()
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
