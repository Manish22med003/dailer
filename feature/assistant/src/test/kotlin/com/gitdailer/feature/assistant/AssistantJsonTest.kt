package com.gitdailer.feature.assistant

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AssistantJsonTest {
    @Test fun parsesFullMessage() {
        val body = """{"messages":[{"id":"m1","caller":"+919876543210","agent_number":"+911234567890",
            "started_at":"2026-12-01T10:00:00Z","duration_s":42,"caller_name":"Ravi","reason":"Delivery",
            "callback_time":"after 5pm","urgent":true,
            "transcript":[{"role":"agent","text":"Hello"},{"role":"caller","text":"Hi"}]}]}"""
        val m = AssistantJson.parse(body).single()
        assertThat(m).isEqualTo(AssistantMessage("m1", "+919876543210", "+911234567890", "2026-12-01T10:00:00Z", 42, "Ravi",
            "Delivery", "after 5pm", true, listOf(TranscriptTurn(true, "Hello"), TranscriptTurn(false, "Hi"))))
    }

    @Test fun missingFieldsAreNullNotCrash() {
        val m = AssistantJson.parse("""{"messages":[{"id":"m2","caller":"+15550100","caller_name":null,"reason":""}]}""").single()
        assertThat(m.callerName).isNull()
        assertThat(m.reason).isNull()
        assertThat(m.durationS).isNull()
        assertThat(m.urgent).isFalse()
        assertThat(m.transcript).isEmpty()
    }

    @Test fun skipsItemsWithoutIdOrCaller() {
        assertThat(AssistantJson.parse("""{"messages":[{"caller":"+1"},{"id":"x"},{"id":"ok","caller":"+15550100"}]}""").map { it.id })
            .containsExactly("ok")
    }

    @Test fun badJsonIsEmpty() {
        assertThat(AssistantJson.parse("<html>oops")).isEmpty()
        assertThat(AssistantJson.parse("{}")).isEmpty()
    }

    @Test fun serverNotLiveMeansNotSetUp() {
        assertThat(AssistantJson.classify(404, null)).isEqualTo(FetchResult.NotSetUp)
        assertThat(AssistantJson.classify(503, null)).isEqualTo(FetchResult.NotSetUp)
        assertThat(AssistantJson.classify(null, null)).isEqualTo(FetchResult.NotSetUp)
    }

    @Test fun authAndOk() {
        assertThat(AssistantJson.classify(401, null)).isEqualTo(FetchResult.SignInNeeded)
        assertThat(AssistantJson.classify(200, """{"messages":[]}""")).isEqualTo(FetchResult.Ok(emptyList()))
        assertThat(AssistantClient.fetch(null, null)).isEqualTo(FetchResult.SignInNeeded)
    }
}
