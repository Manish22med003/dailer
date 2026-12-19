package com.gitdailer.feature.assistant

import com.gitdailer.data.local.replies.ReplyStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** "Right now I'm..." gives the smart replies their status, without reading any text. */
class ReplyStatusMappingTest {
    @Test fun ownStatusesMapStraight() {
        assertThat(Availability.DRIVING.replyStatus(chosen = true)).isEqualTo(ReplyStatus.DRIVING)
        assertThat(Availability.TRAVELLING.replyStatus(chosen = true)).isEqualTo(ReplyStatus.TRAVEL)
        assertThat(Availability.SLEEPING.replyStatus(chosen = true)).isEqualTo(ReplyStatus.ASLEEP)
        assertThat(Availability.AT_HOSPITAL.replyStatus(chosen = true)).isEqualTo(ReplyStatus.HOSPITAL)
        assertThat(Availability.IN_PRAYER.replyStatus(chosen = true)).isEqualTo(ReplyStatus.PRAYER)
        assertThat(Availability.IN_CLASS.replyStatus(chosen = true)).isEqualTo(ReplyStatus.CLASS)
    }

    @Test fun generalStatusesAreUnknown() {
        listOf(Availability.UNAVAILABLE, Availability.BUSY, Availability.IN_MEETING, Availability.OUT_OF_OFFICE, Availability.ON_HOLIDAY, Availability.UNWELL)
            .forEach { assertThat(it.replyStatus(chosen = true)).isEqualTo(ReplyStatus.UNKNOWN) }
    }

    @Test fun defaultNeverChosenIsNone() {
        assertThat(Availability.UNAVAILABLE.replyStatus(chosen = false)).isEqualTo(ReplyStatus.NONE)
        assertThat(replyStatusFor(null, chosen = false)).isEqualTo(ReplyStatus.NONE)
        assertThat(replyStatusFor("unavailable", chosen = false)).isEqualTo(ReplyStatus.NONE)
        assertThat(replyStatusFor("unavailable", chosen = true)).isEqualTo(ReplyStatus.UNKNOWN)
        // Any status other than the default was put on by the owner or by the phone itself.
        assertThat(replyStatusFor("driving", chosen = false)).isEqualTo(ReplyStatus.DRIVING)
        assertThat(replyStatusFor("busy", chosen = false)).isEqualTo(ReplyStatus.UNKNOWN)
    }

    @Test fun wireNamesAreKeptAndNewOnesAdded() {
        assertThat(Availability.entries.map { it.wire }).containsAtLeast("unavailable", "busy", "in_meeting", "driving", "out_of_office",
            "on_holiday", "travelling", "unwell", "sleeping", "at_hospital", "in_prayer", "in_class")
        assertThat(Availability.from("in_prayer")).isEqualTo(Availability.IN_PRAYER)
    }
}
