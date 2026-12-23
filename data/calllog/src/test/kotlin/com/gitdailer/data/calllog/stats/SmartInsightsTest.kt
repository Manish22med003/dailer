package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class SmartInsightsTest {
    private val utc = ZoneId.of("UTC")
    private val day = 86_400_000L
    private var id = 0L
    private fun e(number: String, date: Long, type: CallType, dur: Long = 0, name: String? = null) =
        CallLogEntry(++id, number, null, type, date, dur, NumberPresentation.ALLOWED, null, null, name, null, null, null, null, false, true, false, false, false, null)
    private fun at(d: Int, h: Int) = ZonedDateTime.of(2026, 12, d, h, 0, 0, 0, utc).toInstant().toEpochMilli()

    @Test fun missedDigestSkipsReturnedCallsAndPutsContactsFirst() {
        val now = at(7, 20)
        val calls = listOf(
            e("+919800000001", at(7, 10), CallType.MISSED),
            e("+919800000001", at(7, 11), CallType.MISSED),
            e("+919800000002", at(7, 12), CallType.MISSED, name = "Asha"),
            e("+919800000003", at(7, 13), CallType.MISSED),
            e("+919800000003", at(7, 14), CallType.OUTGOING, 60),
        )
        val d = SmartInsights.missedDigest(calls, now)
        assertThat(d.map { it.name ?: it.number }).containsExactly("Asha", "+919800000001").inOrder()
        assertThat(d[1].times).isEqualTo(2)
    }

    @Test fun missedDigestLeavesOutPrivateNumbers() {
        val now = at(7, 20)
        val calls = listOf(
            e("", at(7, 10), CallType.MISSED),
            e("", at(7, 11), CallType.MISSED).copy(presentation = NumberPresentation.RESTRICTED),
            e("+919800000009", at(7, 12), CallType.MISSED).copy(presentation = NumberPresentation.UNKNOWN),
            e("+919800000001", at(7, 13), CallType.MISSED),
        )
        assertThat(SmartInsights.missedDigest(calls, now).map { it.number }).containsExactly("+919800000001")
        assertThat(SmartInsights.callToday(calls, now, utc).map { it.number }).doesNotContain("")
    }

    @Test fun weeklyComparesWithThePreviousWeek() {
        val now = at(14, 12)
        val calls = listOf(e("+911", at(13, 9), CallType.OUTGOING, 600), e("+912", at(12, 9), CallType.INCOMING, 60), e("+913", at(5, 9), CallType.OUTGOING, 30))
        val w = SmartInsights.weekly(calls, now, utc)
        assertThat(w.calls).isEqualTo(2)
        assertThat(w.previousCalls).isEqualTo(1)
        assertThat(w.talkSeconds).isEqualTo(660)
        assertThat(w.longest?.durationSeconds).isEqualTo(600)
        assertThat(SmartInsights.headline(w, 1, 0)).isEqualTo("A busier week: 2 calls, up from 1. 1 person is waiting for a call back.")
    }

    @Test fun healthFlagsDriftingRelationships() {
        val now = at(30, 12)
        val often = (1..10).map { e("+919811111111", at(it, 19), CallType.OUTGOING, 300) }
        val drifting = (1..4).map { e("+919822222222", at(it, 19), CallType.OUTGOING, 300) }
        val people = SmartInsights.health(often + drifting, now)
        assertThat(people.first { it.number == "+919822222222" }.health).isEqualTo(SmartInsights.Health.DRIFTING)
    }

    @Test fun tagsFromPatternsAndSeries() {
        val family = (1..4).map { e("+919833333333", at(it + 4, 20), CallType.INCOMING, 900) }
        assertThat(SmartInsights.tag(family, utc)).isEqualTo(SmartInsights.Tag.FAMILY)
        val work = listOf(1, 2, 3, 4).map { e("+919844444444", at(it, 11), CallType.OUTGOING, 200) } // 1-4 Dec 2026: Tue-Fri
        assertThat(SmartInsights.tag(work, utc)).isEqualTo(SmartInsights.Tag.WORK)
        assertThat(SmartInsights.purposeOf("1600123456")).isEqualTo(SmartInsights.Purpose.BANK_OR_SERVICE)
        assertThat(SmartInsights.purposeOf("+91 140 123 4567")).isEqualTo(SmartInsights.Purpose.TELEMARKETING)
        assertThat(SmartInsights.purposeOf("+919876543210")).isNull()
    }

    @Test fun quietHoursLearnedFromNightDeclines() {
        val now = at(20, 12)
        val calls = listOf(at(1, 22), at(2, 23), at(3, 23), at(4, 6), at(5, 22)).map { e("+91999", it, CallType.REJECTED) }
        val q = SmartInsights.quietHours(calls, now, utc)!!
        assertThat(q.startHour).isEqualTo(22)
        assertThat(q.endHour).isEqualTo(7)
        assertThat(SmartInsights.quietHours(calls.take(2), now, utc)).isNull()
    }
}

class AiWriterTest {
    @Test fun plainVersionsAlwaysWork() {
        assertThat(AiWriter.missedCall("Asha Rao")).isEqualTo("Hi Asha, sorry I missed your call. I'll call you back soon.")
        assertThat(AiWriter.missedCall("+91 98000")).isEqualTo("Sorry I missed your call. I'll call you back soon.")
        assertThat(AiWriter.birthday("Vikram")).startsWith("Happy birthday, Vikram!")
        assertThat(AiWriter.tidy("  call him  back friday.   i will send the quote")).isEqualTo("Call him back friday. I will send the quote.")
        assertThat(AiWriter.oneLine("Wants a callback about the flat. Urgent before 5.")).isEqualTo("Wants a callback about the flat.")
        assertThat(AiWriter.isDevanagari("कल फोन करना")).isTrue()
        assertThat(AiWriter.translatePrompt("call tomorrow")).contains("Hindi")
        // The user picks the language; the default is the opposite of the note's own.
        assertThat(AiWriter.defaultTargetHindi("call tomorrow")).isTrue()
        assertThat(AiWriter.defaultTargetHindi("कल फोन करना")).isFalse()
        assertThat(AiWriter.translatePrompt("call tomorrow", toHindi = false)).contains("into English")
        assertThat(AiWriter.translatePrompt("कल फोन करना", toHindi = true)).contains("into Hindi")
    }
}

class AiWriterReplyLanguageTest {
    @Test fun englishPromptUnchanged() {
        val p = AiWriter.missedCallPrompt("Asha Rao")
        assertThat(p).isEqualTo(AiWriter.missedCallPrompt("Asha Rao", com.gitdailer.core.model.ReplyLanguage.ENGLISH, com.gitdailer.core.model.ReplyGender.FEMALE))
        assertThat(p).doesNotContain("Hinglish")
    }

    @Test fun hindiPromptSaysWhichFormTheSpeakerUses() {
        val p = AiWriter.missedCallPrompt("Asha", com.gitdailer.core.model.ReplyLanguage.HINGLISH, com.gitdailer.core.model.ReplyGender.MALE)
        assertThat(p).contains("Hinglish")
        assertThat(p).contains("karta hoon")
    }
}
