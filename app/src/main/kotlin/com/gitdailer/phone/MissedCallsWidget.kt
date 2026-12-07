package com.gitdailer.phone

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.calllog.stats.WidgetFacts
import com.gitdailer.data.contacts.ContactsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** "Missed calls" widget: the latest missed callers still waiting, each with a Call back button. */
@AndroidEntryPoint
class MissedCallsWidget : AppWidgetProvider() {
    @Inject lateinit var callLog: CallLogRepository
    @Inject lateinit var contacts: ContactsRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                val now = System.currentTimeMillis()
                data class Row(val m: WidgetFacts.MissedRow, val label: String, val photo: String?)
                val rows = runCatching {
                    if (!callLog.hasReadPermission()) return@runCatching emptyList()
                    val all = runCatching { contacts.contacts.first() }.getOrDefault(emptyList())
                    val byDigits = HashMap<String, com.gitdailer.core.model.ContactSummary>()
                    all.forEach { c -> c.phones.forEach { p -> byDigits.putIfAbsent(WidgetKit.digits(p.number), c) } }
                    WidgetFacts.latestMissed(callLog.since(now - 14L * 86_400_000L, 2000)).map { m ->
                        val c = byDigits[WidgetKit.digits(m.number)]
                        Row(m, c?.displayName ?: m.name ?: m.number, c?.thumbnailUri ?: c?.photoUri)
                    }
                }.getOrDefault(emptyList())
                val px = WidgetKit.dp(context, 32)
                ids.forEach { id ->
                    val v = RemoteViews(context.packageName, R.layout.widget_missed)
                    v.setViewVisibility(R.id.missed_empty, if (rows.isEmpty()) View.VISIBLE else View.GONE)
                    v.setOnClickPendingIntent(R.id.missed_root, WidgetKit.openApp(context, 800))
                    SLOTS.forEachIndexed { i, s ->
                        val r = rows.getOrNull(i)
                        v.setViewVisibility(s[0], if (r == null) View.GONE else View.VISIBLE)
                        if (r != null) {
                            WidgetKit.avatar(context, v, s[1], s[2], r.label, r.photo, px)
                            v.setTextViewText(s[3], r.label)
                            val ago = DateUtils.getRelativeTimeSpanString(r.m.lastAt, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
                            v.setTextViewText(s[4], if (r.m.times > 1) context.getString(R.string.widget_missed_times, ago, r.m.times) else ago)
                            v.setOnClickPendingIntent(s[5], WidgetKit.call(context, r.m.number, 810 + i))
                            v.setContentDescription(s[5], context.getString(R.string.widget_call, r.label))
                            v.setOnClickPendingIntent(s[0], WidgetKit.openApp(context, 820 + i))
                        }
                    }
                    manager.updateAppWidget(id, v)
                }
            } finally { pending.finish() }
        }
    }

    private companion object {
        val SLOTS = (0..3).map { i ->
            when (i) {
                0 -> intArrayOf(R.id.missed0, R.id.missed_initials0, R.id.missed_photo0, R.id.missed_name0, R.id.missed_time0, R.id.missed_call0)
                1 -> intArrayOf(R.id.missed1, R.id.missed_initials1, R.id.missed_photo1, R.id.missed_name1, R.id.missed_time1, R.id.missed_call1)
                2 -> intArrayOf(R.id.missed2, R.id.missed_initials2, R.id.missed_photo2, R.id.missed_name2, R.id.missed_time2, R.id.missed_call2)
                else -> intArrayOf(R.id.missed3, R.id.missed_initials3, R.id.missed_photo3, R.id.missed_name3, R.id.missed_time3, R.id.missed_call3)
            }
        }
    }
}
