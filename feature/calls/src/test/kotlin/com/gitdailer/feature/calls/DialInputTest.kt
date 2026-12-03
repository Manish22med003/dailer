package com.gitdailer.feature.calls

import com.gitdailer.feature.calls.keypad.DialInput
import com.gitdailer.feature.calls.keypad.Frecency
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DialInputTest {
    @Test fun appendAndBackspace() {
        assertThat(DialInput.append("12", '3')).isEqualTo("123")
        assertThat(DialInput.backspace("123")).isEqualTo("12")
        assertThat(DialInput.backspace("")).isEqualTo("")
        assertThat(DialInput.append("1".repeat(64), '2')).hasLength(64)
    }

    @Test fun paste() {
        assertThat(DialInput.sanitizePaste("+91 (987) 654-3210")).isEqualTo("+919876543210")
        assertThat(DialInput.sanitizePaste("Call 1-800-FLOWERS now")).isEqualTo("18003569377")
        assertThat(DialInput.sanitizePaste("12+34")).isEqualTo("1234")
        assertThat(DialInput.sanitizePaste("hello")).isEmpty()
        assertThat(DialInput.sanitizePaste("555,1234;9")).isEqualTo("555,1234;9")
    }

    @Test fun codes() {
        assertThat(DialInput.secretCode("*#*#4636#*#*")).isEqualTo("4636")
        assertThat(DialInput.secretCode("*#*#4636#*#")).isNull()
        assertThat(DialInput.isMmi("*#06#")).isTrue()
        assertThat(DialInput.isMmi("*123#")).isTrue()
        assertThat(DialInput.isMmi("123#")).isFalse()
        assertThat(DialInput.isMmi("*1")).isFalse()
    }

    @Test fun frecency() {
        val now = 100L * 86_400_000
        val recent = Frecency.score(listOf(now, now - 86_400_000), now)
        val old = Frecency.score(listOf(now - 60L * 86_400_000, now - 61L * 86_400_000), now)
        assertThat(recent).isGreaterThan(old)
        assertThat(Frecency.score(listOf(now - 14L * 86_400_000), now)).isWithin(1e-9).of(0.5)
        assertThat(Frecency.boost(1000.0, true)).isAtMost(1.0)
        assertThat(Frecency.boost(0.0, false)).isEqualTo(0.0)
    }
}
