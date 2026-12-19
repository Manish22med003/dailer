package com.gitdailer.data.local.replies

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gitdailer.core.model.ReplyGender
import com.gitdailer.core.model.ReplyLanguage
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class SmartRepliesTest {
    private val zone = ZoneId.of("UTC")
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, 4, h, m, 0, 0, zone)
    private fun ctx(now: ZonedDateTime, events: List<BusyEvent> = emptyList(), attempts: Int = 1) = ReplyContext(now, events, attempts, locale = Locale.US)
    private fun hm(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).let { it.hour to it.minute }

    @Test fun inMeeting_saysUntilAndRemindsAfter() {
        val r = SmartReplies.suggest(ctx(at(14, 10), listOf(BusyEvent(at(14), at(15, 30)))))
        val m = r.first { it.kind == SmartReply.Kind.MEETING }
        assertThat(m.text).isEqualTo("I'm busy until 3:30 PM. I'll call you back after.")
        assertThat(hm(m.remindAt!!)).isEqualTo(15 to 35)
        assertThat(r.none { it.kind == SmartReply.Kind.LATER_TIME }).isTrue()
    }

    @Test fun backToBackMeetingsChain() {
        val r = SmartReplies.suggest(ctx(at(14, 10), listOf(BusyEvent(at(14), at(15)), BusyEvent(at(15), at(16)))))
        assertThat(r.first().text).contains("until 4:00 PM")
    }

    @Test fun meetingSoon() {
        val r = SmartReplies.suggest(ctx(at(13, 55), listOf(BusyEvent(at(14), at(14, 45)))))
        assertThat(r.map { it.kind }).contains(SmartReply.Kind.SOON_MEETING)
        assertThat(r.first { it.kind == SmartReply.Kind.SOON_MEETING }.text).isEqualTo("I'm about to get busy. I'll call you back around 2:45 PM.")
    }

    @Test fun allDayEventsIgnored() {
        val r = SmartReplies.suggest(ctx(at(11), listOf(BusyEvent(at(0), at(23, 59), allDay = true))))
        assertThat(r.map { it.kind }).containsExactly(SmartReply.Kind.LATER_TIME)
    }

    @Test fun laterTimeRoundsToQuarterHour() {
        val r = SmartReplies.suggest(ctx(at(16, 7))).single()
        assertThat(r.text).contains("4:45 PM")
        assertThat(hm(r.remindAt!!)).isEqualTo(16 to 45)
    }

    @Test fun lateNight_remindsNextMorning() {
        val r = SmartReplies.suggest(ctx(at(23, 20)))
        val late = r.single { it.kind == SmartReply.Kind.LATE }
        assertThat(Instant.ofEpochMilli(late.remindAt!!).atZone(zone).dayOfMonth).isEqualTo(5)
        assertThat(hm(late.remindAt!!)).isEqualTo(9 to 0)
    }

    @Test fun repeatCaller_firstSuggestionAsksIfUrgent() {
        val r = SmartReplies.suggest(ctx(at(10), attempts = 3))
        assertThat(r.first().kind).isEqualTo(SmartReply.Kind.URGENT)
        assertThat(r.first().text).isEqualTo("Saw your calls. Is it urgent? Please text me.")
        assertThat(r.first().remindAt).isNull()
    }

    @Test fun aiCleaning() {
        assertThat(SmartReplies.cleanAi("\"Driving now, will ring you soon.\"\n")).isEqualTo("Driving now, will ring you soon.")
        assertThat(SmartReplies.cleanAi("ok")).isNull()
        assertThat(SmartReplies.cleanAi("{\"text\": 1}")).isNull()
        assertThat(SmartReplies.cleanAi(null)).isNull()
    }
}

