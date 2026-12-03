package com.gitdailer.core.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

object Formatters {
    /** "10:42", "Yesterday", "Monday", "12 Nov", "12 Nov 2024". */
    fun relativeDay(context: Context, millis: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
        val date = Instant.ofEpochMilli(millis).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(date.toLocalDate(), today)
        val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
        return when {
            days == 0L -> time(context, millis)
            days == 1L -> context.getString(R.string.yesterday)
            days in 2..6 -> date.format(DateTimeFormatter.ofPattern("EEEE", locale))
            date.year == today.year -> date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "d MMM"), locale))
            else -> date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        }
    }

    fun time(context: Context, millis: Long): String = DateFormat.getTimeFormat(context).format(millis)

    fun dayHeader(context: Context, date: LocalDate, today: LocalDate = LocalDate.now()): String {
        val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
        return when (ChronoUnit.DAYS.between(date, today)) {
            0L -> context.getString(R.string.today)
            1L -> context.getString(R.string.yesterday)
            else -> date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
        }
    }

    fun duration(context: Context, seconds: Long): String = when {
        seconds < 60 -> context.getString(R.string.duration_seconds, seconds.toInt())
        seconds < 3600 -> context.getString(R.string.duration_minutes, (seconds / 60).toInt(), (seconds % 60).toInt())
        else -> context.getString(R.string.duration_hours, (seconds / 3600).toInt(), ((seconds % 3600) / 60).toInt())
    }

    fun typeLabel(context: Context, type: CallType): String = context.getString(
        when (type) {
            CallType.INCOMING -> R.string.type_incoming
            CallType.OUTGOING -> R.string.type_outgoing
            CallType.MISSED -> R.string.type_missed
            CallType.REJECTED -> R.string.type_rejected
            CallType.BLOCKED -> R.string.type_blocked
            CallType.VOICEMAIL -> R.string.type_voicemail
            CallType.ANSWERED_EXTERNALLY -> R.string.type_elsewhere
            CallType.UNKNOWN -> R.string.type_unknown
        },
    )

    fun typeIcon(type: CallType): ImageVector = when (type) {
        CallType.INCOMING, CallType.ANSWERED_EXTERNALLY -> DialerIcons.Incoming
        CallType.OUTGOING -> DialerIcons.Outgoing
        CallType.MISSED -> DialerIcons.Missed
        CallType.REJECTED -> DialerIcons.Rejected
        CallType.BLOCKED -> DialerIcons.Blocked
        CallType.VOICEMAIL -> DialerIcons.Voicemail
        CallType.UNKNOWN -> DialerIcons.Call
    }

    @Composable
    fun typeTint(type: CallType): Color = when (type) {
        CallType.MISSED -> DialerTheme.colors.missed
        CallType.BLOCKED, CallType.REJECTED -> DialerTheme.colors.textTertiary
        else -> DialerTheme.colors.textSecondary
    }

    fun privateLabel(context: Context, p: NumberPresentation): String = context.getString(
        when (p) {
            NumberPresentation.RESTRICTED -> R.string.private_number
            NumberPresentation.PAYPHONE -> R.string.payphone
            else -> R.string.unknown_number
        },
    )

    /** Best name for a call-log entry: live contact name > cached name > formatted number. */
    fun entryTitle(context: Context, e: CallLogEntry, liveName: String?, format: (String) -> String): String = when {
        e.isPrivate -> privateLabel(context, e.presentation)
        !liveName.isNullOrBlank() -> liveName
        else -> e.cachedName?.takeIf { it.isNotBlank() } ?: format(e.number)
    }
}
