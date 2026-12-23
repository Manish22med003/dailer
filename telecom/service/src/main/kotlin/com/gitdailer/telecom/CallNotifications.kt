package com.gitdailer.telecom

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.model.ReasonCode
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.sim.SimRepository
import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.CallsState
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Builds call notifications (CallStyle via NotificationCompat, which backports below API 31). */
@Singleton
class CallNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
    private val intents: CallUiIntents,
    private val numbers: PhoneNumbers,
    private val sims: SimRepository,
) {
    private val nm = NotificationManagerCompat.from(context)
    private val photoCache = ConcurrentHashMap<String, Bitmap>()

    fun ensureChannels() {
        val m = context.getSystemService(NotificationManager::class.java) ?: return
        m.createNotificationChannels(listOf(
            NotificationChannel(CH_INCOMING, context.getString(R.string.channel_incoming), NotificationManager.IMPORTANCE_HIGH).apply {
                description = context.getString(R.string.channel_incoming_desc)
                setSound(null, null) // Telecom plays the ringtone.
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel(CH_ONGOING, context.getString(R.string.channel_ongoing), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_ongoing_desc)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel(CH_MISSED, context.getString(R.string.channel_missed), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_missed_desc)
            },
            NotificationChannel(CH_AFTER_CALL, context.getString(R.string.channel_after_call), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.channel_after_call_desc)
            },
            NotificationChannel(CH_REMINDERS, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_reminders_desc)
            },
        ))
    }

    fun canUseFullScreenIntent(): Boolean =
        Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true

    /**
     * True when the incoming-call notification can bring up the call screen by itself. False when full-screen intents are not
     * allowed, or the user blocked the app's notifications or the incoming-calls channel: then the service opens the screen.
     */
    fun canShowIncomingCall(): Boolean {
        if (!canUseFullScreenIntent()) return false
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!nm.areNotificationsEnabled()) return false
        val channel = nm.getNotificationChannel(CH_INCOMING) ?: return true
        return channel.importance >= NotificationManager.IMPORTANCE_HIGH
    }

    /** Notification for the current primary call, or null when there is none. */
    fun buildCallNotification(state: CallsState, privateOnLockScreen: Boolean, useCallStyle: Boolean = true): Notification? {
        val call = state.primary ?: return null
        val incoming = call.state.isIncomingRinging
        val title = titleFor(call)
        val person = Person.Builder().setName(title).setImportant(call.lookupKey != null).apply {
            photo(call)?.let { setIcon(IconCompat.createWithBitmap(it)) }
        }.build()
        val content = PendingIntent.getActivity(context, 0, intents.inCallScreen(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PI_FLAGS)
        val b = NotificationCompat.Builder(context, if (incoming) CH_INCOMING else CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(title)
            .setContentText(statusText(call, state))
            .setContentIntent(content)
            .setOngoing(true)
            .setOnlyAlertOnce(!incoming)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(if (incoming) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(if (privateOnLockScreen) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setColorized(false)
        if (privateOnLockScreen) {
            b.setPublicVersion(NotificationCompat.Builder(context, if (incoming) CH_INCOMING else CH_ONGOING)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(context.getString(if (incoming) R.string.call_incoming else R.string.call_active))
                .build())
        }
        if (!incoming) call.connectedAtMillis?.takeIf { call.state == CallState.ACTIVE }?.let { b.setWhen(it).setUsesChronometer(true).setShowWhen(true) }

        val answer = action(ACTION_ANSWER, call.id)
        val decline = action(ACTION_DECLINE, call.id)
        val hangup = action(ACTION_HANG_UP, call.id)
        if (incoming) {
            b.setFullScreenIntent(content, true)
        }
        if (useCallStyle) {
            b.setStyle(if (incoming) NotificationCompat.CallStyle.forIncomingCall(person, decline, answer)
            else NotificationCompat.CallStyle.forOngoingCall(person, hangup))
        } else {
            b.addPerson(person)
            if (incoming) {
                b.addAction(R.drawable.ic_stat_call_end, context.getString(R.string.action_decline), decline)
                b.addAction(R.drawable.ic_stat_call, context.getString(R.string.action_answer), answer)
            } else {
                b.addAction(R.drawable.ic_stat_call_end, context.getString(R.string.action_hang_up), hangup)
            }
        }
        // Reply with a message: preset texts as RemoteInput choices, so a paired watch shows them as quick replies.
        if (incoming) b.addAction(replyAction(call.id))
        return b.build()
    }

    private fun replyAction(callId: String): NotificationCompat.Action {
        val i = Intent(context, CallActionReceiver::class.java).setAction(ACTION_REPLY).putExtra(EXTRA_CALL_ID, callId)
        val pi = PendingIntent.getBroadcast(context, (ACTION_REPLY + callId).hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        val input = androidx.core.app.RemoteInput.Builder(KEY_REPLY)
            .setLabel(context.getString(R.string.action_reply))
            .setChoices(context.resources.getStringArray(R.array.watch_quick_replies))
            .setAllowFreeFormInput(true)
            .build()
        return NotificationCompat.Action.Builder(R.drawable.ic_stat_call_end, context.getString(R.string.action_reply), pi)
            .addRemoteInput(input)
            .setAllowGeneratedReplies(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .build()
    }

    fun titleFor(c: CallSnapshot): String = when {
        c.isConference -> context.getString(R.string.call_conference)
        c.isVoicemail -> context.getString(R.string.call_voicemail)
        c.isEmergency && c.displayName == null -> context.getString(R.string.call_emergency)
        else -> c.displayName ?: c.networkName ?: if (c.isHidden) context.getString(R.string.call_private) else numbers.format(c.number, sims.regionIso(c.simKey))
    }

    private fun statusText(c: CallSnapshot, s: CallsState): String {
        val base = when (c.state) {
            CallState.RINGING, CallState.SIMULATED_RINGING -> c.simLabel?.let { context.getString(R.string.call_incoming_via, it) }
                ?: context.getString(R.string.call_incoming)
            CallState.DIALING, CallState.SELECT_PHONE_ACCOUNT, CallState.NEW -> context.getString(R.string.call_dialing)
            CallState.CONNECTING, CallState.PULLING_CALL -> context.getString(R.string.call_connecting)
            CallState.HOLDING -> context.getString(R.string.call_on_hold)
            CallState.DISCONNECTING -> context.getString(R.string.call_ending)
            CallState.DISCONNECTED -> context.getString(R.string.call_ended)
            else -> context.getString(R.string.call_active)
        }
        val reason = c.protectionReasons.firstOrNull()?.code?.let(::reasonLabel)
        val prefix = when {
            c.protection == RuleAction.SILENCE && reason != null -> context.getString(R.string.protection_silenced, reason) + " · "
            c.protection == RuleAction.WARN && reason != null -> context.getString(R.string.protection_warning, reason) + " · "
            else -> ""
        }
        val held = s.secondary?.takeIf { it.state == CallState.HOLDING }?.let { " · " + titleFor(it) + " " + context.getString(R.string.call_on_hold).lowercase() }.orEmpty()
        return prefix + base + held
    }

    /** Short, non-alarming reason labels. Full explanations live in the app. */
    fun reasonLabel(code: ReasonCode): String = context.getString(
        when (code) {
            ReasonCode.HIDDEN_NUMBER -> R.string.reason_hidden
            ReasonCode.UNKNOWN_NUMBER -> R.string.reason_unknown
            ReasonCode.NETWORK_VERIFICATION_FAILED -> R.string.reason_unverified
            ReasonCode.REPEATED_SHORT_CALLS -> R.string.reason_repeated
            ReasonCode.FIRST_TIME_CALLER -> R.string.reason_first_time
            ReasonCode.LIKELY_SPAM -> R.string.reason_likely_spam
            ReasonCode.QUIET_HOURS -> R.string.reason_quiet_hours
            ReasonCode.REPEAT_CALL_BREAKTHROUGH -> R.string.reason_repeat_call
            ReasonCode.REPORTED_BY_YOU -> R.string.reason_reported
            ReasonCode.SYSTEM_BLOCKED -> R.string.reason_blocked
            else -> R.string.reason_rule
        },
    )

    private fun photo(c: CallSnapshot): Bitmap? {
        val uri = c.photoUri ?: return null
        photoCache[uri]?.let { return it }
        return runCatching {
            val src = ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))
            ImageDecoder.decodeBitmap(src) { d, info, _ ->
                val s = info.size
                val scale = 256f / maxOf(s.width, s.height).coerceAtLeast(1)
                if (scale < 1f) d.setTargetSize((s.width * scale).toInt().coerceAtLeast(1), (s.height * scale).toInt().coerceAtLeast(1))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.onFailure { AppLog.w("caller photo unavailable") }.getOrNull()?.also { photoCache[uri] = it }
    }

    private fun action(action: String, callId: String): PendingIntent {
        val i = Intent(context, CallActionReceiver::class.java).setAction(action).putExtra(EXTRA_CALL_ID, callId)
        return PendingIntent.getBroadcast(context, (action + callId).hashCode(), i, PI_FLAGS)
    }

    // ---------- missed calls ----------
    fun showMissed(count: Int, number: String?, name: String?) {
        if (count <= 0) { cancelMissed(); return }
        val open = PendingIntent.getActivity(context, 1, intents.recents(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PI_FLAGS)
        val clear = PendingIntent.getBroadcast(context, 2, Intent(context, CallActionReceiver::class.java).setAction(ACTION_MISSED_DISMISSED), PI_FLAGS)
        val region = sims.regionIso(null)
        val who = name ?: number?.takeIf { it.isNotBlank() }?.let { numbers.format(it, region) } ?: context.getString(R.string.call_private)
        val b = NotificationCompat.Builder(context, CH_MISSED)
            .setSmallIcon(R.drawable.ic_stat_missed)
            .setContentTitle(if (count == 1) context.getString(R.string.missed_call) else context.resources.getQuantityString(R.plurals.missed_calls, count, count))
            .setContentText(who)
            .setContentIntent(open)
            .setDeleteIntent(clear)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setNumber(count)
        if (count == 1 && !number.isNullOrBlank()) {
            val callBack = PendingIntent.getBroadcast(context, 3,
                Intent(context, CallActionReceiver::class.java).setAction(ACTION_CALL_BACK).putExtra(EXTRA_NUMBER, number), PI_FLAGS)
            val sms = PendingIntent.getActivity(context, 4,
                Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PI_FLAGS)
            b.addAction(R.drawable.ic_stat_call, context.getString(R.string.action_call_back), callBack)
            b.addAction(R.drawable.ic_stat_call, context.getString(R.string.action_message), sms)
        }
        notifySafely(ID_MISSED, b.build())
    }

    fun cancelMissed() = nm.cancel(ID_MISSED)

    /** Quiet, self-expiring prompt to note down what was agreed on a call that just ended. */
    fun showAfterCall(number: String, name: String, lookupKey: String, endedAt: Long) {
        val open = intents.postCallNote(context, number, name, lookupKey, endedAt, voice = false) ?: return
        val voice = intents.postCallNote(context, number, name, lookupKey, endedAt, voice = true) ?: return
        val b = NotificationCompat.Builder(context, CH_AFTER_CALL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(context.getString(R.string.after_call_title, name))
            .setContentText(context.getString(R.string.after_call_text))
            .setContentIntent(PendingIntent.getActivity(context, 5, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PI_FLAGS))
            .addAction(R.drawable.ic_stat_call, context.getString(R.string.after_call_voice),
                PendingIntent.getActivity(context, 6, voice.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PI_FLAGS))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(AFTER_CALL_TIMEOUT_MS)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        notifySafely(ID_AFTER_CALL, b.build())
    }

    fun notifySafely(id: Int, n: Notification) {
        try { nm.notify(id, n) } catch (e: SecurityException) { AppLog.w("notification permission missing") } catch (e: Exception) { AppLog.e("notify failed", e) }
    }

    fun cancel(id: Int) = nm.cancel(id)

    companion object {
        const val CH_INCOMING = "incoming_calls_v1"
        const val CH_ONGOING = "ongoing_calls_v1"
        const val CH_MISSED = "missed_calls_v1"
        const val CH_REMINDERS = "reminders_v1"
        const val CH_AFTER_CALL = "after_call_v1"
        const val ID_AFTER_CALL = 1003
        const val ID_CALL = 1001
        const val ID_MISSED = 1002
        const val AFTER_CALL_TIMEOUT_MS = 15 * 60_000L
        const val ACTION_ANSWER = "com.gitdailer.telecom.ANSWER"
        const val ACTION_DECLINE = "com.gitdailer.telecom.DECLINE"
        const val ACTION_REPLY = "com.gitdailer.telecom.REPLY"
        const val KEY_REPLY = "reply_text"
        const val ACTION_HANG_UP = "com.gitdailer.telecom.HANG_UP"
        const val ACTION_CALL_BACK = "com.gitdailer.telecom.CALL_BACK"
        const val ACTION_MISSED_DISMISSED = "com.gitdailer.telecom.MISSED_DISMISSED"
        const val EXTRA_CALL_ID = "call_id"
        const val EXTRA_NUMBER = "number"
        private const val PI_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    }
}
