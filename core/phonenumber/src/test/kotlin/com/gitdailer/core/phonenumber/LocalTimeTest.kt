package com.gitdailer.core.phonenumber

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class LocalTimeTest {
    private val numbers = PhoneNumbers()
    private val now = Instant.parse("2026-12-04T20:30:00Z")

    @Test fun singleZoneCountry() {
        val t = numbers.localTime("+44 20 7946 0958", "IN", now)
        assertThat(t).isNotNull()
        assertThat(t!!.offset).isEqualTo(ZoneOffset.UTC)
        assertThat(t.hour).isEqualTo(20)
        val ind = numbers.localTime("+91 98765 43210", "GB", now)!!
        assertThat(ind.hour).isEqualTo(2) // 20:30 UTC = 02:00 IST
    }

    @Test fun ambiguousOrInvalidIsNull() {
        assertThat(numbers.localTime("12", "IN", now)).isNull()
    }
}
