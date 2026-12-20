package com.gitdailer.core.ai.heads

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** read_period bugs found in AI training (2026-12-20); the same fixes are in ml/dailer-heads/reference/guardrails.py. */
class ReadPeriodTest {
    private fun p(t: String) = HeadsGuardrails.readPeriod(t)

    @Test fun dayB4YesterdayIsTheDayBeforeYesterday() {
        assertThat(p("calls from day b4 yesterday")).isEqualTo("DAY" to -2)
        assertThat(p("calls from day before yesterday")).isEqualTo("DAY" to -2)
        assertThat(p("calls from yesterday")).isEqualTo("DAY" to -1)
    }

    @Test fun lastToLastWeekIsTheWeekBeforeLast() {
        assertThat(p("calls last to last week")).isEqualTo("WEEK" to -2)
        assertThat(p("calls last week")).isEqualTo("WEEK" to -1)
        assertThat(p("pichle se pichle hafte ki calls")).isEqualTo("WEEK" to -2)
    }

    @Test fun misspeltParsonIsTheDayBeforeYesterday() {
        for (w in listOf("parson", "parsoon", "parsun", "parso")) assertThat(p("$w kitni call aayi")).isEqualTo("DAY" to -2)
    }
}
