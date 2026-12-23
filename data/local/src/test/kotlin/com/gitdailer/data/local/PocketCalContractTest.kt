package com.gitdailer.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class PocketCalContractTest {
    @Test fun readsStatus() {
        val s = PocketCalContract.status(mapOf("state" to "leave", "label" to null, "until_date" to "2026-12-24", "back_on_date" to "2026-12-28", "source" to "pocketcal"))
        assertThat(s).isEqualTo(PocketCalContract.Status("leave", null, LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 28), "pocketcal"))
        assertThat(s!!.away).isTrue()
    }

    @Test fun holidayKeepsItsLabelOtherStatesDropIt() {
        assertThat(PocketCalContract.status(mapOf("state" to "holiday", "label" to "Christmas"))?.label).isEqualTo("Christmas")
        assertThat(PocketCalContract.status(mapOf("state" to "travel", "label" to "Secret trip"))?.label).isNull()
    }

    @Test fun statusIsTolerant() {
        val working = PocketCalContract.status(mapOf("state" to "working", "until_date" to null, "back_on_date" to null))
        assertThat(working).isEqualTo(PocketCalContract.Status("working", null, null, null, "pocketcal"))
        assertThat(working!!.away).isFalse()
        assertThat(PocketCalContract.status(mapOf("state" to "WEEKEND"))?.state).isEqualTo("weekend")
        assertThat(PocketCalContract.status(mapOf("state" to "leave", "until_date" to "soon", "back_on_date" to 5L))?.until).isNull()
        assertThat(PocketCalContract.status(mapOf("state" to "sabbatical"))).isNull() // unknown to v1
        assertThat(PocketCalContract.status(mapOf("label" to "x"))).isNull()
        assertThat(PocketCalContract.status(emptyMap())).isNull()
    }

    @Test fun readsOccasions() {
        val o = PocketCalContract.occasion(mapOf("name" to "Rahul", "date" to "2026-12-22", "kind" to "birthday", "years" to 30L, "source" to "pocketcal"))
        assertThat(o).isEqualTo(PocketCalContract.Occasion("Rahul", LocalDate.of(2026, 12, 22), "birthday", 30, "pocketcal"))
        assertThat(PocketCalContract.occasion(mapOf("name" to "Asha & Vikram", "date" to "2026-12-25", "kind" to "anniversary", "years" to null))?.years).isNull()
        assertThat(PocketCalContract.occasion(mapOf("name" to "X", "date" to "2026-12-25", "kind" to "anniversary", "years" to "7"))?.years).isEqualTo(7)
    }

    @Test fun badOccasionsAreDropped() {
        assertThat(PocketCalContract.occasion(mapOf("date" to "2026-12-22", "kind" to "birthday"))).isNull()
        assertThat(PocketCalContract.occasion(mapOf("name" to " ", "date" to "2026-12-22", "kind" to "birthday"))).isNull()
        assertThat(PocketCalContract.occasion(mapOf("name" to "R", "date" to "22/12", "kind" to "birthday"))).isNull()
        assertThat(PocketCalContract.occasion(mapOf("name" to "R", "date" to "2026-12-22", "kind" to "wedding"))).isNull()
        assertThat(PocketCalContract.occasion(mapOf("name" to "R", "date" to "2026-12-22"))).isNull()
    }

    @Test fun versionAndDays() {
        assertThat(PocketCalContract.version(mapOf("version" to 1L))).isEqualTo(1)
        assertThat(PocketCalContract.version(emptyMap())).isNull()
        assertThat(PocketCalContract.days(0)).isEqualTo(1)
        assertThat(PocketCalContract.days(90)).isEqualTo(31)
        assertThat(PocketCalContract.days(7)).isEqualTo(7)
    }

    @Test fun trustFailsClosed() {
        val release = TrustedSigners.bytes(PocketCalContract.RELEASE_CERT)
        assertThat(release).hasLength(32)
        assertThat(PocketCalContract.trusted(true) { it.contentEquals(release) }).isTrue()
        assertThat(PocketCalContract.trusted(true) { it.contentEquals(ByteArray(32) { 1 }) }).isFalse() // fake PocketCal
        assertThat(PocketCalContract.trusted(true) { it.contentEquals(TrustedSigners.bytes(TrustedSigners.SHARED_UPLOAD)) }).isFalse()
        assertThat(PocketCalContract.trusted(false) { true }).isFalse() // not installed
        assertThat(PocketCalContract.trusted(true) { error("boom") }).isFalse()
    }
}
