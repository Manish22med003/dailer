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
        val personal = query(CalendarContract.Instances.CONTENT_URI, nowMillis, zone, filtered = true)
        // Work calendar: only visible when the admin and the user allow cross-profile calendars. The
        // enterprise URI exposes a reduced column set, so fall back to an unfiltered read if needed.
        val work = query(CalendarContract.Instances.ENTERPRISE_CONTENT_URI, nowMillis, zone, filtered = true)
            ?: query(CalendarContract.Instances.ENTERPRISE_CONTENT_URI, nowMillis, zone, filtered = false)
        return (personal.orEmpty() + work.orEmpty()).distinct().sortedBy { it.startsAt }
    }

    private fun query(base: android.net.Uri, nowMillis: Long, zone: ZoneId, filtered: Boolean): List<BusyEvent>? {
        val uri = base.buildUpon().also {
            ContentUris.appendId(it, nowMillis - 12 * 3_600_000L)
            ContentUris.appendId(it, nowMillis + 6 * 3_600_000L)
        }.build()
        val projection = arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY)
        val selection = if (filtered) "${CalendarContract.Instances.AVAILABILITY} = ? AND ${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ? AND ${CalendarContract.Instances.VISIBLE} = 1" else null
        val args = if (filtered) arrayOf(CalendarContract.Instances.AVAILABILITY_BUSY.toString(), CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED.toString()) else null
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
        }.onFailure { AppLog.d("calendar read ${base.authority}${base.path}: ${it.javaClass.simpleName}") }.getOrNull()
    }
}
