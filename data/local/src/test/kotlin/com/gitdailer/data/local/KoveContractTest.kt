package com.gitdailer.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class KoveContractTest {
    private val now = 1_000_000_000_000L
    private val min = 60_000L
    private val day = 86_400_000L

    @Test fun ourRowsKeepTheContractWindows() {
        val rows = KoveContract.ourRows(
            signals = listOf(
                ScamSignalEntity(1, "+911111111111", KoveContract.SPAM, KoveContract.R_SPAM_SERIES, now - 10 * min), // in 30 min
                ScamSignalEntity(2, "+912222222222", KoveContract.SCAM, KoveContract.R_SCAM_PATTERN, now - 40 * min), // too old
                ScamSignalEntity(3, "+913333333333", KoveContract.BLOCKED, KoveContract.R_USER_BLOCKED, now - 100 * day), // blocked: 180 days
            ),
            spamReports = listOf(SpamReportEntity("+914444444444", now - 2 * day), SpamReportEntity("+915555555555", now - 200 * day)),
            blockRules = listOf(
                BlockRuleEntity(1, "EXACT", "+916666666666", "BLOCK", true, null, null, null, now - day),
                BlockRuleEntity(2, "PREFIX", "+91140", "BLOCK", true, null, null, null, now - day), // prefixes are not numbers
                BlockRuleEntity(3, "EXACT", "+917777777777", "BLOCK", false, null, null, null, now - day), // disabled
            ),
            now = now,
        )
        assertThat(rows.map { it.number to it.verdict }).containsExactly(
            "+911111111111" to "spam", "+916666666666" to "blocked", "+914444444444" to "blocked", "+913333333333" to "blocked",
        ).inOrder()
        assertThat(rows.all { it.source == "dailer" }).isTrue()
        assertThat(rows.first { it.number == "+914444444444" }.reasonCode).isEqualTo(KoveContract.R_SPAM_MARKED)
    }

    @Test fun readsKoveVersion2() {
        val r = KoveContract.fromKove(mapOf("number" to "+918888888888", "verdict" to "scam", "reason_code" to "fake_kyc", "at_ms" to 5L, "source" to "kove"))
        assertThat(r).isEqualTo(KoveContract.Row("+918888888888", "scam", "fake_kyc", 5L, "kove"))
        assertThat(KoveContract.fromKove(mapOf("number" to "+918888888888", "verdict" to "weird", "at_ms" to 5L))).isNull()
        assertThat(KoveContract.fromKove(mapOf("verdict" to "scam", "at_ms" to 5L))).isNull()
    }

    @Test fun readsKoveVersion1AsBlocked() {
        val r = KoveContract.fromKove(mapOf("_id" to 1L, "number" to "+919999999999", "display" to "x", "reason" to "blocked_in_kove", "blocked_at" to 7L))
        assertThat(r).isEqualTo(KoveContract.Row("+919999999999", "blocked", KoveContract.R_USER_BLOCKED, 7L, "kove"))
    }

    @Test fun signerCheckFailsClosed() {
        val kovePlay = TrustedSigners.bytes(TrustedSigners.KOVE_PLAY)
        val upload = TrustedSigners.bytes(TrustedSigners.SHARED_UPLOAD)
        val other = ByteArray(32) { 1 }
        fun signedWith(cert: ByteArray) = { _: String, sha: ByteArray -> sha.contentEquals(cert) }
        assertThat(TrustedSigners.allowed(10123, 10001, listOf("org.giantrock.kove"), signedWith(kovePlay))).isTrue()
        assertThat(TrustedSigners.allowed(10123, 10001, listOf("org.giantrock.kove"), signedWith(upload))).isTrue()
        assertThat(TrustedSigners.allowed(10123, 10001, listOf("org.giantrock.kove"), signedWith(other))).isFalse() // fake Kove
        assertThat(TrustedSigners.allowed(10123, 10001, listOf("com.evil"), signedWith(kovePlay))).isFalse() // right key, wrong app
        assertThat(TrustedSigners.allowed(10123, 10001, emptyList(), signedWith(kovePlay))).isFalse()
        assertThat(TrustedSigners.allowed(10001, 10001, emptyList(), signedWith(other))).isTrue() // ourselves
        assertThat(TrustedSigners.allowed(10123, 10001, listOf("org.giantrock.kove")) { _, _ -> error("boom") }).isFalse()
    }

    @Test fun fingerprintsAreValid() {
        listOf(TrustedSigners.KOVE_PLAY, TrustedSigners.SHARED_UPLOAD, TrustedSigners.DAILER_PLAY).forEach { assertThat(TrustedSigners.bytes(it)).hasLength(32) }
    }
}
