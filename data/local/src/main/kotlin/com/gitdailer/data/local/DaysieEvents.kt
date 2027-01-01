package com.gitdailer.data.local

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import com.gitdailer.core.model.Reminder
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * "Add to Daysie": opens a filled-in event in Daysie with the standard calendar INSERT intent, as
 * `docs/partners/DAYSIE-EVENT-INTENTS.md` describes (Daysie 1.5.4 and later). The user taps Save in Daysie; we never
 * add anything ourselves, and only [saved] (RESULT_OK) means it was stored. Nothing goes to a server.
 */
object DaysieEvents {
    const val PACKAGE = DaysieContract.PACKAGE
    const val TYPE_INSERT = "vnd.android.cursor.dir/event"
    const val EXTRA_EXTERNAL_ID = "com.pocketcal.app.EXTERNAL_ID"
    /** Our prefix for ids shared with Daysie (ids are shared by all apps). */
    const val ID_PREFIX = "gitdailer:"
    private const val TITLE_MAX = 120
    private const val NOTE_MAX = 2000
    private val ID_OK = Regex("[A-Za-z0-9._:@/+=-]{1,128}")

    /** [allDay] events carry UTC midnights; timed ones the moment itself (Daysie reads those in the phone's zone). */
    data class Event(val title: String, val note: String?, val allDay: Boolean, val beginMs: Long, val endMs: Long?, val externalId: String)

    /** The id of a reminder: only its row number, never a name or number. */
    fun reminderId(id: Long): String = "${ID_PREFIX}reminder/$id"

    /** A reminder always has a time, so it opens as a timed event with no end. The time is not put in the note. */
    fun forReminder(r: Reminder, title: String): Event =
        Event(oneLine(title), r.note?.trim()?.takeIf { it.isNotEmpty() }?.take(NOTE_MAX), false, r.dueAt, null, reminderId(r.id))

    /** A whole day (or days) as all-day: UTC midnight of [first] to UTC midnight of the day after [last]. */
    fun allDay(title: String, note: String?, first: LocalDate, externalId: String, last: LocalDate = first): Event = Event(
        oneLine(title), note?.trim()?.takeIf { it.isNotEmpty() }?.take(NOTE_MAX), true,
        first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        last.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        externalId,
    )

    fun intent(e: Event): Intent = Intent(Intent.ACTION_INSERT).setType(TYPE_INSERT).setPackage(PACKAGE).apply {
        putExtra(CalendarContract.Events.TITLE, e.title)
        e.note?.let { putExtra(CalendarContract.Events.DESCRIPTION, it) }
        putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, e.allDay)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.beginMs)
        e.endMs?.let { putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) }
        if (ID_OK.matches(e.externalId)) putExtra(EXTRA_EXTERNAL_ID, e.externalId)
    }

    /**
     * True only when Daysie itself answers the INSERT intent (Daysie 1.5.4+). Daysie missing, an older Daysie, or
     * any error: false, and no button is shown. Needs the `<queries>` entry in the manifest.
     */
    fun available(pm: PackageManager): Boolean = runCatching {
        pm.resolveActivity(Intent(Intent.ACTION_INSERT).setType(TYPE_INSERT).setPackage(PACKAGE), 0)
            ?.activityInfo?.packageName == PACKAGE
    }.getOrDefault(false)

    /** Only the user's Save in Daysie (RESULT_OK) counts as added. */
    fun saved(resultCode: Int): Boolean = resultCode == Activity.RESULT_OK

    private fun oneLine(s: String): String = s.replace(Regex("[\\r\\n\\t]+"), " ").trim().take(TITLE_MAX)
}
