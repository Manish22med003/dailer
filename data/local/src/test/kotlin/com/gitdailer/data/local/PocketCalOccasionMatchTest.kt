package com.gitdailer.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class PocketCalOccasionMatchTest {
    private fun o(name: String, date: String, kind: String = "birthday") = PocketCalContract.Occasion(name, LocalDate.parse(date), kind, null, "pocketcal")

    @Test fun sameNameIgnoringCaseAndSpaces() {
        val m = PocketCalContract.matchOccasions(listOf("Rahul Sharma", "Mom"), listOf(o("  rahul   SHARMA ", "2027-01-05")))
        assertThat(m.keys).containsExactly("Rahul Sharma")
        assertThat(m["Rahul Sharma"]!!.date).isEqualTo(LocalDate.parse("2027-01-05"))
    }

    @Test fun aFirstNameAloneIsNotAMatch() {
        assertThat(PocketCalContract.matchOccasions(listOf("Rahul"), listOf(o("Rahul Sharma", "2027-01-05")))).isEmpty()
    }

    @Test fun theSoonestOccasionWins() {
        val m = PocketCalContract.matchOccasions(listOf("Mom"), listOf(o("Mom", "2027-01-20", "anniversary"), o("Mom", "2027-01-03")))
        assertThat(m["Mom"]!!.kind).isEqualTo("birthday")
    }
}