/** Hindi / Hinglish replies from the shipped reply bank, the reply-gender setting and the situation rules. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SmartRepliesBankTest {
    private val zone = ZoneId.of("UTC")
    private val bank by lazy { ReplyBank.load(ApplicationProvider.getApplicationContext<Context>().assets) }
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, 4, h, m, 0, 0, zone)
    private fun ctx(
        now: ZonedDateTime, events: List<BusyEvent> = emptyList(), attempts: Int = 1, contact: Boolean = false,
        lang: ReplyLanguage = ReplyLanguage.ENGLISH, gender: ReplyGender = ReplyGender.NEUTRAL,
        status: ReplyStatus = ReplyStatus.NONE, moment: ReplyMoment = ReplyMoment.RINGING,
    ) = ReplyContext(now, events, attempts, contact, Locale.US, replyLanguage = lang, replyGender = gender, status = status, moment = moment)
    private fun suggest(c: ReplyContext) = SmartReplies.suggest(c, bank)
    private fun texts(c: ReplyContext) = suggest(c).map { it.text }

    /** The bank entry a shown text came from ({time} filled in by code). */
    private fun entryOf(text: String, lang: ReplyLanguage): ReplyBank.Entry = bank.entries.filter { it.lang == lang.wire }.single { e ->
        Regex(Regex.escape(e.text).replace("{time}", "\\E\\d{1,2}:\\d{2}( [AP]M)?\\Q")).matches(text)
    }

    private val allContexts: List<ReplyContext> by lazy {
        val events = listOf(emptyList(), listOf(BusyEvent(at(14), at(16, 30))))
        buildList {
            for (status in ReplyStatus.entries) for (moment in ReplyMoment.entries) for (h in 0..23) for (attempts in listOf(1, 3)) for (contact in listOf(false, true)) {
                val now = at(h, 10)
                for (ev in events) add(ctx(now, ev.map { BusyEvent(now.minusMinutes(10), now.plusMinutes(80)) }, attempts, contact, status = status, moment = moment))
            }
        }
    }

    @Test fun assetIsTheSameFileAsTheTaskBank() {
        val shipped = java.io.File("src/main/assets/reply_bank.json").readText()
        val task = java.io.File("../../docs/tasks/reply_bank.json").readText()
        assertThat(shipped).isEqualTo(task)
        assertThat(bank.entries).isNotEmpty()
    }

    @Test fun englishTextsMatchTheBank() {
        // Every English text in code is the bank's _1 text (_2 for TRAVEL).
        for (c in allContexts) for (r in suggest(c)) entryOf(r.text, ReplyLanguage.ENGLISH).let { e ->
            assertThat(e.id).endsWith(if (r.kind == SmartReply.Kind.TRAVEL) "_2" else "_1")
            assertThat(e.kind).isEqualTo(r.kind.name)
        }
    }

    @Test fun neutralByDefault_noGenderedVerbs() {
        val gendered = Regex("\\b(karta|karti|sakta|sakti|karunga|karungi|paunga|paungi|jaunga|jaungi|lunga|lungi)\\b|raha hoon|rahi hoon|करता|करती|सकता|सकती|ऊँगा|ऊँगी")
        for (lang in listOf(ReplyLanguage.HINGLISH, ReplyLanguage.HINDI)) for (c in allContexts) {
            val shown = texts(c.copy(replyLanguage = lang))
            assertThat(shown).isNotEmpty()
            // "baat nahi ho sakti", "lecture chal raha hai": the verb agrees with the noun, not the speaker.
            shown.forEach { t -> assertThat(gendered.containsMatchIn(t.replace("ho sakti", "").replace("हो सकती", ""))).isFalse() }
        }
    }

    @Test fun maleNeverFemale_femaleNeverMale_oneFormPerKind() {
        for (lang in listOf(ReplyLanguage.HINGLISH, ReplyLanguage.HINDI)) for (c in allContexts) {
            for ((gender, wrong) in listOf(ReplyGender.MALE to "female", ReplyGender.FEMALE to "male", ReplyGender.NEUTRAL to "male", ReplyGender.NEUTRAL to "female")) {
                val r = suggest(c.copy(replyLanguage = lang, replyGender = gender))
                assertThat(r.map { it.kind }).containsNoDuplicates()
                r.forEach { s ->
                    val e = entryOf(s.text, lang)
                    assertThat(e.gender).isNotEqualTo(wrong)
                    assertThat(e.gender).isNotEqualTo("any")
                    // The chosen form comes first: a male/female text whenever the bank has one for that kind.
                    if (gender != ReplyGender.NEUTRAL) assertThat(e.gender).isEqualTo(gender.wire)
                }
            }
        }
    }

    @Test fun sameKindsAndRemindersInEveryLanguage() {
        for (c in allContexts) {
            val en = suggest(c)
            for (lang in ReplyLanguage.entries) for (g in ReplyGender.entries) {
                val r = suggest(c.copy(replyLanguage = lang, replyGender = g))
                assertThat(r.map { it.kind to it.remindAt }).isEqualTo(en.map { it.kind to it.remindAt })
            }
        }
    }

    @Test fun englishIsTheSameUnderAllThreeSettings() {
        for (c in allContexts) {
            val neutral = suggest(c)
            assertThat(suggest(c.copy(replyGender = ReplyGender.MALE))).isEqualTo(neutral)
            assertThat(suggest(c.copy(replyGender = ReplyGender.FEMALE))).isEqualTo(neutral)
        }
    }

    @Test fun hinglishFemaleDriving_andNeutral() {
        val female = texts(ctx(at(15), lang = ReplyLanguage.HINGLISH, gender = ReplyGender.FEMALE, status = ReplyStatus.DRIVING)).first()
        assertThat(female).contains("rahi hoon")
        val neutral = texts(ctx(at(15), lang = ReplyLanguage.HINGLISH, status = ReplyStatus.DRIVING)).first()
        assertThat(neutral).contains("rahe hain")
    }

    @Test fun hindiTimeIs12HourWithoutAmPm() {
        val r = suggest(ctx(at(14, 10), listOf(BusyEvent(at(14), at(16, 30))), lang = ReplyLanguage.HINGLISH)).first { it.kind == SmartReply.Kind.MEETING }
        assertThat(r.text).startsWith("4:30 tak busy hain.")
        val h = suggest(ctx(at(16, 7), lang = ReplyLanguage.HINDI, gender = ReplyGender.MALE)).single()
        assertThat(h.text).contains("4:45 बजे")
        assertThat(h.text).doesNotContain("PM")
        assertThat(h.remindAt).isEqualTo(at(16, 45).toInstant().toEpochMilli())
    }

    @Test fun noBankFallsBackToEnglish() {
        val r = SmartReplies.suggest(ctx(at(16, 7), lang = ReplyLanguage.HINDI))
        assertThat(r.single().text).isEqualTo("Can't talk right now. I'll call you back at 4:45 PM.")
    }

    // Situation rules: the example table.
    private fun situation(note: String, now: ZonedDateTime, events: List<BusyEvent> = emptyList(), contact: Boolean = false, moment: ReplyMoment = ReplyMoment.RINGING) =
        texts(ctx(now, events, contact = contact, status = ReplyStatus.read(note), moment = moment))

    @Test fun drivingWithEvent() {
        val t = situation("driving", at(14, 10), listOf(BusyEvent(at(14), at(16, 30))))
        assertThat(t.first()).isEqualTo("I'm driving right now. I'll call you when I stop.")
        assertThat(t.none { it.contains("Please send me a text.") }).isTrue()
    }

    @Test fun atTheHospital() {
        val t = situation("at the hospital", at(14, 10), contact = true)
        assertThat(t.first()).isEqualTo("Sorry, I can't talk right now. I'll call you back soon.")
        assertThat(t).doesNotContain("Can't talk right now. I'll call you back at 2:45 PM.")
        assertThat(t.none { it.startsWith("Hey, can't pick up now") }).isTrue()
    }

    @Test fun sleeping() {
        val t = situation("sleeping", at(11))
        assertThat(t.first()).isEqualTo("Can't take calls right now. Please send me a text.")
        assertThat(t.none { it.contains("call you back soon") || it.contains("11:30 AM") }).isTrue()
    }

    @Test fun boardingNow() {
        val t = situation("boarding now", at(13, 40))
        assertThat(t.first()).isEqualTo("Travelling right now. Will call once I arrive.")
        assertThat(t).doesNotContain("Sorry, I can't talk right now. I'll call you back soon.")
    }

    @Test fun someoneElseIsDriving() {
        val t = situation("my husband is driving", at(15))
        assertThat(t.first()).isEqualTo("Can't take calls right now. Please send me a text.")
        assertThat(t).doesNotContain("I'm driving right now. I'll call you when I stop.")
    }

    @Test fun inClassAfterMissedCall() {
        val t = situation("in class", at(12, 5), moment = ReplyMoment.AFTER_MISSED)
        assertThat(t.first()).isEqualTo("I'm in class right now. I'll call you after it ends.")
        assertThat(t.none { it.contains("12:45 PM") }).isTrue()
    }

    @Test fun fixingATap() {
        val t = situation("fixing a tap", at(15))
        assertThat(t.first()).isEqualTo("Can't take calls right now. Please send me a text.")
        assertThat(t).doesNotContain("Sorry, I can't talk right now. I'll call you back soon.")
    }

    @Test fun earlyMorningBoundaries() {
        val kinds = { h: Int, m: Int -> suggest(ctx(at(h, m))).map { it.kind } }
        assertThat(kinds(3, 59)).contains(SmartReply.Kind.LATE)
        assertThat(kinds(3, 59)).doesNotContain(SmartReply.Kind.TEXT_ME)
        for ((h, m) in listOf(4 to 0, 5 to 10, 5 to 59)) {
            assertThat(kinds(h, m)).containsExactly(SmartReply.Kind.TEXT_ME)
            assertThat(suggest(ctx(at(h, m))).single().remindAt).isNull()
        }
        assertThat(kinds(6, 0)).containsExactly(SmartReply.Kind.LATER_TIME)
    }

    @Test fun eventIn5Minutes_noLaterTime() {
        val r = suggest(ctx(at(13, 55), listOf(BusyEvent(at(14), at(14, 45)))))
        assertThat(r.map { it.kind }).containsExactly(SmartReply.Kind.SOON_MEETING)
    }

    @Test fun afterMissedCall_byTimeOfDay() {
        fun kinds(h: Int, status: ReplyStatus = ReplyStatus.NONE) = suggest(ctx(at(h), status = status, moment = ReplyMoment.AFTER_MISSED)).map { it.kind }
        assertThat(kinds(10)).containsExactly(SmartReply.Kind.MISSED_SORRY)
        assertThat(kinds(23)).containsExactly(SmartReply.Kind.MISSED_LATE)
        assertThat(kinds(5)).containsExactly(SmartReply.Kind.TEXT_ME)
        assertThat(kinds(10, ReplyStatus.ASLEEP)).containsExactly(SmartReply.Kind.TEXT_ME)
        assertThat(kinds(10, ReplyStatus.DRIVING)).containsExactly(SmartReply.Kind.DRIVING, SmartReply.Kind.MISSED_SORRY).inOrder()
    }

    @Test fun repeatCallerWhileDriving_noUrgent() {
        val r = suggest(ctx(at(23), attempts = 3, status = ReplyStatus.DRIVING)).map { it.kind }
        assertThat(r).containsExactly(SmartReply.Kind.DRIVING)
    }

    @Test fun warmOnlyForContactsOutsideEvents() {
        val gym = { contact: Boolean, ev: List<BusyEvent> -> suggest(ctx(at(10), ev, contact = contact, status = ReplyStatus.GYM)).map { it.kind } }
        assertThat(gym(true, emptyList())).containsExactly(SmartReply.Kind.LATER_TIME, SmartReply.Kind.GENERIC, SmartReply.Kind.TEXT_ME).inOrder()
        assertThat(suggest(ctx(at(10), contact = true, status = ReplyStatus.PRAYER)).map { it.kind })
            .containsExactly(SmartReply.Kind.PRAYER, SmartReply.Kind.GENERIC, SmartReply.Kind.TEXT_ME).inOrder()
        assertThat(suggest(ctx(at(10), contact = true, status = ReplyStatus.FILM)).map { it.kind })
            .containsExactly(SmartReply.Kind.GENERIC, SmartReply.Kind.TEXT_ME, SmartReply.Kind.WARM).inOrder()
        assertThat(suggest(ctx(at(10), contact = false, status = ReplyStatus.FILM)).map { it.kind }).doesNotContain(SmartReply.Kind.WARM)
        assertThat(suggest(ctx(at(10), listOf(BusyEvent(at(9), at(11))), contact = true, status = ReplyStatus.FILM)).map { it.kind }).doesNotContain(SmartReply.Kind.WARM)
        assertThat(suggest(ctx(at(23), contact = true, status = ReplyStatus.FILM)).map { it.kind }).doesNotContain(SmartReply.Kind.WARM)
    }

    @Test fun everyStatusEveryHourGivesAReplyInAllLanguages() {
        for (c in allContexts) for (lang in ReplyLanguage.entries) for (g in ReplyGender.entries) {
            val r = suggest(c.copy(replyLanguage = lang, replyGender = g))
            assertThat(r).isNotEmpty()
            assertThat(r.size).isAtMost(3)
            r.forEach { assertThat(it.text).doesNotContain("{time}") }
        }
    }

    @Test fun noFixedTimeOrSoonForUnknown() {
        for (h in 0..23) {
            val kinds = suggest(ctx(at(h, 10), status = ReplyStatus.UNKNOWN)).map { it.kind }
            assertThat(kinds).containsNoneOf(SmartReply.Kind.LATER_TIME, SmartReply.Kind.GENERIC, SmartReply.Kind.WARM, SmartReply.Kind.MISSED_SORRY)
        }
    }

    @Test fun aiPromptHintsTheSpeakersForm() {
        val en = SmartReplies.aiPrompt(ctx(at(14, 10), listOf(BusyEvent(at(14), at(15)))), emptyList())
        assertThat(en.lowercase()).doesNotContain("meeting")
        assertThat(en).doesNotContain("Hinglish")
        val hi = SmartReplies.aiPrompt(ctx(at(14, 10), lang = ReplyLanguage.HINGLISH, gender = ReplyGender.FEMALE), emptyList())
        assertThat(hi).contains("Hinglish")
        assertThat(hi).contains("karti hoon")
        val neutral = SmartReplies.aiPrompt(ctx(at(14, 10), lang = ReplyLanguage.HINDI), emptyList())
        assertThat(neutral).contains("Devanagari")
        assertThat(neutral).contains("karte hain")
    }
}

