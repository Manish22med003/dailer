package com.gitdailer.feature.assistant

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CallRefusalTest {
    private fun r(code: Int?, body: String? = null) = AssistantJson.callResult(code, body)

    @Test fun reasonInBodyWins() {
        assertThat(r(403, """{"error":"outside_hours"}""")).isEqualTo(CallResult.OUTSIDE_HOURS)
        assertThat(r(422, """{"reason":"spam_number"}""")).isEqualTo(CallResult.SPAM_NUMBER)
        assertThat(r(400, """{"error":"invalid_number"}""")).isEqualTo(CallResult.INVALID_NUMBER)
        assertThat(r(403, """{"error":"not_active"}""")).isEqualTo(CallResult.NOT_ACTIVE)
        assertThat(r(402, """{"code":"paused_no_minutes"}""")).isEqualTo(CallResult.NO_MINUTES)
        assertThat(r(429, """{"error":"rate_limited"}""")).isEqualTo(CallResult.TRY_AGAIN)
        assertThat(r(404, """{"error":"not_set_up"}""")).isEqualTo(CallResult.NOT_SET_UP)
        assertThat(r(404, """{"error":"no_number"}""")).isEqualTo(CallResult.NO_NUMBER)
    }

    @Test fun statusWhenNoReason() {
        assertThat(r(202)).isEqualTo(CallResult.STARTED)
        assertThat(r(401)).isEqualTo(CallResult.SIGN_IN_NEEDED)
        assertThat(r(403)).isEqualTo(CallResult.NOT_ACTIVE)
        assertThat(r(422, "not json")).isEqualTo(CallResult.INVALID_NUMBER)
        assertThat(r(404)).isEqualTo(CallResult.NOT_SET_UP)
        assertThat(r(429)).isEqualTo(CallResult.TRY_AGAIN)
        assertThat(r(500, """{"error":"something new"}""")).isEqualTo(CallResult.TRY_AGAIN)
        assertThat(r(null)).isEqualTo(CallResult.NO_INTERNET)
    }

    @Test fun nineToNine() {
        assertThat(CallHours.allowed(8)).isFalse()
        assertThat(CallHours.allowed(9)).isTrue()
        assertThat(CallHours.allowed(20)).isTrue()
        assertThat(CallHours.allowed(21)).isFalse()
        assertThat(CallHours.allowed(0)).isFalse()
    }
}
