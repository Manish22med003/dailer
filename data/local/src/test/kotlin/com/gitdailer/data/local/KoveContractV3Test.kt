package com.gitdailer.data.local

import com.gitdailer.core.model.CallType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Contract v3: `version`, `ask` (K2 "one ask") and `family` (K5). The v2 tests stay in [KoveContractTest]. */
class KoveContractV3Test {
    private val now = 1_000_000_000_000L
    private val day = 86_400_000L
    private val a = "+919800000001"
    private val b = "+919800000002"

    @Test fun pathsAndColumnsAreTheContract() {
        assertThat(KoveContract.VERSION).isEqualTo(3)
        assertThat(KoveContract.PATH).isEqualTo("recent")
        assertThat(KoveContract.COLUMNS).asList().containsExactly("number", "verdict", "reason_code", "at_ms", "source").inOrder() // v2, unchanged
        assertThat(KoveContract.PATH_VERSION).isEqualTo("version")
        assertThat(KoveContract.PATH_ASK).isEqualTo("ask")
        assertThat(KoveContract.PATH_FAMILY).isEqualTo("family")
        assertThat(KoveContract.VERSION_COLUMNS).asList().containsExactly("version")
        assertThat(KoveContract.ASK_COLUMNS).asList().containsExactly(
            "number", "last_at_ms", "last_direction", "count_in", "count_out", "count_missed", "talk_s", "verdict", "reason_code", "source",
        ).inOrder()
        assertThat(KoveContract.FAMILY_COLUMNS).asList().containsExactly(
            "enabled", "family_number", "unknown_callers", "scam_alert", "updated_at_ms", "source",
        ).inOrder()
        assertThat(KoveContract.OUR_AUTHORITY).isEqualTo("com.gitdailer.phone.recent_scam_contacts")
        assertThat(KoveContract.KOVE_AUTHORITY).isEqualTo("org.giantrock.kove.recent_scam_contacts")
    }

    @Test fun askQueryDefaultsAndLimits() {
        assertThat(KoveContract.parseAsk("$a,$b", null)).isEqualTo(KoveContract.AskQuery(listOf(a, b), 30))
        assertThat(KoveContract.parseAsk(a, "7").days).isEqualTo(7)
        assertThat(KoveContract.parseAsk(a, "9999").days).isEqualTo(365)
        assertThat(KoveContract.parseAsk(a, "0").days).isEqualTo(30)
        assertThat(KoveContract.parseAsk(a, "-3").days).isEqualTo(30)
        assertThat(KoveContract.parseAsk(a, "soon").days).isEqualTo(30)
        assertThat(KoveContract.parseAsk(null, null).numbers).isEmpty()
        assertThat(KoveContract.parseAsk("", "5").numbers).isEmpty()
    }

    @Test fun askQueryTakesAtMostTenE164Numbers() {
        val twelve = (10..21).map { "+9198000000$it" }
        assertThat(KoveContract.parseAsk(twelve.joinToString(","), null).numbers).isEqualTo(twelve.take(10))
        // Not numbers: dropped. Repeats: once. A "+" that arrived as a space (unescaped in the URI) is still the number.
        assertThat(KoveContract.parseAsk("$a, hello,12,$a, 919800000002,+91 98000 00003", null).numbers)
            .containsExactly(a, b, "+919800000003").inOrder()
    }

    @Test fun askRowsCountCallsInTheWindow() {
        val calls = listOf(
            KoveContract.AskCall("+91 98000 00001", now - 1 * day, CallType.OUTGOING, 120),
            KoveContract.AskCall("09800000001", now - 2 * day, CallType.INCOMING, 60),
            KoveContract.AskCall(a, now - 3 * day, CallType.MISSED, 0),
            KoveContract.AskCall(a, now - 4 * day, CallType.REJECTED, 0),
            KoveContract.AskCall(a, now - 40 * day, CallType.INCOMING, 900), // outside 30 days
            KoveContract.AskCall("+919811111111", now - day, CallType.INCOMING, 30), // not asked
        )
        val rows = KoveContract.askRows(KoveContract.AskQuery(listOf(a, b), 30), calls, emptyList(), now)
        // Nothing for b: no row.
        assertThat(rows).containsExactly(KoveContract.AskRow(a, now - 1 * day, "out", 1, 1, 2, 180, null, null, "dailer"))
        val wide = KoveContract.askRows(KoveContract.AskQuery(listOf(a), 365), calls, emptyList(), now).single()
        assertThat(wide.countIn).isEqualTo(2)
        assertThat(wide.talkS).isEqualTo(1080)
    }

    @Test fun askRowLastDirectionIsInForAMissedCall() {
        val rows = KoveContract.askRows(KoveContract.AskQuery(listOf(a), 30), listOf(KoveContract.AskCall(a, now - 5, CallType.MISSED, 0)), emptyList(), now)
        assertThat(rows.single().lastDirection).isEqualTo("in")
        assertThat(rows.single().countIn).isEqualTo(0)
        assertThat(rows.single().countMissed).isEqualTo(1)
    }

    @Test fun askRowCarriesTheNewestVerdictEvenWithoutCalls() {
        val verdicts = listOf(
            KoveContract.Row(b, KoveContract.BLOCKED, KoveContract.R_USER_BLOCKED, now - 9 * day, "dailer"),
            KoveContract.Row(b, KoveContract.SPAM, KoveContract.R_SPAM_SERIES, now - 60_000, "dailer"),
            KoveContract.Row("+919822222222", KoveContract.SCAM, KoveContract.R_SCAM_PATTERN, now - 60_000, "dailer"),
        )
        val rows = KoveContract.askRows(KoveContract.AskQuery(listOf(a, b), 30), emptyList(), verdicts, now)
        assertThat(rows).containsExactly(KoveContract.AskRow(b, null, null, 0, 0, 0, 0, "spam", KoveContract.R_SPAM_SERIES, "dailer"))
    }

