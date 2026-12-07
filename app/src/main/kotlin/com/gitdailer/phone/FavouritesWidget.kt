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
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.FavoriteOrderRepository
import com.gitdailer.telecom.CallActionReceiver
import com.gitdailer.telecom.CallNotifications
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** "Quick dial" home-screen widget: your first four favourites with their photos, one tap to call. */
@AndroidEntryPoint
class FavouritesWidget : AppWidgetProvider() {
    @Inject lateinit var contacts: ContactsRepository
    @Inject lateinit var order: FavoriteOrderRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                val favs = runCatching {
                    val all = contacts.contacts.first().filter { it.starred && it.phones.isNotEmpty() }
                    val pos = order.order.first().withIndex().associate { it.value to it.index }
                    all.sortedWith(compareBy({ pos[it.lookupKey] ?: Int.MAX_VALUE }, { it.sortKey.lowercase() })).take(4)
                }.getOrDefault(emptyList())
                val px = WidgetKit.dp(context, 48)
                val photos = favs.map { WidgetKit.roundPhoto(context, it.thumbnailUri ?: it.photoUri, px) }
                ids.forEach { id ->
                    val v = RemoteViews(context.packageName, R.layout.widget_favourites)
                    v.setViewVisibility(R.id.widget_empty, if (favs.isEmpty()) View.VISIBLE else View.GONE)
                    v.setViewVisibility(R.id.widget_row, if (favs.isEmpty()) View.GONE else View.VISIBLE)
                    v.setOnClickPendingIntent(R.id.widget_empty, PendingIntent.getActivity(context, 0,
                        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
                    SLOTS.forEachIndexed { i, (slot, initials, name) ->
                        val c = favs.getOrNull(i)
                        v.setViewVisibility(slot, if (c == null) View.INVISIBLE else View.VISIBLE)
                        if (c != null) {
                            v.setTextViewText(initials, c.initials)
                            val photo = photos.getOrNull(i)
                            if (photo != null) v.setImageViewBitmap(PHOTOS[i], photo)
                            v.setViewVisibility(PHOTOS[i], if (photo != null) View.VISIBLE else View.GONE)
                            v.setTextViewText(name, c.displayName.substringBefore(' '))
                            val number = (c.phones.firstOrNull { it.isPrimary } ?: c.phones.first()).number
                            val call = Intent(context, CallActionReceiver::class.java).setAction(CallNotifications.ACTION_CALL_BACK)
                                .putExtra(CallNotifications.EXTRA_NUMBER, number)
                            v.setOnClickPendingIntent(slot, PendingIntent.getBroadcast(context, 500 + i, call, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                            v.setContentDescription(slot, context.getString(R.string.widget_call, c.displayName))
                        }
                    }
                    manager.updateAppWidget(id, v)
                }
            } finally { pending.finish() }
        }
    }

    companion object {
        private val PHOTOS = intArrayOf(R.id.photo0, R.id.photo1, R.id.photo2, R.id.photo3)
        private val SLOTS = listOf(
            Triple(R.id.slot0, R.id.initials0, R.id.name0), Triple(R.id.slot1, R.id.initials1, R.id.name1),
            Triple(R.id.slot2, R.id.initials2, R.id.name2), Triple(R.id.slot3, R.id.initials3, R.id.name3),
        )

        /** Refreshes placed widgets (called when leaving the app, so favourite changes show up). */
        fun refresh(context: Context) {
            val m = AppWidgetManager.getInstance(context) ?: return
            val ids = runCatching { m.getAppWidgetIds(ComponentName(context, FavouritesWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            context.sendBroadcast(Intent(context, FavouritesWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
        }
    }
}
