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
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                val now = System.currentTimeMillis()
                val list = runCatching {
                    if (!callLog.hasReadPermission()) return@runCatching emptyList()
                    val all = contacts.contacts.first()
                    val byDigits = HashMap<String, String>()
                    all.forEach { c -> c.phones.forEach { p -> byDigits.putIfAbsent(p.number.filter(Char::isDigit).takeLast(9), c.displayName) } }
                    val calls = callLog.since(now - 182L * 86_400_000L, 4000)
                    SmartInsights.callToday(calls, now, limit = 3) { byDigits.containsKey(it.filter(Char::isDigit).takeLast(9)) }
                        .map { it to (byDigits[it.number.filter(Char::isDigit).takeLast(9)] ?: it.name ?: it.number) }
                }.getOrDefault(emptyList())
                ids.forEach { id ->
                    val v = RemoteViews(context.packageName, R.layout.widget_next)
                    v.setViewVisibility(R.id.next_empty, if (list.isEmpty()) View.VISIBLE else View.GONE)
                    v.setOnClickPendingIntent(R.id.next_root, PendingIntent.getActivity(context, 0,
                        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
                    ROWS.forEachIndexed { i, (row, initials, name, reason) ->
                        val item = list.getOrNull(i)
                        v.setViewVisibility(row, if (item == null) View.GONE else View.VISIBLE)
                        if (item != null) {
                            val (s, label) = item
                            v.setTextViewText(initials, label.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "#" })
                            v.setTextViewText(name, label)
                            v.setTextViewText(reason, when (s.reason) {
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
