package com.gitdailer.data.local.replies

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import com.gitdailer.core.common.AppLog
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads only start/end/all-day of events around now, from calendars the user is busy in
 * (declined and "free" events are skipped). Titles are never read. Optional: needs READ_CALENDAR.
 */
@Singleton
class CalendarBusyReader @Inject constructor(@ApplicationContext private val context: Context) {
    fun hasPermission(): Boolean = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun around(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): List<BusyEvent> {
        if (!hasPermission()) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, nowMillis - 12 * 3_600_000L)
            ContentUris.appendId(it, nowMillis + 6 * 3_600_000L)
        }.build()
        val projection = arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY)
        val selection = "${CalendarContract.Instances.AVAILABILITY} = ? AND ${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ? AND ${CalendarContract.Instances.VISIBLE} = 1"
        val args = arrayOf(CalendarContract.Instances.AVAILABILITY_BUSY.toString(), CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED.toString())
        return runCatching {
            context.contentResolver.query(uri, projection, selection, args, null)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val begin = c.getLong(0); val end = c.getLong(1)
                        if (end <= begin) continue
                        add(BusyEvent(Instant.ofEpochMilli(begin).atZone(zone), Instant.ofEpochMilli(end).atZone(zone), c.getInt(2) == 1))
                    }
                }
            }.orEmpty()
        }.onFailure { AppLog.w("calendar read", it) }.getOrDefault(emptyList())
    }
}
