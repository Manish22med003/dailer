package com.gitdailer.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NameMatchTest {
    private val amit = "SYK AO Amit kumar"

    @Test fun wordsInAnyOrderAndPartial() {
        assertThat(NameMatch.matches(amit, "syk amit")).isTrue()
        assertThat(NameMatch.matches(amit, "amit syk")).isTrue()
        assertThat(NameMatch.matches(amit, "ao kum")).isTrue()
        assertThat(NameMatch.matches(amit, "SYK  Amit  Kumar")).isTrue()
    }

    @Test fun everyWordMustMatch() {
        assertThat(NameMatch.matches(amit, "syk rahul")).isFalse()
        assertThat(NameMatch.matches(amit, "xyz")).isFalse()
    }

    @Test fun oldBehaviourKept() {
        assertThat(NameMatch.matches(amit, "amit")).isTrue()
        assertThat(NameMatch.matches(amit, "mit ku")).isTrue() // plain contains, as before
        assertThat(NameMatch.matches("Ángela Ruiz", "ange")).isTrue()
    }

    @Test fun punctuationSplitsWords() {
        assertThat(NameMatch.matches("Dr.Sharma (Clinic)", "sharma clinic")).isTrue()
        assertThat(NameMatch.matches("Ravi-Office", "office ravi")).isTrue()
    }

    @Test fun blankQueryMatches() { assertThat(NameMatch.matches(amit, "  ")).isTrue() }
}
