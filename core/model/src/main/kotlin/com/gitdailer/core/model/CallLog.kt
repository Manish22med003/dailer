package com.gitdailer.core.model

enum class CallType {
    INCOMING, OUTGOING, MISSED, REJECTED, BLOCKED, VOICEMAIL, ANSWERED_EXTERNALLY, UNKNOWN;

    val isMissedLike: Boolean get() = this == MISSED
}

enum class NumberPresentation { ALLOWED, RESTRICTED, UNKNOWN, PAYPHONE }

data class CallLogEntry(
    val id: Long,
    val number: String,
    val normalizedNumber: String?,
    val type: CallType,
    /** Epoch millis when the call started. */
    val date: Long,
    val durationSeconds: Long,
    val presentation: NumberPresentation,
    val phoneAccountComponent: String?,
    val phoneAccountId: String?,
    val cachedName: String?,
    val cachedLookupUri: String?,
    val cachedPhotoUri: String?,
    val geocodedLocation: String?,
    val countryIso: String?,
    val isNew: Boolean,
    val isRead: Boolean,
    val isVideo: Boolean,
    val isWifi: Boolean,
    val isHdAudio: Boolean,
    val voicemailUri: String?,
) {
    val simKey: String? get() = phoneAccountId?.let { SimAccount.keyOf(phoneAccountComponent, it) }
    val isPrivate: Boolean get() = presentation != NumberPresentation.ALLOWED || number.isBlank()
}

/** Consecutive related call-log entries shown as a single row (newest first). */
data class CallGroup(val entries: List<CallLogEntry>) {
    init { require(entries.isNotEmpty()) }
    val latest: CallLogEntry get() = entries.first()
    val count: Int get() = entries.size
    val id: Long get() = latest.id
    val ids: List<Long> get() = entries.map { it.id }
}
