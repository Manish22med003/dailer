package com.gitdailer.core.model

/** A phone number row of a contact (ContactsContract.CommonDataKinds.Phone). */
data class ContactPhone(
    val dataId: Long,
    val number: String,
    val normalizedNumber: String?,
    /** ContactsContract Phone.TYPE_* value. */
    val type: Int,
    /** Custom label when [type] is TYPE_CUSTOM. */
    val label: String?,
    val isPrimary: Boolean,
)

/** Lightweight contact used in lists, search and caller identification. */
data class ContactSummary(
    val id: Long,
    val lookupKey: String,
    val displayName: String,
    val photoUri: String?,
    val thumbnailUri: String?,
    val starred: Boolean,
    val phones: List<ContactPhone>,
    val sortKey: String = displayName,
    /** Address-book index label provided by the platform (locale-aware, e.g. "A", "#"). */
    val indexLabel: String? = null,
    val timesContacted: Int = 0,
    val lastTimeContacted: Long = 0,
    /** From the work profile (read-only, opened through the system; lookupKey isn't usable with personal URIs). */
    val isWork: Boolean = false,
) {
    val primaryPhone: ContactPhone? get() = phones.firstOrNull { it.isPrimary } ?: phones.firstOrNull()
    val initials: String get() = Initials.of(displayName)
}

data class LabeledValue(
    val value: String,
    val type: Int,
    val label: String?,
)

data class ContactOrganization(val company: String?, val title: String?, val department: String?) {
    val isEmpty: Boolean get() = company.isNullOrBlank() && title.isNullOrBlank() && department.isNullOrBlank()
}

data class ContactEvent(
    /** ContactsContract Event.TYPE_* (birthday, anniversary, other, custom). */
    val type: Int,
    val label: String?,
    /** Raw platform value: "yyyy-MM-dd" or "--MM-dd" (no year). */
    val startDate: String,
)

data class ContactAccount(val name: String?, val type: String?) {
    val isDeviceLocal: Boolean get() = name == null && type == null
}

/** Data row contributed by a third-party app (e.g. a messenger) that can be launched. */
data class ThirdPartyAction(
    val dataId: Long,
    val mimeType: String,
    val summary: String,
    val detail: String?,
    val packageName: String?,
) {
    enum class Kind { VOICE, VIDEO, CHAT, OTHER }

    /** What tapping it does, judged from the app's MIME type (WhatsApp, Signal, Telegram, Viber, Duo…). */
    val kind: Kind get() {
        val m = mimeType.lowercase()
        return when {
            "video" in m -> Kind.VIDEO
            "voip" in m || m.endsWith(".call") || ".call." in m || "audio" in m -> Kind.VOICE
            "profile" in m || "message" in m || "chat" in m || "sms" in m -> Kind.CHAT
            else -> Kind.OTHER
        }
    }

    val isWhatsApp: Boolean get() = packageName == "com.whatsapp" || packageName == "com.whatsapp.w4b" || "vnd.com.whatsapp" in mimeType
}

data class ContactDetail(
    val id: Long,
    val lookupKey: String,
    val displayName: String,
    val givenName: String?,
    val middleName: String?,
    val familyName: String?,
    val namePrefix: String?,
    val nameSuffix: String?,
    val nickname: String?,
    val photoUri: String?,
    val thumbnailUri: String?,
    val starred: Boolean,
    val phones: List<ContactPhone>,
    val emails: List<LabeledValue>,
    val addresses: List<LabeledValue>,
    val websites: List<String>,
    val events: List<ContactEvent>,
    val relations: List<LabeledValue>,
    val organization: ContactOrganization?,
    val note: String?,
    val accounts: List<ContactAccount>,
    val rawContactIds: List<Long>,
    val customRingtone: String?,
    val sendToVoicemail: Boolean,
    val thirdPartyActions: List<ThirdPartyAction>,
    val isReadOnly: Boolean,
) {
    val initials: String get() = Initials.of(displayName)
}

object Initials {
    /** Up to two initials from the first and last word; falls back to the first character. */
    fun of(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { w -> w.firstOrNull()?.isLetterOrDigit() == true }
        if (words.isEmpty()) return name.trim().take(1).uppercase()
        val first = words.first().first()
        if (!first.isLetter()) return first.toString()
        val last = words.drop(1).lastOrNull()?.firstOrNull()?.takeIf { it.isLetter() }
        return buildString {
            append(first.uppercaseChar())
            if (last != null) append(last.uppercaseChar())
        }
    }
}
