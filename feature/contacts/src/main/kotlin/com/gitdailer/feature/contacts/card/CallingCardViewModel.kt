package com.gitdailer.feature.contacts.card

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.model.ContactDetail
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.CallerMedia
import com.gitdailer.data.local.CallerMediaRepository
import com.gitdailer.data.local.CallerMediaResult
import com.gitdailer.data.local.CallerPoster
import com.gitdailer.data.local.CallerPosterRepository
import com.gitdailer.data.local.PosterFont
import com.gitdailer.data.preferences.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CallingCardViewModel @Inject constructor(
    saved: SavedStateHandle,
    contacts: ContactsRepository,
    private val media: CallerMediaRepository,
    private val posters: CallerPosterRepository,
    settings: SettingsRepository,
) : ViewModel() {
    val lookupKey: String = saved.get<String>("lookupKey").orEmpty()

    val contact: StateFlow<ContactDetail?> = contacts.contact(lookupKey).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val callerMedia: StateFlow<CallerMedia?> = media.observe(lookupKey).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val showNumbersByDefault: StateFlow<Boolean> = settings.behaviour.map { it.showSavedNumbers }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _draft = MutableStateFlow(CallerPoster(lookupKey))
    val draft: StateFlow<CallerPoster> = _draft.asStateFlow()

    init {
        viewModelScope.launch { posters.observe(lookupKey).first()?.let { _draft.value = it } }
    }

    fun setFont(f: PosterFont) = _draft.update { it.copy(font = f) }
    fun setFilter(f: com.gitdailer.data.local.PosterFilter) = _draft.update { it.copy(filter = f) }
    fun setColor(c: Long) = _draft.update { it.copy(color = c) }
    fun setShowNumber(show: Boolean) = _draft.update { it.copy(showNumber = show) }

    fun setMedia(uri: Uri, done: (CallerMediaResult) -> Unit) = viewModelScope.launch { done(media.set(lookupKey, uri)) }
    fun removeMedia() = viewModelScope.launch { media.remove(lookupKey) }

    fun save(done: () -> Unit) = viewModelScope.launch { posters.save(_draft.value); done() }
}
