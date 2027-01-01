package com.gitdailer.data.local

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import com.gitdailer.core.model.Reminder
import com.gitdailer.core.model.ReminderKind
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** "Add to Daysie" (docs/partners/DAYSIE-EVENT-INTENTS.md): the INSERT intent and when the button may show. */
@RunWith(RobolectricTestRunner::class)
class DaysieEventsTest {
    private val reminder = Reminder(
        id = 42, kind = ReminderKind.CALLBACK, number = "+919876543210", lookupKey = "lk", displayName = "Rahul Sharma",
        note = "Send the quote", dueAt = 1_800_000_000_000L,
    )

    @Test fun reminderOpensAsTimedEventWithOurId() {
        val i = DaysieEvents.intent(DaysieEvents.forReminder(reminder, "Call back Rahul Sharma"))
        assertThat(i.action).isEqualTo(Intent.ACTION_INSERT)
        assertThat(i.type).isEqualTo("vnd.android.cursor.dir/event")
        assertThat(i.`package`).isEqualTo("com.pocketcal.app")
        assertThat(i.data).isNull()
        assertThat(i.getStringExtra(CalendarContract.Events.TITLE)).isEqualTo("Call back Rahul Sharma")
        assertThat(i.getStringExtra(CalendarContract.Events.DESCRIPTION)).isEqualTo("Send the quote")
        assertThat(i.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)).isFalse()
        assertThat(i.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0)).isEqualTo(1_800_000_000_000L)
        assertThat(i.hasExtra(CalendarContract.EXTRA_EVENT_END_TIME)).isFalse()
        assertThat(i.getStringExtra("com.pocketcal.app.EXTERNAL_ID")).isEqualTo("gitdailer:reminder/42")
        // No FLAG_ACTIVITY_NEW_TASK: it would lose the result.
        assertThat(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK).isEqualTo(0)
    }

    @Test fun idCarriesNoPersonalDetailAndFitsDaysieRules() {
        val id = DaysieEvents.forReminder(reminder, "Call back Rahul Sharma").externalId
        assertThat(id).startsWith("gitdailer:")
        assertThat(id).doesNotContain("Rahul")
        assertThat(id).doesNotContain("9876543210")
        assertThat(id).doesNotContain("lk")
        assertThat(id).matches("[A-Za-z0-9._:@/+=-]{1,128}")
    }

    @Test fun noNoteMeansNoDescriptionAndTimeIsNeverInTheNote() {
        val i = DaysieEvents.intent(DaysieEvents.forReminder(reminder.copy(note = "  "), "Call back Rahul"))
        assertThat(i.hasExtra(CalendarContract.Events.DESCRIPTION)).isFalse()
        val withNote = DaysieEvents.intent(DaysieEvents.forReminder(reminder, "Call back Rahul"))
        assertThat(withNote.getStringExtra(CalendarContract.Events.DESCRIPTION)).isEqualTo("Send the quote")
    }

    @Test fun titleIsOneLineAndCut() {
        val e = DaysieEvents.forReminder(reminder, "Call back\nRahul " + "x".repeat(200))
        assertThat(e.title).doesNotContain("\n")
        assertThat(e.title.length).isAtMost(120)
    }

    @Test fun wholeDayIsAllDayWithUtcMidnights() {
        val e = DaysieEvents.allDay("Rahul's birthday", null, LocalDate.of(2027, 1, 12), "gitdailer:day/1")
        val i = DaysieEvents.intent(e)
        assertThat(i.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)).isTrue()
        assertThat(i.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0))
            .isEqualTo(LocalDate.of(2027, 1, 12).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        assertThat(i.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0))
            .isEqualTo(LocalDate.of(2027, 1, 13).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        assertThat(i.hasExtra(CalendarContract.Events.DESCRIPTION)).isFalse()
    }

    @Test fun buttonOnlyWhenDaysieUnderstandsTheIntent() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        // Daysie missing, or Daysie 1.5.3 and older (installed, but without the INSERT intent): no button.
        assertThat(DaysieEvents.available(ctx.packageManager)).isFalse()
    }

    @Test fun buttonShowsForDaysie154() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        shadowOf(ctx.packageManager).addResolveInfoForIntent(
            Intent(Intent.ACTION_INSERT).setType("vnd.android.cursor.dir/event").setPackage("com.pocketcal.app"),
            ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "com.pocketcal.app"; name = "com.pocketcal.app.MainActivity" } },
        )
        assertThat(DaysieEvents.available(ctx.packageManager)).isTrue()
    }

    @Test fun onlyRealSaveCountsAsAdded() {
        assertThat(DaysieEvents.saved(android.app.Activity.RESULT_OK)).isTrue()
        assertThat(DaysieEvents.saved(android.app.Activity.RESULT_CANCELED)).isFalse()
        assertThat(DaysieEvents.saved(12345)).isFalse()
    }
}
