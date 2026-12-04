package com.gitdailer.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProStatusTest {
    private val day = 24L * 60 * 60 * 1000
    private val start = 1_000_000_000_000L

    @Test fun alwaysProIn100() {
        assertThat(ProStatus.ENFORCED).isFalse()
        assertThat(ProStatus.isPro(null, start)).isTrue()
        assertThat(ProStatus.isPro(start, start + 400 * day)).isTrue()
    }

    @Test fun freeYearWhenEnforced() {
        assertThat(ProStatus.isPro(start, start + 364 * day, enforced = true)).isTrue()
        assertThat(ProStatus.isPro(start, start + 365 * day, enforced = true)).isFalse()
        assertThat(ProStatus.isPro(start, start + 500 * day, purchased = true, enforced = true)).isTrue()
        assertThat(ProStatus.isPro(null, start, enforced = true)).isFalse()
    }

    @Test fun earliestWins() {
        assertThat(ProStatus.earliest(null, start)).isEqualTo(start)
        assertThat(ProStatus.earliest(start, start + day)).isEqualTo(start)
        assertThat(ProStatus.earliest(start + day, start)).isEqualTo(start)
        assertThat(ProStatus.earliest(start, null)).isEqualTo(start)
        assertThat(ProStatus.earliest(start, 0)).isEqualTo(start)
    }
}
