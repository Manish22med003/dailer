package com.gitdailer.feature.memory.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.gitdailer.core.recording.RecState
import com.gitdailer.core.recording.RecordingConsentManager
import com.gitdailer.core.recording.RecordingManager
import com.gitdailer.data.memory.Source
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class RecorderViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val manager: RecordingManager,
    private val consent: RecordingConsentManager,
) : ViewModel() {
    /** Only voice notes: Android doesn't let ordinary apps record phone calls, so there is no call mode. */
    val source: Source = Source.VOICE_NOTE
    val contactKey: String? = savedState.get<String>("key")?.takeIf { it.isNotBlank() }
    val contactName: String? = savedState.get<String>("name")?.takeIf { it.isNotBlank() }
    val number: String? = savedState.get<String>("number")?.takeIf { it.isNotBlank() }

    val rec: StateFlow<RecState> = manager.state
    val consentAccepted = MutableStateFlow(consent.accepted)
    val allPartyLikely: Boolean = consent.allPartyConsentLikely()

    fun acceptConsent() { consent.accept(); consentAccepted.value = true }
    fun acknowledge() = manager.acknowledge()
}
