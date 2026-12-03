package com.gitdailer.phone

import android.content.Intent
import android.telephony.PhoneNumberUtils

/** What an incoming launch intent asks for. Pure apart from reading the Intent, so it is unit-tested. */
sealed interface LaunchRequest {
    data class Dial(val number: String?) : LaunchRequest
    data object ShowRecents : LaunchRequest
    data object None : LaunchRequest
}

object LaunchIntentParser {
    fun parse(intent: Intent?): LaunchRequest {
        intent ?: return LaunchRequest.None
        return when (intent.action) {
            Intent.ACTION_DIAL, Intent.ACTION_VIEW -> when {
                intent.type == "vnd.android.cursor.dir/calls" -> LaunchRequest.ShowRecents
                intent.data?.scheme == "tel" -> LaunchRequest.Dial(sanitize(intent.data?.schemeSpecificPart))
                intent.action == Intent.ACTION_DIAL -> LaunchRequest.Dial(null)
                else -> LaunchRequest.None
            }
            Intent.ACTION_CALL_BUTTON -> LaunchRequest.Dial(null)
            MainActivity.ACTION_SHOW_RECENTS -> LaunchRequest.ShowRecents
            else -> LaunchRequest.None
        }
    }

    /** Keeps dialable characters only (digits, + * # , ;) and caps length — tel: URIs come from any app. */
    fun sanitize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val kept = raw.filter { PhoneNumberUtils.isReallyDialable(it) || it == ',' || it == ';' }.take(64)
        return kept.ifEmpty { null }
    }
}
