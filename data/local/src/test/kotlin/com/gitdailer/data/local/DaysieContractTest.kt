package com.gitdailer.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class DaysieContractTest {
    @Test fun readsStatus() {
        val s = DaysieContract.status(mapOf("state" to "leave", "label" to null, "until_date" to "2026-12-24", "back_on_date" to "2026-12-28", "source" to "pocketcal"))
        assertThat(s).isEqualTo(DaysieContract.Status("leave", null, LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 28), "pocketcal"))
        assertThat(s!!.away).isTrue()
    }

    @Test fun holidayKeepsItsLabelOtherStatesDropIt() {
        assertThat(DaysieContract.status(mapOf("state" to "holiday", "label" to "Christmas"))?.label).isEqualTo("Christmas")
        assertThat(DaysieContract.status(mapOf("state" to "travel", "label" to "Secret trip"))?.label).isNull()
    }

    @Test fun statusIsTolerant() {
        val working = DaysieContract.status(mapOf("state" to "working", "until_date" to null, "back_on_date" to null))
        assertThat(working).isEqualTo(DaysieContract.Status("working", null, null, null, "pocketcal"))
        assertThat(working!!.away).isFalse()
        assertThat(DaysieContract.status(mapOf("state" to "WEEKEND"))?.state).isEqualTo("weekend")
        assertThat(DaysieContract.status(mapOf("state" to "leave", "until_date" to "soon", "back_on_date" to 5L))?.until).isNull()
        assertThat(DaysieContract.status(mapOf("state" to "sabbatical"))).isNull() // unknown to v1
        assertThat(DaysieContract.status(mapOf("label" to "x"))).isNull()
        assertThat(DaysieContract.status(emptyMap())).isNull()
    }

    @Test fun readsOccasions() {
        val o = DaysieContract.occasion(mapOf("name" to "Rahul", "date" to "2026-12-22", "kind" to "birthday", "years" to 30L, "source" to "pocketcal"))
        assertThat(o).isEqualTo(DaysieContract.Occasion("Rahul", LocalDate.of(2026, 12, 22), "birthday", 30, "pocketcal"))
        assertThat(DaysieContract.occasion(mapOf("name" to "Asha & Vikram", "date" to "2026-12-25", "kind" to "anniversary", "years" to null))?.years).isNull()
        assertThat(DaysieContract.occasion(mapOf("name" to "X", "date" to "2026-12-25", "kind" to "anniversary", "years" to "7"))?.years).isEqualTo(7)
    }

    @Test fun badOccasionsAreDropped() {
        assertThat(DaysieContract.occasion(mapOf("date" to "2026-12-22", "kind" to "birthday"))).isNull()
        assertThat(DaysieContract.occasion(mapOf("name" to " ", "date" to "2026-12-22", "kind" to "birthday"))).isNull()
        assertThat(DaysieContract.occasion(mapOf("name" to "R", "date" to "22/12", "kind" to "birthday"))).isNull()
        assertThat(DaysieContract.occasion(mapOf("name" to "R", "date" to "2026-12-22", "kind" to "wedding"))).isNull()
        assertThat(DaysieContract.occasion(mapOf("name" to "R", "date" to "2026-12-22"))).isNull()
    }

    @Test fun versionAndDays() {
        assertThat(DaysieContract.version(mapOf("version" to 1L))).isEqualTo(1)
        assertThat(DaysieContract.version(emptyMap())).isNull()
        assertThat(DaysieContract.days(0)).isEqualTo(1)
        assertThat(DaysieContract.days(90)).isEqualTo(31)
        assertThat(DaysieContract.days(7)).isEqualTo(7)
    }

    private val release = TrustedSigners.bytes(DaysieSigners.RELEASE)
    private val upload = TrustedSigners.bytes(TrustedSigners.SHARED_UPLOAD)
    private val stranger = ByteArray(32) { 1 }

    @Test fun trustFailsClosed() {
        assertThat(release).hasLength(32)
        assertThat(DaysieContract.trusted(true) { it.contentEquals(release) }).isTrue()
        assertThat(DaysieContract.trusted(true) { it.contentEquals(upload) }).isTrue() // a test build
        assertThat(DaysieContract.trusted(true) { it.contentEquals(stranger) }).isFalse() // a fake Daysie
        assertThat(DaysieContract.trusted(true) { false }).isFalse() // no signature we know
        assertThat(DaysieContract.trusted(false) { true }).isFalse() // not installed
        assertThat(DaysieContract.trusted(true) { error("boom") }).isFalse()
    }

    @Test fun allowListIsTheFourKnownPins() {
        assertThat(DaysieSigners.PINS).containsExactly(DaysieSigners.RELEASE, TrustedSigners.SHARED_UPLOAD, DaysieSigners.PLAY, DaysieSigners.PLAY_V32)
        assertThat(DaysieSigners.RELEASE).isEqualTo("E1:8E:33:4F:47:F1:5E:A6:5D:3E:45:A7:59:13:1D:AA:31:57:98:9A:22:10:01:2E:43:90:D7:53:0E:3A:64:7B")
        assertThat(TrustedSigners.SHARED_UPLOAD).isEqualTo("3D:EA:A3:46:9E:B1:8A:3E:4C:B1:1A:6B:FD:AF:A9:E1:4F:5B:03:10:58:DA:CF:D0:E0:E6:AE:78:73:E7:0B:73")
        // Every pin that is filled in is a real SHA-256 fingerprint; the Play one may still be empty.
        DaysieSigners.PINS.filter { it.isNotBlank() }.forEach { assertThat(TrustedSigners.bytes(it)).hasLength(32) }
    }

    /** The key Google Play signs Daysie with (PC, 27 Dec 2026): a Play install of Daysie is trusted, a stranger is not. */
    @Test fun daysieFromGooglePlayIsTrusted() {
        assertThat(DaysieSigners.PLAY).isEqualTo("D6:85:39:96:76:29:FF:B9:E8:FC:53:66:52:00:E7:45:D3:81:89:7E:4D:EA:28:68:EA:FE:53:06:CD:69:D0:61")
        val play = TrustedSigners.bytes(DaysieSigners.PLAY)
        assertThat(play).hasLength(32)
        assertThat(DaysieSigners.matches(DaysieSigners.PINS) { it.contentEquals(play) }).isTrue()
        assertThat(DaysieContract.trusted(installed = true) { it.contentEquals(play) }).isTrue()
        assertThat(DaysieContract.trusted(installed = true) { it.contentEquals(stranger) }).isFalse()
    }

    @Test fun allowListMatchAndNoMatch() {
        val pins = listOf(DaysieSigners.RELEASE, TrustedSigners.SHARED_UPLOAD)
        assertThat(DaysieSigners.matches(pins) { it.contentEquals(release) }).isTrue()
        assertThat(DaysieSigners.matches(pins) { it.contentEquals(upload) }).isTrue()
        assertThat(DaysieSigners.matches(pins) { it.contentEquals(stranger) }).isFalse()
        assertThat(DaysieSigners.matches(pins) { it.contentEquals(TrustedSigners.bytes(TrustedSigners.KOVE_PLAY)) }).isFalse()
        assertThat(DaysieSigners.matches(emptyList()) { true }).isFalse()
        assertThat(DaysieSigners.matches(pins) { error("boom") }).isFalse()
    }

    @Test fun emptyPlaceholderIsIgnored() {
        val asked = ArrayList<ByteArray>()
        // Even a package manager that says yes to everything is never asked about the empty pin.
        assertThat(DaysieSigners.matches(listOf("", "   ")) { asked += it; true }).isFalse()
        assertThat(asked).isEmpty()
        assertThat(DaysieSigners.bytesOrNull("")).isNull()
        // An all-zero digest (what an empty pin could wrongly turn into) matches nothing in the real list.
        assertThat(DaysieSigners.matches(DaysieSigners.PINS) { it.all { b -> b == 0.toByte() } }).isFalse()
        // A malformed pin is skipped too, and the good one after it still counts.
        assertThat(DaysieSigners.matches(listOf("not a fingerprint", "E1:8E", DaysieSigners.RELEASE)) { it.contentEquals(release) }).isTrue()
        assertThat(DaysieSigners.matches(listOf("not a fingerprint", "E1:8E")) { true }).isFalse()
    }

    @Test fun pinFormattingCaseAndColons() {
        val plainLower = DaysieSigners.RELEASE.replace(":", "").lowercase()
        assertThat(plainLower).hasLength(64)
        assertThat(DaysieSigners.bytesOrNull(plainLower)).isEqualTo(release)
        assertThat(DaysieSigners.bytesOrNull(DaysieSigners.RELEASE.lowercase())).isEqualTo(release)
        assertThat(DaysieSigners.bytesOrNull("  " + DaysieSigners.RELEASE + "\n")).isEqualTo(release)
        assertThat(DaysieSigners.matches(listOf(plainLower)) { it.contentEquals(release) }).isTrue()
        assertThat(DaysieSigners.matches(listOf(plainLower)) { it.contentEquals(upload) }).isFalse()
    }

    private val today = LocalDate.of(2026, 12, 26)
    private fun occ(name: String, inDays: Long, kind: String = "birthday", years: Int? = null) = DaysieContract.Occasion(name, today.plusDays(inDays), kind, years, "pocketcal")
    private val rahul = DaysieContract.Callable("Rahul Sharma", "+919800000001", "k1")
    private val asha = DaysieContract.Callable("Asha", "+919800000002", "k2")

    @Test fun suggestsTheContactWithExactlyThatName() {
        assertThat(DaysieContract.suggestion(listOf(occ("Rahul Sharma", 0, years = 30)), listOf(rahul, asha), today))
            .isEqualTo(DaysieContract.Suggestion("Rahul Sharma", "+919800000001", "k1", "birthday", 30, 0))
        // Letter case and extra spaces aside; the contact's own spelling is shown.
        assertThat(DaysieContract.suggestion(listOf(occ("  rahul   SHARMA ", 1)), listOf(rahul), today))
            .isEqualTo(DaysieContract.Suggestion("Rahul Sharma", "+919800000001", "k1", "birthday", null, 1))
        assertThat(DaysieContract.suggestion(listOf(occ("Asha", 0, "anniversary", 0)), listOf(asha), today)?.years).isNull()
    }

    @Test fun noContactNoSuggestion() {
        assertThat(DaysieContract.suggestion(listOf(occ("Rahul", 0)), listOf(rahul), today)).isNull() // part of a name is not a match
        assertThat(DaysieContract.suggestion(listOf(occ("Rahul Sharma's birthday", 0)), listOf(rahul), today)).isNull()
        assertThat(DaysieContract.suggestion(listOf(occ("Asha", 0)), emptyList(), today)).isNull()
        assertThat(DaysieContract.suggestion(emptyList(), listOf(rahul), today)).isNull()
        // A contact without a number cannot be called.
        assertThat(DaysieContract.suggestion(listOf(occ("Asha", 0)), listOf(asha.copy(number = " ")), today)).isNull()
        // Two different contacts with that name: no guessing. The same contact listed twice is fine.
        assertThat(DaysieContract.suggestion(listOf(occ("Asha", 0)), listOf(asha, asha.copy(number = "+91981", lookupKey = "k9")), today)).isNull()
        assertThat(DaysieContract.suggestion(listOf(occ("Asha", 0)), listOf(asha, asha), today)?.lookupKey).isEqualTo("k2")
    }

    @Test fun onlyTodayOrTomorrowAndTodayFirst() {
        assertThat(DaysieContract.suggestion(listOf(occ("Asha", 2)), listOf(asha), today)).isNull()
        assertThat(DaysieContract.suggestion(listOf(occ("Asha", -1)), listOf(asha), today)).isNull()
        val both = listOf(occ("Asha", 1), occ("Rahul Sharma", 0, "anniversary"))
        assertThat(DaysieContract.suggestion(both, listOf(rahul, asha), today)?.name).isEqualTo("Rahul Sharma")
        // Same day: the birthday comes before the anniversary.
        val sameDay = listOf(occ("Rahul Sharma", 0, "anniversary"), occ("Asha", 0))
        assertThat(DaysieContract.suggestion(sameDay, listOf(rahul, asha), today)?.name).isEqualTo("Asha")
        // An unmatched occasion today does not hide a matched one tomorrow.
        assertThat(DaysieContract.suggestion(listOf(occ("Nobody", 0), occ("Asha", 1)), listOf(asha), today)?.inDays).isEqualTo(1)
    }

    @Test fun skipsABirthdayThePhoneAlreadyShows() {
        assertThat(DaysieContract.suggestion(listOf(occ("Asha", 0)), listOf(asha), today, skipLookupKeys = setOf("k2"))).isNull()
        assertThat(DaysieContract.suggestion(listOf(occ("Asha", 0, "anniversary")), listOf(asha), today, skipLookupKeys = setOf("k2"))?.kind).isEqualTo("anniversary")
        assertThat(DaysieContract.suggestion(listOf(occ("Asha", 0), occ("Rahul Sharma", 1)), listOf(asha, rahul), today, skipLookupKeys = setOf("k2"))?.name).isEqualTo("Rahul Sharma")
    }

    /** Play signs Daysie with two keys: V3.0 (Android 16 and older) and V3.2 (Android 17+). Either is trusted, a stranger is not. */
    @Test fun daysieFromPlayIsTrustedWithEitherKey() {
        assertThat(DaysieSigners.PLAY_V32).isEqualTo("C7:53:ED:1A:E6:FE:09:D1:FB:CF:06:CD:02:AF:27:94:4D:E4:F9:0F:3E:67:5A:AF:42:18:BE:51:B6:E4:AA:86")
        listOf(DaysieSigners.PLAY, DaysieSigners.PLAY_V32).forEach { pin ->
            val key = TrustedSigners.bytes(pin)
            assertThat(DaysieContract.trusted(installed = true) { it.contentEquals(key) }).isTrue()
            assertThat(DaysieContract.trusted(installed = false) { it.contentEquals(key) }).isFalse()
        }
        assertThat(DaysieContract.trusted(installed = true) { it.contentEquals(stranger) }).isFalse()
        assertThat(DaysieContract.trusted(installed = true) { it.contentEquals(TrustedSigners.bytes(TrustedSigners.KOVE_PLAY_LEGACY)) }).isFalse()
    }
}