class ReplyStatusTest {
    private fun read(t: String?) = ReplyStatus.read(t)

    @Test fun blankIsNone() {
        assertThat(read("")).isEqualTo(ReplyStatus.NONE)
        assertThat(read("   ")).isEqualTo(ReplyStatus.NONE)
        assertThat(read(null)).isEqualTo(ReplyStatus.NONE)
    }

    @Test fun onePhrasePerStatusAndLanguage() {
        val cases = mapOf(
            ReplyStatus.DRIVING to listOf("Driving!", "abhi gaadi chala raha", "ड्राइविंग"),
            ReplyStatus.CLASS to listOf("in class", "class mein hoon", "क्लास में हूँ"),
            ReplyStatus.PRAYER to listOf("praying", "namaz", "नमाज़ पढ़ रहा"),
            ReplyStatus.TRAVEL to listOf("travelling", "safar", "यात्रा"),
            ReplyStatus.GYM to listOf("at the gym", "kasrat", "कसरत"),
            ReplyStatus.HOSPITAL to listOf("at the hospital", "aspatal", "अस्पताल में"),
            ReplyStatus.FUNERAL to listOf("funeral", "antim sanskar", "अंतिम संस्कार"),
            ReplyStatus.FILM to listOf("at the movie", "cinema", "फ़िल्म देख रहे"),
            ReplyStatus.EXAM to listOf("exam", "pariksha", "परीक्षा"),
            ReplyStatus.WEDDING to listOf("wedding", "shaadi", "शादी में"),
            ReplyStatus.ASLEEP to listOf("sleeping", "so rahi hoon", "सो रहा हूँ"),
            ReplyStatus.BOARDING to listOf("boarding now", "flight", "बोर्डिंग"),
            ReplyStatus.OVERNIGHT to listOf("night train", "raat ki bus", "रात की ट्रेन"),
        )
        cases.forEach { (status, phrases) -> phrases.forEach { assertThat(read(it)).isEqualTo(status) } }
    }

