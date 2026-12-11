package com.gitdailer.phone

import android.content.Intent
import android.telephony.PhoneNumberUtils

/** What an incoming launch intent asks for. Pure apart from reading the Intent, so it is unit-tested. */
sealed interface LaunchRequest {
    data class Dial(val number: String?) : LaunchRequest
    data object ShowRecents : LaunchRequest
    data class AfterCallNote(val number: String, val name: String?, val lookupKey: String, val endedAt: Long, val voice: Boolean) : LaunchRequest
    data class OpenContact(val lookupKey: String) : LaunchRequest
    /** A call recording shared from the phone's recorder or a file app. */
    data class Minutes(val uri: String) : LaunchRequest
    /** Tapped an "AI took a message" notification. */
    data object AssistantMessages : LaunchRequest
    /** 1.4: tapped a scheduled-call or wish notification. */
    data object AssistantScheduled : LaunchRequest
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
            MainActivity.ACTION_OPEN_CONTACT -> intent.getStringExtra(MainActivity.EXTRA_LOOKUP_KEY)
                ?.takeIf { it.isNotBlank() && it.length <= 512 }?.let { LaunchRequest.OpenContact(it) } ?: LaunchRequest.None
            MainActivity.ACTION_AFTER_CALL_NOTE -> {
                val lookup = intent.getStringExtra(MainActivity.EXTRA_LOOKUP_KEY)?.takeIf { it.isNotBlank() && it.length <= 512 }
                val number = sanitize(intent.getStringExtra(MainActivity.EXTRA_NUMBER))
                if (lookup == null || number == null) LaunchRequest.None
                else LaunchRequest.AfterCallNote(
                    number, intent.getStringExtra(MainActivity.EXTRA_NAME)?.take(120), lookup,
                    intent.getLongExtra(MainActivity.EXTRA_ENDED_AT, System.currentTimeMillis()), intent.getBooleanExtra(MainActivity.EXTRA_VOICE, false),
                )
            }
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = (intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM) ?: intent.data)
                if (uri != null && uri.scheme == "content" && intent.type?.startsWith("audio/") == true) LaunchRequest.Minutes(uri.toString())
                else LaunchRequest.None
            }
            else -> if (intent.getBooleanExtra(com.gitdailer.feature.assistant.AssistantSyncWorker.EXTRA_OPEN_MESSAGES, false)) LaunchRequest.AssistantMessages
                else if (intent.getBooleanExtra(com.gitdailer.feature.assistant.ScheduledCallNotifications.EXTRA_OPEN_SCHEDULED, false)) LaunchRequest.AssistantScheduled
                else LaunchRequest.None
        }
    }

    /** Keeps dialable characters only (digits, + * # , ;) and caps length — tel: URIs come from any app. */
    fun sanitize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val kept = raw.filter { PhoneNumberUtils.isReallyDialable(it) || it == ',' || it == ';' }.take(64)
        return kept.ifEmpty { null }
    }
}
