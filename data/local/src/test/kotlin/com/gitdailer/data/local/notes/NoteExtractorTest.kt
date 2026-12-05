package com.gitdailer.data.local.notes

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class NoteExtractorTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    // Friday 4 Dec 2026, 14:00
    private val now = ZonedDateTime.of(2026, 12, 4, 14, 0, 0, 0, zone)
    private fun due(note: String): ZonedDateTime? = NoteExtractor.extract(note, now)?.let { Instant.ofEpochMilli(it.dueAt).atZone(zone) }

    @Test fun relative() {
        assertThat(due("Call her back in 2 hours")).isEqualTo(now.plusHours(2))
        assertThat(due("remind me in half an hour to send the deck")).isEqualTo(now.plusMinutes(30))
        assertThat(due("follow up in 3 days about the quote")).isEqualTo(now.plusDays(3))
    }

    @Test fun tomorrowWithClock() {
        val d = due("He asked me to call him tomorrow at 5")!!
        assertThat(d.toLocalDate()).isEqualTo(now.toLocalDate().plusDays(1))
        assertThat(d.hour).isEqualTo(17)
        assertThat(due("call back tomorrow morning")!!.hour).isEqualTo(9)
        assertThat(due("call back tomorrow evening at 7")!!.hour).isEqualTo(19)
    }

    @Test fun weekdayAndNextWeek() {
        val fri = due("Ring her on Friday at 10:30 am")!!
        assertThat(fri.dayOfMonth).isEqualTo(11) // next Friday, not today
        assertThat(fri.hour).isEqualTo(10); assertThat(fri.minute).isEqualTo(30)
        val mon = due("let's catch up next week")!!
        assertThat(mon.dayOfWeek).isEqualTo(java.time.DayOfWeek.MONDAY)
        assertThat(mon.dayOfMonth).isEqualTo(7)
    }

    @Test fun todayTimes() {
        assertThat(due("call me tonight")!!.hour).isEqualTo(20)
        val past = due("call back at 9 am")!! // 9am already passed today → tomorrow
        assertThat(past.dayOfMonth).isEqualTo(5)
        assertThat(due("check in at 4:15pm")!!.let { it.hour to it.minute }).isEqualTo(16 to 15)
        assertThat(due("call back later")).isEqualTo(now.plusHours(2))
    }

    @Test fun noTriggerOrNoTime_returnsNull() {
        assertThat(due("Discussed the invoice, he will pay tomorrow")).isNull()
        assertThat(due("Need to call him about the car")).isNull()
        assertThat(due("")).isNull()
    }

    @Test fun onlyTheTriggerSentenceCounts() {
        val r = NoteExtractor.extract("Meeting was at 3. Call her back on Monday.", now)!!
        assertThat(Instant.ofEpochMilli(r.dueAt).atZone(zone).hour).isEqualTo(10)
        assertThat(r.phrase).isEqualTo("call her back on monday")
    }

    @Test fun dictatedTimes() {
        val pm = due("Call him tomorrow at 9 p.m. about the order")!!
        assertThat(pm.hour).isEqualTo(21)
        val dot = due("call back tomorrow at 5.30 pm")!!
        assertThat(dot.hour).isEqualTo(17); assertThat(dot.minute).isEqualTo(30)
        val bare = due("call her tomorrow 6 pm")!!
        assertThat(bare.hour).isEqualTo(18)
        assertThat(due("call back friday 11:15")!!.minute).isEqualTo(15)
        assertThat(due("call me tomorrow at 8 o'clock")!!.hour).isEqualTo(8)
    }
}
