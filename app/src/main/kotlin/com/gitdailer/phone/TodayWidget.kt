package com.gitdailer.phone

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.calllog.stats.WidgetFacts
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.RemindersRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** "Today" widget (2×2 or 4×2): missed calls to return, call-back promises due, birthdays, spam blocked. All on the phone. */
@AndroidEntryPoint
class TodayWidget : AppWidgetProvider() {
    @Inject lateinit var callLog: CallLogRepository
    @Inject lateinit var contacts: ContactsRepository
    @Inject lateinit var reminders: RemindersRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                val now = System.currentTimeMillis()
                var upcoming: List<Pair<String, Int>> = emptyList()
                val facts = runCatching {
                    val all = runCatching { contacts.contacts.first() }.getOrDefault(emptyList())
                    val known = HashSet<String>().apply { all.forEach { c -> c.phones.forEach { add(WidgetKit.digits(it.number)) } } }
                    val calls = if (callLog.hasReadPermission()) callLog.since(now - 3L * 86_400_000L, 2000) else emptyList()
                    val due = runCatching { reminders.pending.first() }.getOrDefault(emptyList()).filter { !it.done }.map { it.dueAt }
                    // Birthdays today and in the next 7 days ("Asha today · Ravi in 3 days").
                    val today = java.time.LocalDate.now()
                    upcoming = (0..7).flatMap { d ->
                        val day = today.plusDays(d.toLong())
                        runCatching { contacts.birthdaysOn(day.monthValue, day.dayOfMonth) }.getOrDefault(emptyList()).map { it.name.substringBefore(' ') to d }
                    }.distinctBy { it.first }
                    val md = "--%02d-%02d".format(java.util.Locale.ROOT, today.monthValue, today.dayOfMonth)
                    val birthdays = upcoming.filter { it.second == 0 }.map { it.first to md }
                    WidgetFacts.today(calls, due, birthdays, now) { WidgetKit.digits(it) in known }
                }.getOrDefault(WidgetFacts.Today(0, 0, emptyList(), 0))
                ids.forEach { id -> manager.updateAppWidget(id, views(context, manager, id, facts, upcoming)) }
            } finally { pending.finish() }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        onUpdate(context, manager, intArrayOf(id))

    private fun views(context: Context, manager: AppWidgetManager, id: Int, f: WidgetFacts.Today, upcoming: List<Pair<String, Int>>): RemoteViews {
        val small = fill(context, RemoteViews(context.packageName, R.layout.widget_today), f, upcoming, wide = false)
        val wide = fill(context, RemoteViews(context.packageName, R.layout.widget_today_wide), f, upcoming, wide = true)
        return if (Build.VERSION.SDK_INT >= 31) {
            RemoteViews(mapOf(SizeF(100f, 100f) to small, SizeF(240f, 100f) to wide))
        } else {
            val w = manager.getAppWidgetOptions(id)?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
            if (w >= 240) wide else small
        }
    }

    private fun fill(context: Context, v: RemoteViews, f: WidgetFacts.Today, upcoming: List<Pair<String, Int>>, wide: Boolean): RemoteViews {
        v.setOnClickPendingIntent(R.id.today_root, WidgetKit.openApp(context, 700))
        val tiles = listOf(
            f.toCallBack to R.string.widget_today_missed,
            f.promisesDue to R.string.widget_today_promises,
            upcoming.size to R.string.widget_today_birthdays,
            f.spamBlocked to R.string.widget_today_spam,
        )
        tiles.forEachIndexed { i, (n, label) ->
            v.setTextViewText(VALUES[i], n.toString())
            v.setTextViewText(LABELS[i], context.getString(label))
        }
        if (wide) {
            val line = when {
                upcoming.isNotEmpty() -> context.getString(R.string.widget_today_birthday_line, upcoming.take(3).joinToString(" · ") { (n, d) ->
                    when (d) { 0 -> context.getString(R.string.widget_bday_today, n); 1 -> context.getString(R.string.widget_bday_tomorrow, n); else -> context.getString(R.string.widget_bday_in, n, d) }
                })
                tiles.all { it.first == 0 } -> context.getString(R.string.widget_today_clear)
                else -> null
            }
            v.setTextViewText(R.id.today_line, line.orEmpty())
            v.setViewVisibility(R.id.today_line, if (line == null) View.GONE else View.VISIBLE)
        }
        return v
    }

    private companion object {
        val VALUES = intArrayOf(R.id.today_value0, R.id.today_value1, R.id.today_value2, R.id.today_value3)
        val LABELS = intArrayOf(R.id.today_label0, R.id.today_label1, R.id.today_label2, R.id.today_label3)
    }
}
