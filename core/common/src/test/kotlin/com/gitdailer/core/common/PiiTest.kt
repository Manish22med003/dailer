package com.gitdailer.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PiiTest {
    @Test fun `scrubs formatted and raw numbers`() {
        val out = Pii.scrub("call to +1 (415) 555-0100 failed, retry 4155550100 now; code 42")
        assertThat(out).doesNotContain("555")
        assertThat(out).doesNotContain("0100")
        assertThat(out).contains("code 42")
    }

    @Test fun `mask keeps two trailing digits`() {
        assertThat(Pii.mask("+44 20 7946 0958")).isEqualTo("**********58")
        assertThat(Pii.mask(null)).isEqualTo("<none>")
    }

    @Test fun `scrubbed throwable keeps type and stack`() {
        val t = IllegalStateException("bad number 0207 946 0958")
        val s = Pii.scrubThrowable(t)
        assertThat(s.message).contains("IllegalStateException")
        assertThat(s.message).doesNotContain("946")
        assertThat(s.stackTrace).isEqualTo(t.stackTrace)
    }
}
