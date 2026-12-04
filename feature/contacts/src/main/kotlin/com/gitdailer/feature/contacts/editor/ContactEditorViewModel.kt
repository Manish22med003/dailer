package com.gitdailer.feature.contacts.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.RingtoneManager
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.core.model.ContactAccount
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.contacts.ContactDraft
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.contacts.DraftField
import com.gitdailer.data.sim.SimRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject

/** An existing contact that looks like the one being typed. */
data class DuplicateMatch(val contact: ContactSummary, val byPhone: String?)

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
    val duplicates: List<DuplicateMatch> = emptyList(),
    val ringtoneTitle: String? = null,
    val region: String = "",
) {
    val dirty: Boolean get() = draft != (original ?: ContactDraft())
    val hasPhoto: Boolean get() = photoPreview != null || existingPhotoUri != null
}

enum class EditorError { EMPTY, BIRTHDAY, SAVE_FAILED }

@OptIn(FlowPreview::class)
@HiltViewModel
class ContactEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val contacts: ContactsRepository,
    private val numbers: PhoneNumbers,
    private val sims: SimRepository,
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
            _state.value = EditorUiState(
                loading = false, isNew = existing == null, draft = base, original = base, accounts = accounts,
                ringtoneTitle = ringtoneTitle(base.ringtone), region = runCatching { sims.regionIso(null) }.getOrDefault(""),
            )
            photo?.let { flow -> launch { flow.collect { d -> _state.update { it.copy(existingPhotoUri = d?.photoUri ?: d?.thumbnailUri) } } } }
        }
        // Duplicate check: re-run when the name or numbers change, after typing pauses.
        viewModelScope.launch {
            _state.map { it.draft.displayNameForValidation.trim() to it.draft.phones.map { p -> p.value.trim() } }
                .distinctUntilChanged().debounce(350).collect { (name, phones) -> findDuplicates(name, phones) }
        }
    }

    private suspend fun findDuplicates(name: String, phones: List<String>) {
        val self = _state.value.draft.contactId
        val found = LinkedHashMap<Long, DuplicateMatch>()
        phones.filter { it.count(Char::isDigit) >= 6 }.forEach { p ->
            runCatching { contacts.lookupNumber(p) }.getOrNull()?.takeUnless { it.isWork }?.let { c -> if (c.id != self) found.putIfAbsent(c.id, DuplicateMatch(c, p)) }
        }
        if (name.length >= 2) {
            val all = runCatching { contacts.contacts.first() }.getOrDefault(emptyList())
            all.filter { it.id != self && it.displayName.equals(name, ignoreCase = true) }.forEach { c -> found.putIfAbsent(c.id, DuplicateMatch(c, null)) }
        }
        _state.update { it.copy(duplicates = found.values.take(3)) }
    }

    fun update(transform: (ContactDraft) -> ContactDraft) = _state.update { it.copy(draft = transform(it.draft), error = null) }

    /** Country / line-type hint shown under a phone field, e.g. "India". */
    fun phoneHint(number: String): String? {
        if (number.count(Char::isDigit) < 6) return null
        val region = _state.value.region
        return numbers.describeLocation(number, region)
    }

    fun setPhoto(uri: Uri) = viewModelScope.launch {
        val result = withContext(io) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                    val max = maxOf(info.size.width, info.size.height).coerceAtLeast(1)
                    val scale = 720f / max
                    if (scale < 1f) d.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }.let { it to it.jpeg() }
            }.getOrNull()
        }
        result?.let { (bmp, bytes) -> applyPhoto(bmp, bytes) }
    }

    /** Photo from the camera app (thumbnail-size preview returned by ACTION_IMAGE_CAPTURE). */
    fun setPhoto(bitmap: Bitmap) = viewModelScope.launch {
        val bytes = withContext(io) { bitmap.jpeg() }
        applyPhoto(bitmap, bytes)
    }

    private fun applyPhoto(bmp: Bitmap, bytes: ByteArray) =
        _state.update { it.copy(photoPreview = bmp, draft = it.draft.copy(photo = bytes, removePhoto = false)) }

    private fun Bitmap.jpeg(): ByteArray = ByteArrayOutputStream().use { out -> compress(Bitmap.CompressFormat.JPEG, 88, out); out.toByteArray() }

    fun removePhoto() = _state.update { it.copy(photoPreview = null, existingPhotoUri = null, draft = it.draft.copy(photo = null, removePhoto = true)) }

    fun setRingtone(uri: Uri?) {
        val value = uri?.toString()
        _state.update { it.copy(draft = it.draft.copy(ringtone = value), ringtoneTitle = ringtoneTitle(value)) }
    }

    private fun ringtoneTitle(uri: String?): String? = uri?.let {
        runCatching { RingtoneManager.getRingtone(context, Uri.parse(it))?.getTitle(context) }.getOrNull()
    }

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

    /**
     * Adds what was typed (numbers, emails, missing fields) to [match] instead of creating a second
     * contact, then reports the existing contact's lookup key.
     */
    fun mergeInto(match: DuplicateMatch, done: (String) -> Unit) {
        val typed = _state.value.draft
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val target = contacts.draftFor(match.contact.lookupKey)
            val merged = target?.let { EditorMerge.merge(it, typed, _state.value.region, numbers) }
            val id = merged?.let { contacts.save(it) }
            _state.update { it.copy(saving = false, error = if (id == null) EditorError.SAVE_FAILED else null) }
            if (id != null) done(match.contact.lookupKey)
        }
    }
}

