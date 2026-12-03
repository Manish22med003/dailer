package com.gitdailer.feature.contacts.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.core.model.ContactAccount
import com.gitdailer.data.contacts.ContactDraft
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.contacts.DraftField
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject

data class EditorUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val draft: ContactDraft = ContactDraft(),
    val original: ContactDraft? = null,
    val accounts: List<ContactAccount> = emptyList(),
    val photoPreview: Bitmap? = null,
    val existingPhotoUri: String? = null,
    val error: EditorError? = null,
    val saving: Boolean = false,
) {
    val dirty: Boolean get() = draft != (original ?: ContactDraft())
}

enum class EditorError { EMPTY, BIRTHDAY, SAVE_FAILED }

@HiltViewModel
class ContactEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val contacts: ContactsRepository,
) : ViewModel() {
    private val lookupKey: String? = savedState.get<String>("lookupKey")?.takeIf { it.isNotBlank() }
    private val prefillNumber: String? = savedState.get<String>("number")?.takeIf { it.isNotBlank() }
    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val accounts = runCatching { contacts.writableAccounts() }.getOrDefault(listOf(ContactAccount(null, null)))
            val existing = lookupKey?.let { contacts.draftFor(it) }
            val photo = lookupKey?.let { runCatching { contacts.contact(it) }.getOrNull() }
            val base = existing ?: ContactDraft(
                account = accounts.firstOrNull { !it.isDeviceLocal } ?: accounts.firstOrNull(),
                phones = listOf(DraftField(prefillNumber.orEmpty(), android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)),
            )
            _state.value = EditorUiState(loading = false, isNew = existing == null, draft = base, original = base, accounts = accounts)
            photo?.let { flow -> launch { flow.collect { d -> _state.update { it.copy(existingPhotoUri = d?.photoUri ?: d?.thumbnailUri) } } } }
        }
    }

    fun update(transform: (ContactDraft) -> ContactDraft) = _state.update { it.copy(draft = transform(it.draft), error = null) }

    fun setPhoto(uri: Uri) = viewModelScope.launch {
        val result = withContext(io) {
            runCatching {
                val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                    val max = maxOf(info.size.width, info.size.height).coerceAtLeast(1)
                    val scale = 720f / max
                    if (scale < 1f) d.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                val bytes = ByteArrayOutputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 88, out); out.toByteArray() }
                bmp to bytes
            }.getOrNull()
        }
        result?.let { (bmp, bytes) -> _state.update { it.copy(photoPreview = bmp, draft = it.draft.copy(photo = bytes, removePhoto = false)) } }
    }

    fun removePhoto() = _state.update { it.copy(photoPreview = null, existingPhotoUri = null, draft = it.draft.copy(photo = null, removePhoto = true)) }

    fun save(done: (Long?) -> Unit) {
        val d = _state.value.draft
        val error = EditorValidation.validate(d)
        if (error != null) { _state.update { it.copy(error = error) }; return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val id = contacts.save(d)
            _state.update { it.copy(saving = false, error = if (id == null) EditorError.SAVE_FAILED else null) }
            if (id != null) done(id)
        }
    }
}

object EditorValidation {
    private val FULL = Regex("""\d{4}-\d{2}-\d{2}""")
    private val NO_YEAR = Regex("""--\d{2}-\d{2}""")

    fun validate(d: ContactDraft): EditorError? = when {
        d.isEmpty -> EditorError.EMPTY
        d.birthday.isNotBlank() && !isValidBirthday(d.birthday.trim()) -> EditorError.BIRTHDAY
        else -> null
    }

    fun isValidBirthday(s: String): Boolean = when {
        FULL.matches(s) -> runCatching { java.time.LocalDate.parse(s) }.isSuccess
        NO_YEAR.matches(s) -> runCatching { java.time.MonthDay.parse(s) }.isSuccess
        else -> false
    }
}
