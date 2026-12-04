package com.gitdailer.core.phonenumber

import com.gitdailer.core.phonenumber.IndiaCallerSeries.Kind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class IndiaCallerSeriesTest {
    @Test fun series() {
        assertThat(IndiaCallerSeries.classify("+91 140 123 4567")).isEqualTo(Kind.TELEMARKETING)
        assertThat(IndiaCallerSeries.classify("01401234567")).isEqualTo(Kind.TELEMARKETING)
        assertThat(IndiaCallerSeries.classify("1600123456")).isEqualTo(Kind.REGISTERED_SERVICE)
        assertThat(IndiaCallerSeries.classify("+911600123456")).isEqualTo(Kind.REGISTERED_SERVICE)
        assertThat(IndiaCallerSeries.classify("+91 98765 43210")).isNull()
        assertThat(IndiaCallerSeries.classify("+1 140 555 0100")).isNull()
    }
}
