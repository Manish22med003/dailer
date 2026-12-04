package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class CallsWrappedTest {
    private fun at(y: Int, m: Int, d: Int, h: Int) = LocalDate.of(y, m, d).atTime(h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun c(t: Long, key: String, secs: Long, type: CallType = CallType.OUTGOING) = StatCall(t, key, key.uppercase(), "+1$key", type, secs)

    @Test fun summary() {
        val calls = buildList {
            repeat(6) { add(c(at(2026, 3, 2, 19), "mum", 600)) }          // busiest day, top by minutes
            add(c(at(2026, 5, 1, 9), "bob", 3600))                          // longest call
            repeat(4) { add(c(at(2026, 6, it + 1, 19), "ann", 60)) }
            add(c(at(2026, 7, 1, 8), "x", 0, CallType.MISSED))
            add(c(at(2025, 7, 1, 8), "ann", 60))                            // known before 2026
        }
        val w = CallsWrapped.build(calls, 2026, ZoneOffset.UTC)!!
        assertThat(w.calls).isEqualTo(12)
        assertThat(w.topPerson?.key).isEqualTo("mum")
        assertThat(w.longestWith).isEqualTo("BOB")
        assertThat(w.busiestDay).isEqualTo(LocalDate.of(2026, 3, 2))
        assertThat(w.peakHour).isEqualTo(19)
        assertThat(w.missed).isEqualTo(1)
        assertThat(w.newPeople).isEqualTo(2) // mum, bob (ann called in 2025)
    }

    @Test fun tooFewCalls() {
        assertThat(CallsWrapped.build(listOf(c(at(2026, 1, 1, 1), "a", 10)), 2026, ZoneOffset.UTC)).isNull()
    }
}
