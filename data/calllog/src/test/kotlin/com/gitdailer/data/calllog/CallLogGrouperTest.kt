package com.gitdailer.data.calllog

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CallLogGrouperTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private var nextId = 1L
    private fun at(day: Int, hour: Int) = ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()
    private fun e(
        number: String, type: CallType = CallType.INCOMING, day: Int = 3, hour: Int = 10, sim: String? = "a",
        presentation: NumberPresentation = NumberPresentation.ALLOWED,
    ) = CallLogEntry(nextId++, number, null, type, at(day, hour), 30, presentation, "c", sim, null, null, null, null, "IN",
        false, true, false, false, false, null)

    @Test fun `consecutive same number same day groups`() {
        val g = CallLogGrouper.group(listOf(e("+919876543210", hour = 12), e("09876543210", CallType.OUTGOING, hour = 11), e("+919876543210", hour = 10)), zone)
        assertThat(g).hasSize(1)
        assertThat(g.single().count).isEqualTo(3)
    }

    @Test fun `missed calls never merge with answered calls`() {
        val g = CallLogGrouper.group(listOf(e("111222333", CallType.MISSED, hour = 12), e("111222333", CallType.MISSED, hour = 11), e("111222333", hour = 10)), zone)
        assertThat(g.map { it.count }).containsExactly(2, 1).inOrder()
    }

    @Test fun `different day splits`() {
        val g = CallLogGrouper.group(listOf(e("111222333", day = 3), e("111222333", day = 2)), zone)
        assertThat(g).hasSize(2)
    }

    @Test fun `different sim splits`() {
        val g = CallLogGrouper.group(listOf(e("111222333", sim = "a"), e("111222333", sim = "b")), zone)
        assertThat(g).hasSize(2)
    }

    @Test fun `non consecutive same number is not grouped`() {
        val g = CallLogGrouper.group(listOf(e("111222333", hour = 12), e("444555666", hour = 11), e("111222333", hour = 10)), zone)
        assertThat(g).hasSize(3)
    }

    @Test fun `private numbers group together but not with real numbers`() {
        val g = CallLogGrouper.group(listOf(
            e("", presentation = NumberPresentation.RESTRICTED, hour = 12),
            e("", presentation = NumberPresentation.RESTRICTED, hour = 11),
            e("111222333", hour = 10),
        ), zone)
        assertThat(g.map { it.count }).containsExactly(2, 1).inOrder()
    }

    @Test fun `midnight boundary uses local zone`() {
        // 23:00 and 01:00 next day in IST are different local days.
        val g = CallLogGrouper.group(listOf(e("111222333", day = 4, hour = 1), e("111222333", day = 3, hour = 23)), zone)
        assertThat(g).hasSize(2)
    }

    @Test fun `empty input`() { assertThat(CallLogGrouper.group(emptyList(), zone)).isEmpty() }
}
