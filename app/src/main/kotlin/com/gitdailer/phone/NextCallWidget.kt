package com.gitdailer.phone

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.calllog.stats.SmartInsights
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.telecom.CallActionReceiver
import com.gitdailer.telecom.CallNotifications
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Home-screen widget "Call next": missed callers still waiting, then who you're overdue to call. All on the phone. */
@AndroidEntryPoint
class NextCallWidget : AppWidgetProvider() {
    @Inject lateinit var callLog: CallLogRepository
    @Inject lateinit var contacts: ContactsRepository
    @Inject lateinit var reminders: com.gitdailer.data.local.RemindersRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                val now = System.currentTimeMillis()
                // Promised call-backs (pending reminders) come first, then SmartInsights' list.
                val promised = runCatching { reminders.pending.first() }.getOrDefault(emptyList())
                    .filter { !it.done && !it.number.isNullOrBlank() && it.dueAt < now + 86_400_000L }.mapNotNull { it.number?.let(WidgetKit::digits) }.toSet()
                val list = runCatching {
                    if (!callLog.hasReadPermission()) return@runCatching emptyList()
                    val all = contacts.contacts.first()
                    val byDigits = HashMap<String, com.gitdailer.core.model.ContactSummary>()
                    all.forEach { c -> c.phones.forEach { p -> byDigits.putIfAbsent(WidgetKit.digits(p.number), c) } }
                    val calls = callLog.since(now - 182L * 86_400_000L, 4000)
                    SmartInsights.callToday(calls, now, limit = 6) { byDigits.containsKey(WidgetKit.digits(it)) }
                        .sortedByDescending { WidgetKit.digits(it.number) in promised }.take(3)
                        .map { s -> val c = byDigits[WidgetKit.digits(s.number)]; Triple(s, c?.displayName ?: s.name ?: s.number, c?.thumbnailUri ?: c?.photoUri) }
                }.getOrDefault(emptyList())
                val px = WidgetKit.dp(context, 34)
                ids.forEach { id ->
                    val v = RemoteViews(context.packageName, R.layout.widget_next)
                    v.setViewVisibility(R.id.next_empty, if (list.isEmpty()) View.VISIBLE else View.GONE)
                    v.setOnClickPendingIntent(R.id.next_root, PendingIntent.getActivity(context, 0,
                        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
                    ROWS.forEachIndexed { i, (row, initials, name, reason) ->
                        val item = list.getOrNull(i)
                        v.setViewVisibility(row, if (item == null) View.GONE else View.VISIBLE)
                        if (item != null) {
                            val (s, label, photo) = item
                            WidgetKit.avatar(context, v, initials, PHOTOS[i], label, photo, px)
                            v.setTextViewText(name, label)
                            v.setTextViewText(reason, if (WidgetKit.digits(s.number) in promised) context.getString(R.string.widget_next_promised) else when (s.reason) {
                                SmartInsights.Reason.MISSED -> context.getString(R.string.widget_next_missed, s.detail)
                                SmartInsights.Reason.OVERDUE -> context.getString(R.string.widget_next_overdue, s.detail)
                                SmartInsights.Reason.BEST_TIME_NOW -> context.getString(R.string.widget_next_best)
                            })
                            val call = Intent(context, CallActionReceiver::class.java).setAction(CallNotifications.ACTION_CALL_BACK)
                                .putExtra(CallNotifications.EXTRA_NUMBER, s.number)
                            v.setOnClickPendingIntent(row, PendingIntent.getBroadcast(context, 600 + i, call, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                            v.setContentDescription(row, context.getString(R.string.widget_call, label))
                        }
                    }
                    manager.updateAppWidget(id, v)
                }
            } finally { pending.finish() }
        }
    }

    private data class Row(val row: Int, val initials: Int, val name: Int, val reason: Int)

    companion object {
        private val PHOTOS = intArrayOf(R.id.next_photo0, R.id.next_photo1, R.id.next_photo2)
        private val ROWS = listOf(
            Row(R.id.next0, R.id.next_initials0, R.id.next_name0, R.id.next_reason0),
            Row(R.id.next1, R.id.next_initials1, R.id.next_name1, R.id.next_reason1),
            Row(R.id.next2, R.id.next_initials2, R.id.next_name2, R.id.next_reason2),
        )

        fun refresh(context: Context) {
            val m = AppWidgetManager.getInstance(context) ?: return
            val ids = runCatching { m.getAppWidgetIds(ComponentName(context, NextCallWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            context.sendBroadcast(Intent(context, NextCallWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
        }
    }
}
