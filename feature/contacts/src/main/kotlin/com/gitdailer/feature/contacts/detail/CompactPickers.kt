package com.gitdailer.feature.contacts.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.theme.DialerTheme
import com.gitdailer.feature.contacts.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Material date picker whose title and headline stay on one line (ellipsized) and whose body scrolls,
 * so "Select date" never overflows on small screens or with large fonts (owner report, 1.2.0 #14).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompactDatePicker(
    state: DatePickerState,
    modifier: Modifier = Modifier,
    showModeToggle: Boolean = true,
    footer: (@Composable () -> Unit)? = null,
) {
    val colors = DialerTheme.colors
    // Picker and footer scroll together inside the dialog, so nothing is laid over the title (1.2.1 device report).
    Column(modifier.verticalScroll(rememberScrollState())) {
        DatePicker(
            state,
            showModeToggle = showModeToggle,
            title = {
                Text(stringResource(R.string.pick_date), style = DialerTheme.typography.footnote, color = colors.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp))
            },
            headline = {
                val text = state.selectedDateMillis?.let {
                    Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                } ?: "—"
                Text(text, style = DialerTheme.typography.title, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 8.dp))
            },
        )
        footer?.invoke()
    }
}

/** Date, then time (compact keyboard entry instead of the large clock), for a moment in the future. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FutureDateTimeDialog(onDismiss: () -> Unit, onPicked: (ZonedDateTime) -> Unit) {
    val colors = DialerTheme.colors
    val context = LocalContext.current
    val now = remember { ZonedDateTime.now() }
    val todayUtc = remember { LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = todayUtc,
        selectableDates = object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtc },
    )
    val timeState = rememberTimePickerState(now.hour, now.minute, android.text.format.DateFormat.is24HourFormat(context))
    var step by remember { mutableStateOf(0) }
    if (step == 0) {
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = { TextButton(onClick = { step = 1 }, enabled = dateState.selectedDateMillis != null) { Text(stringResource(R.string.picker_next), color = colors.accent) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        ) { CompactDatePicker(dateState, Modifier.weight(1f, fill = false)) }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.pick_time), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { TimeInput(timeState) } },
            confirmButton = {
                TextButton(onClick = {
                    val d = Instant.ofEpochMilli(dateState.selectedDateMillis ?: return@TextButton).atZone(ZoneOffset.UTC).toLocalDate()
                    onPicked(d.atTime(timeState.hour, timeState.minute).atZone(now.zone))
                }) { Text(stringResource(R.string.done), color = colors.accent) }
            },
            dismissButton = { TextButton(onClick = { step = 0 }) { Text(stringResource(R.string.back)) } },
        )
    }
}
