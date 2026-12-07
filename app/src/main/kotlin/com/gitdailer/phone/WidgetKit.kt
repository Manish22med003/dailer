package com.gitdailer.phone

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.gitdailer.telecom.CallActionReceiver
import com.gitdailer.telecom.CallNotifications

/** Shared bits for the home-screen widgets: call/open intents, round contact photos, refreshing. */
internal object WidgetKit {
    fun initials(label: String): String =
        label.split(' ').filter { it.isNotBlank() && it.first().isLetter() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "#" }

    fun call(context: Context, number: String, requestCode: Int): PendingIntent {
        val i = Intent(context, CallActionReceiver::class.java).setAction(CallNotifications.ACTION_CALL_BACK).putExtra(CallNotifications.EXTRA_NUMBER, number)
        return PendingIntent.getBroadcast(context, requestCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun openApp(context: Context, requestCode: Int = 0): PendingIntent = PendingIntent.getActivity(context, requestCode,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)

    /**
     * Loads a contact photo (we hold READ_CONTACTS; the launcher doesn't, so we pass a bitmap, not the URI),
     * cropped to a circle of [px] pixels. Null when there is no photo or it can't be read.
     */
    fun roundPhoto(context: Context, uri: String?, px: Int): Bitmap? {
        if (uri.isNullOrBlank()) return null
        return runCatching {
            val src = context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) } ?: return null
            val side = minOf(src.width, src.height)
            val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            val scaled = Bitmap.createScaledBitmap(square, px, px, true)
            val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            Canvas(out).drawCircle(px / 2f, px / 2f, px / 2f, paint)
            out
        }.getOrNull()
    }

    /** Shows the photo over the initials when there is one. */
    fun avatar(context: Context, v: RemoteViews, initialsId: Int, photoId: Int, label: String, photoUri: String?, px: Int) {
        v.setTextViewText(initialsId, initials(label))
        val bmp = roundPhoto(context, photoUri, px)
        if (bmp != null) v.setImageViewBitmap(photoId, bmp)
        v.setViewVisibility(photoId, if (bmp != null) View.VISIBLE else View.GONE)
    }

    fun dp(context: Context, dp: Int) = (dp * context.resources.displayMetrics.density).toInt()

    fun digits(n: String) = n.filter(Char::isDigit).takeLast(9)

    /** Refreshes every placed widget of these providers (called when leaving the app and after calls). */
    fun refreshAll(context: Context) {
        val m = AppWidgetManager.getInstance(context) ?: return
        listOf(FavouritesWidget::class.java, NextCallWidget::class.java, TodayWidget::class.java, MissedCallsWidget::class.java).forEach { cls ->
            val ids = runCatching { m.getAppWidgetIds(ComponentName(context, cls)) }.getOrNull() ?: return@forEach
            if (ids.isEmpty()) return@forEach
            context.sendBroadcast(Intent(context, cls).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
        }
    }
}
