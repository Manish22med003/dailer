package com.gitdailer.feature.assistant

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AssistantStatusTest {
    @Test fun everyStatusBanner() {
        assertThat(AssistantStatus.banner("active")).isNull()
        assertThat(AssistantStatus.banner("trial")).isNull()
        assertThat(AssistantStatus.banner(null)).isNull()
        assertThat(AssistantStatus.banner("paused_unpaid")).isEqualTo(StatusBanner.PAYMENT_FAILED)
        assertThat(AssistantStatus.banner("paused_no_minutes")).isEqualTo(StatusBanner.OUT_OF_MINUTES)
        assertThat(AssistantStatus.banner("released")).isEqualTo(StatusBanner.RELEASED)
    }

    @Test fun salesGate() {
        assertThat(AssistantStatus.plansVisible(null)).isFalse()
        assertThat(AssistantStatus.plansVisible(AssistantJson.config("""{"number":"+919876543210"}"""))).isFalse()
        assertThat(AssistantStatus.plansVisible(AssistantJson.config("""{"sales_open":false}"""))).isFalse()
        assertThat(AssistantStatus.plansVisible(AssistantJson.config("""{"sales_open":true}"""))).isTrue()
    }

    @Test fun configFillsNumber() {
        val c = AssistantJson.config("""{"number":"+91 98765 43210","status":"active","minutes_left":60,"renews_at":"2027-01-05T00:00:00Z"}""")!!
        assertThat(c.number).isEqualTo("+919876543210")
        assertThat(c.minutesLeft).isEqualTo(60)
        assertThat(c.status).isEqualTo("active")
        assertThat(c.renewsAt).startsWith("2027-01-05")
    }

    @Test fun configFallsBackSilently() {
        assertThat(AssistantJson.config(null)).isNull()
        assertThat(AssistantJson.config("<html>")).isNull()
        assertThat(AssistantClient.config(null)).isNull()
        assertThat(AssistantJson.config("""{"number":"12345"}""")!!.number).isNull()
    }

    @Test fun notesContract() {
        val m = AssistantJson.parse("""{"messages":[{"id":"o1","caller":"+15550100","direction":"outbound","kind":"outbound",
            "category":"work","summary":"Confirmed for 5pm","reply":"Yes","reached":true,"callback_number":"+15550101"}]}""").single()
        assertThat(m.outbound).isTrue()
        assertThat(m.summary).isEqualTo("Confirmed for 5pm")
        assertThat(m.reply).isEqualTo("Yes")
        assertThat(m.reached).isTrue()
        assertThat(m.callbackNumber).isEqualTo("+15550101")
        assertThat(NoteFilter.OUTBOUND.matches(m)).isTrue()
        assertThat(NoteFilter.INBOUND.matches(m)).isFalse()
        assertThat(NoteFilter.URGENT.matches(m)).isFalse()
    }

    @Test fun outboundRequestAndResults() {
        val j = OutboundRequest("+919876543210", "Ravi", OutboundRequest.Purpose.RUNNING_LATE, "10 min late", true, hindi = true).toJson()
        assertThat(j.getString("to")).isEqualTo("+919876543210")
        assertThat(j.getString("purpose")).isEqualTo("running_late")
        assertThat(j.getBoolean("reply_needed")).isTrue()
        assertThat(j.getString("language")).isEqualTo("hi")
        assertThat(AssistantJson.callResult(404)).isEqualTo(CallResult.NOT_SET_UP)
        assertThat(AssistantJson.callResult(503)).isEqualTo(CallResult.NOT_SET_UP)
        assertThat(AssistantJson.callResult(null)).isEqualTo(CallResult.NOT_SET_UP)
        assertThat(AssistantJson.callResult(401)).isEqualTo(CallResult.SIGN_IN_NEEDED)
        assertThat(AssistantJson.callResult(202)).isEqualTo(CallResult.STARTED)
        assertThat(AssistantClient.call(null, j)).isEqualTo(CallResult.SIGN_IN_NEEDED)
    }

    @Test fun busySimsFromConfirmedForwarding() {
        val s = AssistantSettings(confirmed = setOf("a|BUSY", "a|NO_ANSWER", "b|UNREACHABLE"))
        assertThat(s.busySims()).containsExactly("a")
    }
}
