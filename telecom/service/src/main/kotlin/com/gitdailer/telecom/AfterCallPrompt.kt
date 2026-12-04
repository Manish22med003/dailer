package com.gitdailer.telecom

import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.telecom.core.CallSnapshot
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** Decides whether a finished call deserves an after-call note prompt, and posts it. */
@Singleton
class AfterCallPrompt @Inject constructor(
    private val settings: SettingsRepository,
    private val notifications: CallNotifications,
) {
    suspend fun onEnded(last: CallSnapshot, endedAt: Long = System.currentTimeMillis()) {
        if (!shouldOffer(last, endedAt)) return
        if (!settings.behaviour.first().afterCallNotes) return
        notifications.showAfterCall(last.number, last.displayName ?: last.number, last.lookupKey ?: return, endedAt)
    }

    companion object {
        const val MIN_TALK_MS = 20_000L

        /** A real conversation (not a quick hello, voicemail check or emergency call) with a saved contact. */
        fun shouldOffer(c: CallSnapshot, endedAt: Long): Boolean {
            val connected = c.connectedAtMillis ?: return false
            return c.lookupKey != null && !c.isHidden && !c.isEmergency && !c.isVoicemail && !c.isConference &&
                c.number.isNotBlank() && endedAt - connected >= MIN_TALK_MS
        }
    }
}
