package com.gitdailer.feature.assistant

import android.Manifest
import android.app.NotificationManager
import android.app.UiModeManager
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.gitdailer.data.local.PocketCalContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The status the phone puts on by itself: driving, away (PocketCal leave / holiday / travel), busy (calendar) or
 * sleeping, in that order. The calendar only
 * shows that a time is busy, not why, so it says "Busy", never "In a meeting" (owner decision, 17 Dec 2026).
 * Pure, so the rules are tested. Nothing is put on unless the user switched that signal on.
 */
object AutoStatus {
    data class Pick(val availability: Availability, val backOn: String)

    fun inHours(minute: Int, start: Int, end: Int): Boolean =
        if (start == end) false else if (start < end) minute in start until end else minute >= start || minute < end

    /** Sleep hours, or Do Not Disturb switched on at night (9 pm to 9 am). */
    fun sleeping(minute: Int, start: Int, end: Int, dndOn: Boolean): Boolean =
        inHours(minute, start, end) || (dndOn && inHours(minute, 21 * 60, 9 * 60))

    /**
     * PocketCal's "today" (leave / holiday / travel) as an away status: "On leave, back on Monday". Only the state
     * and the back-on date are used, never a holiday name or any event title. Null when working, on a weekend or
     * when PocketCal had nothing to say.
     */
    fun away(status: PocketCalContract.Status?, today: LocalDate): Pick? {
        if (status == null || !status.away) return null
        val availability = when (status.state) {
            PocketCalContract.LEAVE -> Availability.OUT_OF_OFFICE
            PocketCalContract.HOLIDAY -> Availability.ON_HOLIDAY
            PocketCalContract.TRAVEL -> Availability.TRAVELLING
            else -> return null
        }
        return Pick(availability, status.backOn?.let { backOnDay(it, today) }.orEmpty())
    }

    /** "tomorrow", "on Monday" (within a week) or "on 5 January"; empty for today or the past. Under 40 letters. */
    fun backOnDay(day: LocalDate, today: LocalDate): String {
        val gap = java.time.temporal.ChronoUnit.DAYS.between(today, day)
        return when {
            gap <= 0 -> ""
            gap == 1L -> "tomorrow"
            gap < 7 -> "on " + DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH).format(day)
            else -> "on " + DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH).format(day)
        }
    }

    /** Driving, then away (PocketCal leave / holiday / travel), then busy (calendar), then sleeping. */
    fun pick(
        driving: Boolean, meetingUntil: Long?, sleeping: Boolean, sleepEnd: Int, now: Long,
        zone: ZoneId = ZoneId.systemDefault(), away: Pick? = null,
    ): Pick? = when {
        driving -> Pick(Availability.DRIVING, "")
        away != null -> away
        meetingUntil != null -> Pick(Availability.BUSY, CalendarStatus.backOnText(meetingUntil, now, zone))
        sleeping -> Pick(Availability.SLEEPING, "after " + DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
            .format(Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atTime(sleepEnd / 60, sleepEnd % 60)))
        else -> null
    }
}

/** Reads the phone's own signals. No new permission: car Bluetooth needs BLUETOOTH_CONNECT (already asked, Android 12+). */
class AutoSignals(private val context: Context) {
    fun carMode(): Boolean = runCatching {
        context.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_CAR
    }.getOrDefault(false)

    @android.annotation.SuppressLint("MissingPermission")
    fun carBluetooth(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return false
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            .any { d ->
                val cls = runCatching { adapter.getRemoteDevice(d.address).bluetoothClass?.deviceClass }.getOrNull()
                cls == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO || cls == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE
            }
    }.getOrDefault(false)

    fun driving(): Boolean = carMode() || carBluetooth()

    fun dndOn(): Boolean = runCatching {
        val f = context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
        f != null && f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }.getOrDefault(false)
}

/** A car kit connected or disconnected: re-check the automatic status shortly after (audio routing settles first). */
class AutoStatusReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: android.content.Intent) {
        runCatching {
            androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
                "auto-status-check", androidx.work.ExistingWorkPolicy.REPLACE,
                androidx.work.OneTimeWorkRequestBuilder<AutoStatusWorker>().setInitialDelay(20, java.util.concurrent.TimeUnit.SECONDS).build(),
            )
        }
    }
}

class AutoStatusWorker(context: Context, params: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = dagger.hilt.android.EntryPointAccessors.fromApplication(applicationContext, AssistantEntryPoint::class.java).assistantRepository()
        runCatching { repo.applyCalendar() }
        return Result.success()
    }
}
