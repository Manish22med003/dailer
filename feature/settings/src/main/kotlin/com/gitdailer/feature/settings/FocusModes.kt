package com.gitdailer.feature.settings

import com.gitdailer.core.model.ProtectionSettings

/**
 * One-tap focus modes over call protection. Contacts always ring, and so does anyone who calls twice
 * within 3 minutes. Pure, so it is tested.
 *  - Everyone: every call rings.
 *  - Focus: all day, only contacts ring; unknown and hidden numbers are silenced (still logged).
 *  - Sleep: during your quiet hours only contacts ring; daytime is normal.
 */
internal enum class FocusMode {
    EVERYONE, FOCUS, SLEEP;

    fun applyTo(p: ProtectionSettings): ProtectionSettings = when (this) {
        EVERYONE -> p.copy(enabled = true, silenceHidden = false, silenceUnknown = false, quietHoursEnabled = false)
        FOCUS -> p.copy(enabled = true, silenceHidden = true, silenceUnknown = true, quietHoursEnabled = false, repeatCallersRing = true)
        SLEEP -> p.copy(enabled = true, silenceHidden = false, silenceUnknown = false, quietHoursEnabled = true, repeatCallersRing = true)
    }

    companion object {
        /** The mode the settings match, or null when they've been customised. */
        fun of(p: ProtectionSettings): FocusMode? = entries.firstOrNull { it.applyTo(p) == p }
    }
}