object EditorMerge {
    /** Union of [target] and [typed]: target's values win, new numbers/emails/websites are appended. */
    fun merge(target: ContactDraft, typed: ContactDraft, region: String, numbers: PhoneNumbers): ContactDraft {
        val phones = target.phones.filter { it.value.isNotBlank() } +
            typed.phones.filter { p -> p.value.isNotBlank() && target.phones.none { numbers.isSameNumber(it.value, p.value, region) } }
        val emails = target.emails + typed.emails.filter { e -> e.value.isNotBlank() && target.emails.none { it.value.equals(e.value.trim(), true) } }
        fun pick(a: String, b: String) = a.ifBlank { b }
        return target.copy(
            givenName = pick(target.givenName, typed.givenName), familyName = pick(target.familyName, typed.familyName),
            company = pick(target.company, typed.company), jobTitle = pick(target.jobTitle, typed.jobTitle),
            phones = phones.ifEmpty { target.phones }, emails = emails,
            addresses = target.addresses + typed.addresses.filter { a -> a.value.isNotBlank() && target.addresses.none { it.value == a.value } },
            websites = (target.websites + typed.websites.filter { it.isNotBlank() }).distinct(),
            birthday = pick(target.birthday, typed.birthday), anniversary = pick(target.anniversary, typed.anniversary),
            note = listOf(target.note, typed.note).filter { it.isNotBlank() }.distinct().joinToString("\n"),
            photo = target.photo ?: typed.photo,
            starred = target.starred || typed.starred,
        )
    }
}

object EditorValidation {
    private val FULL = Regex("""\d{4}-\d{2}-\d{2}""")
    private val NO_YEAR = Regex("""--\d{2}-\d{2}""")

    fun validate(d: ContactDraft): EditorError? = when {
        d.isEmpty -> EditorError.EMPTY
        d.birthday.isNotBlank() && !isValidBirthday(d.birthday.trim()) -> EditorError.BIRTHDAY
        d.anniversary.isNotBlank() && !isValidBirthday(d.anniversary.trim()) -> EditorError.BIRTHDAY
        else -> null
    }

    fun isValidBirthday(s: String): Boolean = when {
        FULL.matches(s) -> runCatching { java.time.LocalDate.parse(s) }.isSuccess
        NO_YEAR.matches(s) -> runCatching { java.time.MonthDay.parse(s) }.isSuccess
        else -> false
    }
}