    @Test fun readsKoveAskRow() {
        val r = KoveContract.askFromKove(mapOf(
            "number" to a, "last_at_ms" to 77L, "last_direction" to "in", "count_in" to 4L, "count_out" to 2L,
            "count_missed" to 0L, "talk_s" to 0L, "verdict" to "otp_recent", "reason_code" to "otp", "source" to "kove",
        ))
        assertThat(r).isEqualTo(KoveContract.AskRow(a, 77L, "in", 4, 2, 0, 0, "otp_recent", "otp", "kove"))
        // NULLs and missing columns are fine; unknown verdicts / directions read as none; no number: dropped.
        assertThat(KoveContract.askFromKove(mapOf("number" to a, "last_at_ms" to null, "verdict" to "weird", "last_direction" to "up")))
            .isEqualTo(KoveContract.AskRow(a, null, null, 0, 0, 0, 0, null, null, "kove"))
        assertThat(KoveContract.askFromKove(mapOf("last_at_ms" to 5L))).isNull()
    }

    @Test fun lastContactNewestWins() {
        fun kove(at: Long?) = KoveContract.AskRow(a, at, "in", 1, 0, 0, 0, null, null, "kove")
        // Kove's SMS is newer: it was a message.
        assertThat(KoveContract.newestContact(100L, listOf(kove(200L)))).isEqualTo(KoveContract.LastContact(200L, message = true))
        // Our call is newer, or the same moment: the call.
        assertThat(KoveContract.newestContact(300L, listOf(kove(200L)))).isEqualTo(KoveContract.LastContact(300L, message = false))
        assertThat(KoveContract.newestContact(200L, listOf(kove(200L)))).isEqualTo(KoveContract.LastContact(200L, message = false))
        // Several numbers of one contact: Kove's newest counts.
        assertThat(KoveContract.newestContact(100L, listOf(kove(150L), kove(250L), kove(null)))).isEqualTo(KoveContract.LastContact(250L, message = true))
        // One side only, or nothing.
        assertThat(KoveContract.newestContact(null, listOf(kove(50L)))).isEqualTo(KoveContract.LastContact(50L, message = true))
        assertThat(KoveContract.newestContact(100L, emptyList())).isEqualTo(KoveContract.LastContact(100L, message = false))
        assertThat(KoveContract.newestContact(null, listOf(kove(null)))).isNull()
    }

    @Test fun ourFamilyRow() {
        assertThat(KoveContract.ourFamilyRow(enabled = true, familyE164 = a, toAssistant = true, scamAlert = false, updatedAtMs = 9L))
            .isEqualTo(KoveContract.FamilyRow(true, a, "assistant", false, 9L, "dailer"))
        assertThat(KoveContract.ourFamilyRow(enabled = false, familyE164 = " ", toAssistant = false, scamAlert = true, updatedAtMs = 0L))
            .isEqualTo(KoveContract.FamilyRow(false, null, "silence", true, 0L, "dailer"))
    }

    @Test fun readsKoveFamilyRow() {
        val r = KoveContract.familyFromKove(mapOf(
            "enabled" to 1L, "family_number" to a, "unknown_callers" to "filter", "scam_alert" to 0L, "updated_at_ms" to 500L, "source" to "kove",
        ))
        assertThat(r).isEqualTo(KoveContract.FamilyRow(true, a, "filter", false, 500L, "kove"))
        // No time: cannot be compared, so it is not a row.
        assertThat(KoveContract.familyFromKove(mapOf("enabled" to 1L, "family_number" to a))).isNull()
        assertThat(KoveContract.familyFromKove(mapOf("enabled" to 0L, "family_number" to null, "updated_at_ms" to 5L))!!.familyNumber).isNull()
    }

    @Test fun familyNewerUpdatedAtWins() {
        fun kove(enabled: Boolean, at: Long) = KoveContract.FamilyRow(enabled, a, "filter", true, at, "kove")
        assertThat(KoveContract.koveFamilyWins(100L, kove(true, 200L))).isTrue()
        assertThat(KoveContract.koveFamilyWins(100L, kove(false, 200L))).isTrue() // switching off is also a change
        assertThat(KoveContract.koveFamilyWins(200L, kove(true, 200L))).isFalse() // same time: keep ours
        assertThat(KoveContract.koveFamilyWins(300L, kove(false, 200L))).isFalse()
        assertThat(KoveContract.koveFamilyWins(0L, null)).isFalse()
        assertThat(KoveContract.koveFamilyWins(0L, kove(true, 0L))).isFalse() // never set up in either app
    }

    @Test fun versionFallsBackToTwoWhenThePathIsMissing() {
        assertThat(KoveContract.versionOrV2 { 3 }).isEqualTo(3)
        assertThat(KoveContract.versionOrV2 { 4 }).isEqualTo(4)
        assertThat(KoveContract.versionOrV2 { throw IllegalArgumentException("Unknown path") }).isEqualTo(2) // a v2 Kove
        assertThat(KoveContract.versionOrV2 { null }).isEqualTo(2) // no row
        assertThat(KoveContract.versionOrV2 { 1 }).isEqualTo(2)
    }

    @Test(expected = SecurityException::class) fun versionDoesNotHideARefusal() {
        KoveContract.versionOrV2 { throw SecurityException("no") } // the reader turns this into "no data"
    }
}
