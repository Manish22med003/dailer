package com.gitdailer.feature.assistant

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleLogicTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) = ZonedDateTime.of(y, m, d, h, min, 0, 0, ist).toInstant().toEpochMilli()

    @Test fun staggersPeopleThreeMinutesApart() {
        val t = at(2026, 12, 14, 10)
        assertThat(ScheduleLogic.stagger(t, 3)).containsExactly(t, t + 180_000, t + 360_000).inOrder()
    }

    @Test fun hoursWindow() {
        assertThat(ScheduleLogic.inHours(at(2026, 12, 14, 9), ist)).isTrue()
        assertThat(ScheduleLogic.inHours(at(2026, 12, 14, 20, 59), ist)).isTrue()
        assertThat(ScheduleLogic.inHours(at(2026, 12, 14, 21), ist)).isFalse()
        assertThat(ScheduleLogic.inHours(at(2026, 12, 14, 8, 59), ist)).isFalse()
    }

    @Test fun outcomes() {
        val now = 1_000L
        assertThat(ScheduleLogic.outcome(CallResult.STARTED, 0, now)).isEqualTo(ScheduleLogic.Outcome.Placed)
        assertThat(ScheduleLogic.outcome(CallResult.NO_INTERNET, 0, now)).isEqualTo(ScheduleLogic.Outcome.Retry(now + ScheduleLogic.RETRY_MS))
        assertThat(ScheduleLogic.outcome(CallResult.TRY_AGAIN, ScheduleLogic.MAX_ATTEMPTS - 1, now)).isEqualTo(ScheduleLogic.Outcome.Failed(CallResult.TRY_AGAIN))
        assertThat(ScheduleLogic.outcome(CallResult.NO_MINUTES, 0, now)).isEqualTo(ScheduleLogic.Outcome.Failed(CallResult.NO_MINUTES))
    }

    @Test fun hoursWindowIsIndiaTimeWhateverThePhonesZone() {
        val saved = java.util.TimeZone.getDefault()
        try {
            // A phone in New York: 10 am there is 8:30 pm in India (in hours); 9 pm in India is out, whatever the local hour.
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/New_York"))
            assertThat(ScheduleLogic.inHours(at(2026, 12, 14, 20, 30))).isTrue()
            assertThat(ScheduleLogic.inHours(at(2026, 12, 14, 21))).isFalse()
            assertThat(ScheduleLogic.inHours(at(2026, 12, 14, 8, 59))).isFalse()
            assertThat(ScheduleLogic.inHours(at(2026, 12, 14, 9))).isTrue()
        } finally {
            java.util.TimeZone.setDefault(saved)
        }
    }

    @Test fun nextOpeningIsTheNextNineInIndia() {
        assertThat(ScheduleLogic.nextOpening(at(2026, 12, 14, 7, 15))).isEqualTo(at(2026, 12, 14, 9))
        assertThat(ScheduleLogic.nextOpening(at(2026, 12, 14, 21, 5))).isEqualTo(at(2026, 12, 15, 9))
        assertThat(ScheduleLogic.nextOpening(at(2026, 12, 14, 9))).isEqualTo(at(2026, 12, 15, 9))
        assertThat(ScheduleLogic.nextOpening(at(2026, 12, 31, 23, 59))).isEqualTo(at(2027, 1, 1, 9))
        assertThat(ScheduleLogic.inHours(ScheduleLogic.nextOpening(at(2026, 12, 14, 22)))).isTrue()
    }

    @Test fun outsideHoursWaitsForNineAndIsNeverAFailure() {
        val night = at(2026, 12, 14, 22)
        assertThat(ScheduleLogic.outcome(CallResult.OUTSIDE_HOURS, 0, night)).isEqualTo(ScheduleLogic.Outcome.Retry(at(2026, 12, 15, 9)))
        // Even after the busy retries are used up, the wait for 9:00 is still a retry.
        assertThat(ScheduleLogic.outcome(CallResult.OUTSIDE_HOURS, ScheduleLogic.MAX_ATTEMPTS, night)).isEqualTo(ScheduleLogic.Outcome.Retry(at(2026, 12, 15, 9)))
    }

    @Test fun wakesForACallStuckOnCalling() {
        val t = at(2026, 12, 14, 10)
        val stale = ScheduleLogic.STALE_CALLING_MS
        // Nothing scheduled, nothing calling: no wake-up.
        assertThat(ScheduleLogic.nextWake(null, emptyList())).isNull()
        assertThat(ScheduleLogic.nextWake(t, emptyList())).isEqualTo(t)
        // Only a call left on "calling": wake just after it turns stale, so the run resets and retries it.
        val wake = ScheduleLogic.nextWake(null, listOf(t + 60_000, t))!!
        assertThat(wake).isGreaterThan(t + stale)
        assertThat(wake).isAtMost(t + stale + 5_000)
        // Whichever comes first.
        assertThat(ScheduleLogic.nextWake(t + 60_000, listOf(t))).isEqualTo(t + 60_000)
        assertThat(ScheduleLogic.nextWake(t + 3_600_000, listOf(t))).isEqualTo(wake)
        // The gap after a placed call still holds.
        assertThat(ScheduleLogic.nextWake(t, listOf(t), minAt = t + 3_600_000)).isEqualTo(t + 3_600_000)
    }

    @Test fun samePersonMatchesLastTenDigits() {
        assertThat(ScheduleLogic.samePerson("+91 98765 43210", "+919876543210")).isTrue()
        assertThat(ScheduleLogic.samePerson("098765-43210", "+919876543210")).isTrue()
        assertThat(ScheduleLogic.samePerson("+919876543211", "+919876543210")).isFalse()
    }

    @Test fun parsesServerTimes() {
        assertThat(ScheduleLogic.parseTime("2026-12-14T10:01:00+05:30")).isEqualTo(at(2026, 12, 14, 10, 1))
        assertThat(ScheduleLogic.parseTime("2026-12-14 10:01:00")).isEqualTo(at(2026, 12, 14, 10, 1))
        assertThat(ScheduleLogic.parseTime(null)).isNull()
        assertThat(ScheduleLogic.parseTime("soon")).isNull()
    }

    @Test fun notesGoToTheRightCall() {
        val t = at(2026, 12, 14, 10)
        val jobs = listOf(
            ScheduleLogic.PlacedCall(1, "+919876543210", t),
            ScheduleLogic.PlacedCall(2, "+919812345678", t + 180_000),
            ScheduleLogic.PlacedCall(3, "+919876543210", t + 86_400_000), // same person, next day
        )
        val notes = listOf(
            ScheduleLogic.NoteRef("n2", "+919812345678", t + 200_000),
            ScheduleLogic.NoteRef("n1", "+919876543210", t + 30_000),
            ScheduleLogic.NoteRef("old", "+919876543210", t - 3_600_000), // before any placed call
            ScheduleLogic.NoteRef("used", "+919876543210", t + 40_000),
        )
        val m = ScheduleLogic.match(jobs, notes, usedNoteIds = setOf("used"))
        assertThat(m).containsExactly(1L, "n1", 2L, "n2")
    }

    @Test fun eventDates() {
        assertThat(ScheduleLogic.monthDay("1990-12-14")).isEqualTo(MonthDay.of(12, 14))
        assertThat(ScheduleLogic.monthDay("--12-14")).isEqualTo(MonthDay.of(12, 14))
        assertThat(ScheduleLogic.monthDay("19901214")).isEqualTo(MonthDay.of(12, 14))
        assertThat(ScheduleLogic.monthDay("14/12/1990")).isEqualTo(MonthDay.of(12, 14))
        assertThat(ScheduleLogic.monthDay("")).isNull()
        assertThat(ScheduleLogic.monthDay("nope")).isNull()
    }

    @Test fun nextOccurrenceAndLeapDay() {
        val today = LocalDate.of(2026, 12, 11)
        assertThat(ScheduleLogic.next(MonthDay.of(12, 14), today)).isEqualTo(LocalDate.of(2026, 12, 14))
        assertThat(ScheduleLogic.next(MonthDay.of(12, 11), today)).isEqualTo(today)
        assertThat(ScheduleLogic.next(MonthDay.of(1, 2), today)).isEqualTo(LocalDate.of(2027, 1, 2))
        assertThat(ScheduleLogic.next(MonthDay.of(2, 29), LocalDate.of(2027, 1, 1))).isEqualTo(LocalDate.of(2027, 2, 28))
    }

    @Test fun wishMessage() {
        assertThat(ScheduleLogic.fill("Happy birthday {name}! From {owner}.", "Amit", "Manish")).isEqualTo("Happy birthday Amit! From Manish.")
        assertThat(ScheduleLogic.fill("Happy birthday {name}! From {owner}.", "", "")).isEqualTo("Happy birthday! From.")
    }

    @Test fun spokenNameDropsTagsWhenAsked() {
        // The name the assistant says: whatever the user typed, trimmed; falls back to the saved name.
        assertThat(ScheduleLogic.spokenName("  Amit ji ", "SYK AO Amit kumar")).isEqualTo("Amit ji")
        assertThat(ScheduleLogic.spokenName("", "SYK AO Amit kumar")).isEqualTo("SYK AO Amit kumar")
        assertThat(ScheduleLogic.spokenName(null, null)).isNull()
    }
}

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class WebScheduledJsonTest {
    @Test fun parsesServerRows() {
        val body = """{"items":[
            {"id":"a","to":"+919876543210","contact_name":"Amit ji","purpose":"deliver_message","message":"Hi","reply_needed":true,"language":"en",
             "due_at":1000,"status":"done","failure":null,"attempts":1,"placed_at":1100,"note_id":"n1","reply":"Okay","summary":"Said okay","reached":true,"source":"web"},
            {"id":"b","to":"+919812345678","contact_name":null,"message":"Hello","due_at":2000,"status":"failed","failure":"outside_hours"},
            {"id":"","to":"+91"}, {"nope":1}
        ]}"""
        val l = WebScheduledJson.parse(body)
        assertThat(l).hasSize(2)
        assertThat(l[0].webId).isEqualTo("a")
        assertThat(l[0].name).isEqualTo("Amit ji")
        assertThat(l[0].status).isEqualTo(ScheduledCallStatus.DONE)
        assertThat(l[0].reply).isEqualTo("Okay")
        assertThat(l[0].hindi).isFalse()
        assertThat(l[1].name).isNull()
        assertThat(l[1].failure).isEqualTo(CallResult.OUTSIDE_HOURS)
        assertThat(WebScheduledJson.parse("not json")).isEmpty()
        assertThat(WebScheduledJson.parse(null)).isEmpty()
    }
}
