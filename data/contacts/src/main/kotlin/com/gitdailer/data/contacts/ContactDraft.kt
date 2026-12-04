package com.gitdailer.data.contacts

import com.gitdailer.core.model.ContactAccount

/** Editable representation of a contact for create / update. */
data class ContactDraft(
    val contactId: Long? = null,
    val rawContactId: Long? = null,
    val account: ContactAccount? = null,
    val givenName: String = "",
    val middleName: String = "",
    val familyName: String = "",
    val prefix: String = "",
    val suffix: String = "",
    val nickname: String = "",
    val company: String = "",
    val jobTitle: String = "",
    val phones: List<DraftField> = listOf(DraftField(type = 2)),
    val emails: List<DraftField> = emptyList(),
    val addresses: List<DraftField> = emptyList(),
    val websites: List<String> = emptyList(),
    val birthday: String = "",
    /** "yyyy-MM-dd" or "--MM-dd", like [birthday]. */
    val anniversary: String = "",
    val note: String = "",
    val photo: ByteArray? = null,
    val removePhoto: Boolean = false,
    val starred: Boolean = false,
    /** Ringtone URI string; null = default ringtone. */
    val ringtone: String? = null,
    val sendToVoicemail: Boolean = false,
) {
    val displayNameForValidation: String
        get() = listOf(prefix, givenName, middleName, familyName, suffix).filter { it.isNotBlank() }.joinToString(" ")
            .ifBlank { nickname.ifBlank { company } }

    val isEmpty: Boolean
        get() = displayNameForValidation.isBlank() && phones.all { it.value.isBlank() } && emails.all { it.value.isBlank() }

    override fun equals(other: Any?): Boolean = other is ContactDraft && toString() == other.toString() && photo.contentEqualsNullable(other.photo)
    override fun hashCode(): Int = toString().hashCode()
}

private fun ByteArray?.contentEqualsNullable(o: ByteArray?) = if (this == null) o == null else o != null && contentEquals(o)

/** [type] is the ContactsContract TYPE_* constant of the corresponding data kind. */
data class DraftField(val value: String = "", val type: Int = 0, val label: String? = null)
