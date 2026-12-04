package com.gitdailer.telecom.core

import com.gitdailer.core.model.Reason
import com.gitdailer.core.model.ReasonCode
import com.gitdailer.core.model.SimAccount

/**
 * SIM choice for an outgoing call. Chain: explicit choice → per-number preference →
 * per-contact preference → last SIM used with this number (if enabled) → the system default
 * outgoing account → ask. Stale preferences (SIM removed) are skipped, never used.
 */
object SimResolver {
    sealed interface Decision {
        data class Use(val account: SimAccount, val reason: Reason?) : Decision
        data class Ask(val accounts: List<SimAccount>, val suggested: SimAccount?, val reason: Reason?) : Decision
        data object NoAccount : Decision
    }

    data class Inputs(
        val accounts: List<SimAccount>,
        val explicitKey: String? = null,
        val numberPreferenceKey: String? = null,
        val contactPreferenceKey: String? = null,
        /** SIM chosen for one of the contact's groups ("Work" → SIM 2); below per-contact, above last used. */
        val groupPreferenceKey: String? = null,
        val lastUsedKey: String? = null,
        val rememberLastSim: Boolean = true,
        val systemDefaultKey: String? = null,
        /** ISO region of the dialled number, for a "same country" suggestion when asking. */
        val numberRegion: String? = null,
    )

    fun resolve(i: Inputs): Decision {
        if (i.accounts.isEmpty()) return Decision.NoAccount
        fun find(key: String?) = key?.let { k -> i.accounts.firstOrNull { it.key == k } }
        find(i.explicitKey)?.let { return Decision.Use(it, null) }
        if (i.accounts.size == 1) return Decision.Use(i.accounts.single(), null)
        find(i.numberPreferenceKey)?.let { return Decision.Use(it, null) }
        find(i.contactPreferenceKey)?.let { return Decision.Use(it, null) }
        find(i.groupPreferenceKey)?.let { return Decision.Use(it, null) }
        if (i.rememberLastSim) find(i.lastUsedKey)?.let { return Decision.Use(it, Reason(ReasonCode.LAST_USED_SIM)) }
        find(i.systemDefaultKey)?.let { return Decision.Use(it, null) }
        val sameCountry = i.numberRegion?.let { r -> i.accounts.filter { it.countryIso.equals(r, ignoreCase = true) } }.orEmpty()
        return if (sameCountry.size == 1) {
            Decision.Ask(i.accounts, sameCountry.single(), Reason(ReasonCode.SAME_COUNTRY_SIM, i.numberRegion))
        } else {
            val last = find(i.lastUsedKey)
            Decision.Ask(i.accounts, last, last?.let { Reason(ReasonCode.LAST_USED_SIM) })
        }
    }
}
