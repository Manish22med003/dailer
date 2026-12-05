package com.gitdailer.feature.memory.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.recording.InCallCapability
import com.gitdailer.core.recording.RecState
import com.gitdailer.core.recording.RecordingCapabilityDetector
import com.gitdailer.core.recording.RecordingConsentManager
import com.gitdailer.core.recording.RecordingManager
import com.gitdailer.data.memory.Source
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RecorderViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val manager: RecordingManager,
    private val consent: RecordingConsentManager,
    capability: RecordingCapabilityDetector,
) : ViewModel() {
    val source: Source = runCatching { Source.valueOf(savedState.get<String>("source") ?: "") }.getOrDefault(Source.VOICE_NOTE)
    val contactKey: String? = savedState.get<String>("key")?.takeIf { it.isNotBlank() }
    val contactName: String? = savedState.get<String>("name")?.takeIf { it.isNotBlank() }
    val number: String? = savedState.get<String>("number")?.takeIf { it.isNotBlank() }

    val rec: StateFlow<RecState> = manager.state
    val capability: StateFlow<InCallCapability> = capability.state
    val consentAccepted = MutableStateFlow(consent.accepted)
    val allPartyLikely: Boolean = consent.allPartyConsentLikely()
    /** null = checking; false = the user chose never to record this contact. */
    val allowedForContact = MutableStateFlow<Boolean?>(null)

    init { viewModelScope.launch { allowedForContact.value = consent.mayRecord(contactKey) } }

    fun acceptConsent() { consent.accept(); consentAccepted.value = true }
    fun acknowledge() = manager.acknowledge()
}