    @Test fun ownerExamples() {
        assertThat(read("gaadi chala rahi hoon")).isEqualTo(ReplyStatus.DRIVING)
        assertThat(read("गाडी चला रहा हूं")).isEqualTo(ReplyStatus.DRIVING)
        assertThat(read("bhai drive kar raha hai")).isEqualTo(ReplyStatus.UNKNOWN)
        assertThat(read("car parked")).isEqualTo(ReplyStatus.UNKNOWN)
        assertThat(read("kal exam hai")).isEqualTo(ReplyStatus.UNKNOWN)
        assertThat(read("gym ya class")).isEqualTo(ReplyStatus.UNKNOWN)
        assertThat(read("Pooja ke saath")).isEqualTo(ReplyStatus.UNKNOWN)
    }

    @Test fun overnightAndBoardingDropTravel_twoStatusesAreUnknown() {
        assertThat(read("on the night bus")).isEqualTo(ReplyStatus.OVERNIGHT)
        assertThat(read("boarding the train")).isEqualTo(ReplyStatus.BOARDING)
        assertThat(read("gym then wedding")).isEqualTo(ReplyStatus.UNKNOWN)
        assertThat(read("my husband is driving")).isEqualTo(ReplyStatus.UNKNOWN)
        assertThat(read("driving test")).isEqualTo(ReplyStatus.UNKNOWN)
        assertThat(read("in class")).isEqualTo(ReplyStatus.CLASS)
        assertThat(read("classical music")).isEqualTo(ReplyStatus.UNKNOWN)
    }
}
