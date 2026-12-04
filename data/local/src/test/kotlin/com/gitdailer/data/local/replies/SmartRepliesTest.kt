package com.gitdailer.data.local.replies

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class SmartRepliesTest {
    private val zone = ZoneId.of("UTC")
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, 4, h, m, 0, 0, zone)
    private fun ctx(now: ZonedDateTime, events: List<BusyEvent> = emptyList(), attempts: Int = 1) = ReplyContext(now, events, attempts, locale = Locale.US)
    private fun hm(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).let { it.hour to it.minute }

    @Test fun inMeeting_saysUntilAndRemindsAfter() {
        val r = SmartReplies.suggest(ctx(at(14, 10), listOf(BusyEvent(at(14), at(15, 30)))))
        val m = r.first { it.kind == SmartReply.Kind.MEETING }
        assertThat(m.text).contains("until 3:30 PM")
        assertThat(hm(m.remindAt!!)).isEqualTo(15 to 35)
        assertThat(r.none { it.kind == SmartReply.Kind.LATER_TIME }).isTrue()
    }

    @Test fun backToBackMeetingsChain() {
        val r = SmartReplies.suggest(ctx(at(14, 10), listOf(BusyEvent(at(14), at(15)), BusyEvent(at(15), at(16)))))
        assertThat(r.first().text).contains("until 4:00 PM")
    }

    @Test fun meetingSoon() {
        val r = SmartReplies.suggest(ctx(at(13, 55), listOf(BusyEvent(at(14), at(14, 45)))))
        assertThat(r.map { it.kind }).contains(SmartReply.Kind.SOON_MEETING)
    }

    @Test fun allDayEventsIgnored() {
        val r = SmartReplies.suggest(ctx(at(11), listOf(BusyEvent(at(0), at(23, 59), allDay = true))))
        assertThat(r.map { it.kind }).containsExactly(SmartReply.Kind.LATER_TIME)
    }

    @Test fun laterTimeRoundsToQuarterHour() {
        val r = SmartReplies.suggest(ctx(at(16, 7))).single()
        assertThat(r.text).contains("4:45 PM")
        assertThat(hm(r.remindAt!!)).isEqualTo(16 to 45)
    }

    @Test fun lateNight_remindsNextMorning() {
        val r = SmartReplies.suggest(ctx(at(23, 20)))
        val late = r.single { it.kind == SmartReply.Kind.LATE }
        assertThat(Instant.ofEpochMilli(late.remindAt!!).atZone(zone).dayOfMonth).isEqualTo(5)
        assertThat(hm(late.remindAt!!)).isEqualTo(9 to 0)
    }

    @Test fun repeatCaller_firstSuggestionAsksIfUrgent() {
        val r = SmartReplies.suggest(ctx(at(10), attempts = 3))
        assertThat(r.first().kind).isEqualTo(SmartReply.Kind.URGENT)
        assertThat(r.first().remindAt).isNull()
    }

    @Test fun aiCleaning() {
        assertThat(SmartReplies.cleanAi("\"Driving now, will ring you soon.\"\n")).isEqualTo("Driving now, will ring you soon.")
        assertThat(SmartReplies.cleanAi("ok")).isNull()
        assertThat(SmartReplies.cleanAi("{\"text\": 1}")).isNull()
        assertThat(SmartReplies.cleanAi(null)).isNull()
    }
}
