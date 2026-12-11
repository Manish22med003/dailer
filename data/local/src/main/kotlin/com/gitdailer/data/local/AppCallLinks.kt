package com.gitdailer.data.local

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.ConcurrentHashMap

/** Opening another app's call: the notification's own tap action while we still hold it, else the app itself. */
object AppCallLinks {
    private val byKey = ConcurrentHashMap<String, PendingIntent>()

    fun remember(key: String, intent: PendingIntent?) { if (intent != null) byKey[key] = intent }

    /** Opens the chat (if the notification's link is still alive) or the app. False if neither works. */
    fun open(context: Context, app: String, notificationKey: String?): Boolean {
        notificationKey?.let { byKey[it] }?.let { pi ->
            if (runCatching { pi.send() }.isSuccess) return true
            byKey.remove(notificationKey)
        }
        val launch = context.packageManager.getLaunchIntentForPackage(app)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return com.gitdailer.core.common.ProfileApps.open(context, app) // 1.4: app only in the work profile
        return runCatching { context.startActivity(launch) }.isSuccess
    }

    /**
     * Call data rows each app adds to a saved contact (voice first, then video). Teams publishes none,
     * so it always falls back to opening the chat/app.
     */
    fun callMimes(app: String): List<String> = when (app) {
        "com.whatsapp" -> listOf("$ITEM/vnd.com.whatsapp.voip.call", "$ITEM/vnd.com.whatsapp.video.call")
        "com.whatsapp.w4b" -> listOf("$ITEM/vnd.com.whatsapp.w4b.voip.call", "$ITEM/vnd.com.whatsapp.w4b.video.call")
        "org.thoughtcrime.securesms" -> listOf("$ITEM/vnd.org.thoughtcrime.securesms.call")
        "org.telegram.messenger" -> listOf("$ITEM/vnd.org.telegram.messenger.android.call", "$ITEM/vnd.org.telegram.messenger.android.call.video")
        "com.google.android.apps.tachyon" -> listOf("$ITEM/com.google.android.apps.tachyon.phone.audio", "$ITEM/com.google.android.apps.tachyon.phone")
        else -> emptyList()
    }

    /** Of the contact's call rows (data id to mimetype), the one to use: voice before video. */
    fun pickCallRow(app: String, rows: List<Pair<Long, String>>): Pair<Long, String>? {
        val order = callMimes(app)
        return rows.filter { it.second in order }.minByOrNull { order.indexOf(it.second) }
    }

    /** ACTION_VIEW on the contact's call data row, sent only to that app (as its own contact card does). */
    fun callIntent(app: String, dataId: Long, mime: String): Intent =
        Intent(Intent.ACTION_VIEW).setDataAndType(android.content.ContentUris.withAppendedId(android.provider.ContactsContract.Data.CONTENT_URI, dataId), mime)
            .setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    enum class CallBack { CALLED, OPENED, FAILED }

    /**
     * Tap on another app's call in Recents: call back in that app through the saved contact's call row;
     * otherwise open the chat or the app ([CallBack.OPENED]: the caller shows "Open WhatsApp to call back").
     */
    fun callBack(context: Context, app: String, lookupKey: String?, name: String, notificationKey: String?): CallBack {
        val row = runCatching { findCallRow(context, app, lookupKey, name) }.getOrNull()
        if (row != null && runCatching { context.startActivity(callIntent(app, row.first, row.second)) }.isSuccess) return CallBack.CALLED
        return if (open(context, app, notificationKey)) CallBack.OPENED else CallBack.FAILED
    }

    private fun findCallRow(context: Context, app: String, lookupKey: String?, name: String): Pair<Long, String>? {
        val mimes = callMimes(app).takeIf { it.isNotEmpty() } ?: return null
        val D = android.provider.ContactsContract.Data.CONTENT_URI
        val inList = mimes.joinToString(",") { "?" }
        val (where, args) = if (lookupKey != null) {
            "${android.provider.ContactsContract.Data.LOOKUP_KEY} = ? AND ${android.provider.ContactsContract.Data.MIMETYPE} IN ($inList)" to arrayOf(lookupKey, *mimes.toTypedArray())
        } else {
            "${android.provider.ContactsContract.Data.DISPLAY_NAME} = ? AND ${android.provider.ContactsContract.Data.MIMETYPE} IN ($inList)" to arrayOf(name, *mimes.toTypedArray())
        }
        val rows = ArrayList<Pair<Long, String>>()
        context.contentResolver.query(D, arrayOf(android.provider.ContactsContract.Data._ID, android.provider.ContactsContract.Data.MIMETYPE), where, args, null)?.use { c ->
            while (c.moveToNext()) rows += c.getLong(0) to c.getString(1)
        }
        return pickCallRow(app, rows)
    }

    private const val ITEM = "vnd.android.cursor.item"

    /** Whether the user has given this app Notification access (needed to see other apps' calls). */
    fun hasAccess(context: Context): Boolean = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    /** The system screen where the user turns on Notification access. */
    fun accessSettings(context: Context): Intent {
        val component = android.content.ComponentName(context.packageName, "com.gitdailer.phone.AppCallListener")
        return if (android.os.Build.VERSION.SDK_INT >= 30) {
            Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
        } else Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
}
