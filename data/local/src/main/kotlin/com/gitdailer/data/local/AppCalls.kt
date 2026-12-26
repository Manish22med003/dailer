package com.gitdailer.data.local

import com.gitdailer.core.model.AppCall
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which notifications are calls. Android keeps no call log for these apps, so the only on-device signal
 * is their own call notification: its category, whether it rings full screen, and its words.
 */
object AppCallDetector {
    enum class Kind { INCOMING, MISSED, OUTGOING }

    /** Package → name shown in the app. Owner's list (1.2.1). */
    val APPS: Map<String, String> = linkedMapOf(
        "com.whatsapp" to "WhatsApp",
        "com.whatsapp.w4b" to "WhatsApp Business",
        "com.microsoft.teams" to "Microsoft Teams",
        "com.google.android.apps.tachyon" to "Google Meet",
        "org.thoughtcrime.securesms" to "Signal",
        "org.telegram.messenger" to "Telegram",
        "us.zoom.videomeetings" to "Zoom", // owner, 26 Dec 2026
    )

    private val MISSED = Regex("""missed\s+(voice\s+|video\s+|audio\s+|group\s+)?call|मिस्ड\s*कॉल|छूटी\s*हुई\s*कॉल""", RegexOption.IGNORE_CASE)
    private val INCOMING = Regex("""incoming\s+(voice\s+|video\s+|audio\s+|group\s+)?call|is\s+calling\s+you|calling\s+you|इनकमिंग""", RegexOption.IGNORE_CASE)
    /** WhatsApp/Telegram/Signal show "Calling…" then "Ringing…" while your own call connects; Teams says "Calling…". */
    private val OUTGOING = Regex("""^\s*(calling|ringing|dialing|connecting)\s*(…|\.{0,3})\s*$|outgoing\s+(voice\s+|video\s+|audio\s+)?call|कॉल\s*कर\s*रहे|आउटगोइंग""", RegexOption.IGNORE_CASE)
    private val COUNT_SUMMARY = Regex("""^\s*\d+\s+missed""", RegexOption.IGNORE_CASE)

    /**
     * [category] is Notification.category ("call", "missed_call"…); [fullScreen] whether it carries a
     * full-screen intent (incoming calls ring full screen; ongoing and outgoing ones don't).
     */
    /** Notification.CallStyle call types (Android 12+): the words may be empty, the type is not. */
    const val CALL_TYPE_INCOMING = 1
    const val CALL_TYPE_ONGOING = 2

    fun classify(
        pkg: String, category: String?, title: String?, text: String?, fullScreen: Boolean, groupSummary: Boolean,
        callType: Int = 0,
    ): Kind? {
        if (pkg !in APPS || groupSummary) return null
        val words = text.orEmpty()
        if (COUNT_SUMMARY.containsMatchIn(words)) return null // "3 missed voice calls" summaries carry no caller
        // A real call notification (category=call) is a call whatever its wording or language:
        // ringing on screen (full-screen) or CallStyle incoming = incoming; otherwise one you are making.
        if (category == CATEGORY_CALL) return when {
            MISSED.containsMatchIn(words) -> Kind.MISSED
            fullScreen || callType == CALL_TYPE_INCOMING || INCOMING.containsMatchIn(words) -> Kind.INCOMING
            else -> Kind.OUTGOING
        }
        val name = title?.trim().orEmpty()
        if (name.isEmpty() || name == APPS[pkg]) return null
        return when {
            category == "missed_call" || MISSED.containsMatchIn(words) -> Kind.MISSED
            INCOMING.containsMatchIn(words) || callType == CALL_TYPE_INCOMING -> Kind.INCOMING
            OUTGOING.containsMatchIn(words) -> Kind.OUTGOING
            else -> null
        }
    }

    /** Who to save: the title, else the CallStyle call person, else "Unknown" (never the app's own name). */
    fun callerName(pkg: String, title: String?, person: String?): String =
        listOf(title, person).map { it?.trim().orEmpty() }.firstOrNull { it.isNotEmpty() && it != APPS[pkg] }?.take(80) ?: UNKNOWN

    const val CATEGORY_CALL = "call"
    const val UNKNOWN = "Unknown"
}

/** Calls from other apps, saved from their notifications on this phone only. */
@Singleton
class AppCallsRepository @Inject constructor(private val dao: AppCallDao) {
    private val lastSeen = HashMap<String, Long>()
    fun observe(sinceMillis: Long): Flow<List<AppCall>> = dao.observeSince(sinceMillis).map { l ->
        l.map { AppCall(it.id, it.app, it.title, it.at, it.missed, it.notificationKey, it.outgoing) }
    }

    /**
     * Saves one sighting. A notification is reposted many times while it rings, so the same caller in the
     * same app within [WINDOW_MS] is one call; a missed notice after a ringing one turns that call into missed.
     */
    suspend fun record(app: String, title: String, at: Long, kind: AppCallDetector.Kind, notificationKey: String?) {
        val recent = dao.latest(app, title, at - WINDOW_MS)
        // An ongoing-call notification is reposted while you talk; while it keeps coming back it is the same call.
        val prev = synchronized(lastSeen) { lastSeen.put("$app|$title", at) }
        if (prev != null && at >= prev && at - prev <= WINDOW_MS && kind != AppCallDetector.Kind.MISSED) return
        when (kind) {
            AppCallDetector.Kind.INCOMING -> if (recent == null) dao.insert(AppCallEntity(app = app, title = title, at = at, missed = false, notificationKey = notificationKey))
            // "Calling…" then "Ringing…" is one call you made.
            AppCallDetector.Kind.OUTGOING -> if (recent == null) dao.insert(AppCallEntity(app = app, title = title, at = at, missed = false, outgoing = true, notificationKey = notificationKey))
            AppCallDetector.Kind.MISSED -> when {
                recent == null -> dao.insert(AppCallEntity(app = app, title = title, at = at, missed = true, notificationKey = notificationKey))
                !recent.missed && !recent.outgoing -> dao.markMissed(recent.id)
            }
        }
        dao.deleteOlder(at - KEEP_MS)
    }

    suspend fun deleteApp(app: String) = dao.deleteApp(app)
    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun clear() = dao.clear()

    companion object {
        const val WINDOW_MS = 3 * 60_000L
        const val KEEP_MS = 90L * 86_400_000L
    }
}
