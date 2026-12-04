package com.gitdailer.domain.memory

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class DateResolverTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    // Wednesday 4 December 2026, 11:00 IST: the moment of the conversation.
    private val anchor = ZonedDateTime.of(2026, 12, 2, 11, 0, 0, 0, zone)
    private fun at(ms: Long?) = Instant.ofEpochMilli(ms!!).atZone(zone)

    @Test fun tomorrowWithTime() {
        val r = DateResolver.resolve("I'll send the quotation tomorrow at 5 pm", anchor)!!
        assertThat(at(r.atMillis).toLocalDate().toString()).isEqualTo("2026-12-03")
        assertThat(at(r.atMillis).hour).isEqualTo(17)
        assertThat(r.timeGiven).isTrue()
        assertThat(r.ambiguous).isFalse()
    }

    @Test fun resolvesAgainstConversationNotNow() {
        val old = ZonedDateTime.of(2026, 1, 10, 9, 0, 0, 0, zone)
        val r = DateResolver.resolve("send it tomorrow", old)!!
        assertThat(at(r.atMillis).toLocalDate().toString()).isEqualTo("2026-01-11")
    }

    @Test fun kalWithFutureVerbIsTomorrow() {
        val r = DateResolver.resolve("main kal bhej dunga", anchor)!!
        assertThat(r.ambiguous).isFalse()
        assertThat(at(r.atMillis).toLocalDate().toString()).isEqualTo("2026-12-03")
    }

    @Test fun kalAloneIsAmbiguous() {
        val r = DateResolver.resolve("kal ka meeting", anchor)!!
        assertThat(r.ambiguous).isTrue()
    }

    @Test fun kalWithPastVerbIsNotADueDate() {
        assertThat(DateResolver.resolve("kal maine bheja tha", anchor)).isNull()
    }

    @Test fun yesterdayIsNotADueDate() {
        assertThat(DateResolver.resolve("I sent it yesterday", anchor)).isNull()
    }

    @Test fun hindiWeekdayAndEvening() {
        val r = DateResolver.resolve("shukravaar ko shaam 6 baje call karna", anchor)!!
        val d = at(r.atMillis)
        assertThat(d.dayOfWeek.toString()).isEqualTo("FRIDAY")
        assertThat(d.hour).isEqualTo(18)
    }

    @Test fun nextFridayEarlyInWeekIsAmbiguous() {
        assertThat(DateResolver.resolve("let's meet next Friday", anchor)!!.ambiguous).isTrue()
    }

    @Test fun explicitDayMonth() {
        val r = DateResolver.resolve("payment by 15 December", anchor)!!
        assertThat(at(r.atMillis).toLocalDate().toString()).isEqualTo("2026-12-15")
        assertThat(r.timeGiven).isFalse()
        assertThat(at(r.atMillis).hour).isEqualTo(10)
    }

    @Test fun pastMonthRollsToNextYear() {
        val r = DateResolver.resolve("renewal on 3 March", anchor)!!
        assertThat(at(r.atMillis).year).isEqualTo(2027)
    }

    @Test fun inTwoDaysAndDoDinMein() {
        assertThat(at(DateResolver.resolve("in 2 days", anchor)!!.atMillis).dayOfMonth).isEqualTo(4)
        assertThat(at(DateResolver.resolve("do din mein kar dunga", anchor)!!.atMillis).dayOfMonth).isEqualTo(4)
    }

    @Test fun inAnHour() {
        val r = DateResolver.resolve("I'll call you back in an hour", anchor)!!
        assertThat(at(r.atMillis).hour).isEqualTo(12)
    }

    @Test fun bareTimeNeedsAFutureVerb() {
        assertThat(DateResolver.resolve("it was 5 pm", anchor)).isNull()
        val r = DateResolver.resolve("I will call at 5", anchor)!!
        assertThat(at(r.atMillis).hour).isEqualTo(17)
        assertThat(at(r.atMillis).dayOfMonth).isEqualTo(2)
    }

    @Test fun rangesAreNotDates() {
        assertThat(DateResolver.resolve("it takes 5-6 days", anchor)).isNull()
    }

    @Test fun devanagari() {
        val r = DateResolver.resolve("मैं परसों भेज दूंगा", anchor)!!
        assertThat(at(r.atMillis).dayOfMonth).isEqualTo(4)
    }
}
