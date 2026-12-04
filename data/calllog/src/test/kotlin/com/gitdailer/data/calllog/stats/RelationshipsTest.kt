package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class RelationshipsTest {
    private val day = 86_400_000L
    private val now = ZonedDateTime.of(2026, 12, 4, 12, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
    private fun e(number: String, date: Long, dur: Long = 120, type: CallType = CallType.OUTGOING, name: String? = null) =
        CallLogEntry(date, number, null, type, date, dur, NumberPresentation.ALLOWED, null, null, name, null, null, null, null, false, true, false, false, false, null)

    @Test fun weeklyFriendSilentForAMonthIsNudged() {
        val mum = (5..12).map { w -> e("+91 98765 43210", now - (w * 7) * day, name = "Mum") } // weekly, last 5 weeks ago
        val daily = (0..20).map { d -> e("+91 90000 11111", now - d * day) } // still talking
        val rare = listOf(e("+91 91111 22222", now - 100 * day), e("+91 91111 22222", now - 200 * day))
        val out = Relationships.keepInTouch(mum + daily + rare, now)
        assertThat(out.map { it.name }).containsExactly("Mum")
        assertThat(out.single().usualGapDays).isEqualTo(7)
        assertThat(out.single().daysSince).isEqualTo(35)
    }

    @Test fun missedAndShortCallsDontCount() {
        val calls = (5..12).map { w -> e("+91 98765 43210", now - (w * 7) * day, dur = 5) } +
            (5..12).map { w -> e("+91 98765 43211", now - (w * 7) * day, dur = 0, type = CallType.MISSED) }
        assertThat(Relationships.keepInTouch(calls, now)).isEmpty()
    }

    @Test fun bestTimeEvenings() {
        val evenings = (1..6).map { d -> e("+1", ZonedDateTime.of(2026, 11, d, 19, 15, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()) }
        val oneMorning = e("+1", ZonedDateTime.of(2026, 11, 10, 9, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli())
        val b = Relationships.bestTime(evenings + oneMorning, ZoneOffset.UTC)!!
        assertThat(b.startHour).isAnyOf(18, 19)
        assertThat(b.conversations).isEqualTo(6)
    }

    @Test fun bestTimeNeedsEnoughCalls() {
        assertThat(Relationships.bestTime(listOf(e("+1", now), e("+1", now - day)), ZoneOffset.UTC)).isNull()
    }
}
