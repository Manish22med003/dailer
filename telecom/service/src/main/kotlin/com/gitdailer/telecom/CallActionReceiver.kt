package com.gitdailer.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.core.model.PlaceCallResult
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Handles notification buttons. Not exported: only our own PendingIntents reach it. */
@AndroidEntryPoint
class CallActionReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: CallController
    @Inject lateinit var placer: CallPlacer
    @Inject lateinit var notifications: CallNotifications
    @Inject lateinit var intents: CallUiIntents
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(CallNotifications.EXTRA_CALL_ID)
        try {
            when (intent.action) {
                CallNotifications.ACTION_ANSWER -> id?.let {
                    controller.answer(it)
                    runCatching { context.startActivity(intents.inCallScreen(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                CallNotifications.ACTION_DECLINE -> id?.let { controller.reject(it) }
                CallNotifications.ACTION_REPLY -> id?.let {
                    val text = androidx.core.app.RemoteInput.getResultsFromIntent(intent)?.getCharSequence(CallNotifications.KEY_REPLY)?.toString()?.trim()?.take(160)
                    controller.reject(it, text?.takeIf { t -> t.isNotEmpty() })
                }
                CallNotifications.ACTION_HANG_UP -> id?.let { controller.end(it) }
                CallNotifications.ACTION_MISSED_DISMISSED -> clearMissed(context)
                CallNotifications.ACTION_CALL_BACK -> {
                    val number = intent.getStringExtra(CallNotifications.EXTRA_NUMBER) ?: return
                    clearMissed(context)
                    val pending = goAsync()
                    scope.launch {
                        try {
                            val r = placer.place(number)
                            // Anything needing a choice (SIM, permission) continues in the app.
                            if (r !is PlaceCallResult.Placed) {
                                runCatching { context.startActivity(intents.dial(context, number).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }
                        } finally { pending.finish() }
                    }
                }
            }
        } catch (e: Exception) {
            AppLog.e("notification action failed", e)
        }
    }

    private fun clearMissed(context: Context) {
        notifications.cancelMissed()
        // Permitted for the default dialer (no MODIFY_PHONE_STATE needed); throws SecurityException otherwise.
        @android.annotation.SuppressLint("MissingPermission")
        val cancelled = runCatching { context.getSystemService(android.telecom.TelecomManager::class.java)?.cancelMissedCallsNotification() }
        cancelled.exceptionOrNull()?.let { com.gitdailer.core.common.AppLog.w("cancelMissedCallsNotification", it) }
    }
}
