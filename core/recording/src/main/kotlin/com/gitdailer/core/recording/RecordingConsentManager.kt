package com.gitdailer.core.recording

import android.content.Context
import android.telephony.TelephonyManager
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.data.memory.MemorySettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Consent and disclosure. The user accepts a one-time explanation before the first recording; every
 * call recording shows a reminder to tell the other person; contacts can be marked "never record".
 * There is no automatic beep because Android does not let apps play audio into the call uplink, and
 * the app says so rather than pretending.
 */
@Singleton
class RecordingConsentManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: MemorySettings,
    private val repo: ConversationRepository,
) {
    val accepted: Boolean get() = settings.get().consentAccepted
    fun accept() = settings.setConsent(true)
    fun revoke() = settings.setConsent(false)

    /** Country of the network (or SIM, or locale) for the all-party-consent warning. */
    fun country(): String {
        val tm = context.getSystemService(TelephonyManager::class.java)
        return listOfNotNull(tm?.networkCountryIso, tm?.simCountryIso, Locale.getDefault().country)
            .firstOrNull { it.isNotBlank() }?.lowercase() ?: ""
    }

    /** True where some or all regions require everyone on the call to agree before recording. */
    fun allPartyConsentLikely(country: String = country()): Boolean = country in ALL_PARTY

    suspend fun mayRecord(contactKey: String?): Boolean = contactKey == null || !repo.policy(contactKey).neverRecord

    companion object {
        /** Countries where at least some regions require all-party consent (warning only; not legal advice). */
        val ALL_PARTY = setOf("us", "au", "de", "ch", "fr")
    }
}
