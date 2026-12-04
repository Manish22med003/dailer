package com.gitdailer.domain.memory

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class SearchMemoryRetentionTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L
    private val docs = listOf(
        Doc(1, Doc.Kind.SEGMENT, "The solar quotation total is 4.2 lakh", 3, 15_000, now - 2 * day, "k1", "Rahul Sharma"),
        Doc(1, Doc.Kind.ACTION, "We decided to go with the 10 kilowatt system", 4, 18_000, now - 2 * day, "k1", "Rahul Sharma", actionKind = ActionKind.DECISION),
        Doc(2, Doc.Kind.SEGMENT, "Priya wants the birthday cake on Saturday", 1, 3_000, now - 40 * day, "k2", "Priya"),
        Doc(2, Doc.Kind.SUMMARY, "Cake order for Priya's party", null, null, now - 40 * day, "k2", "Priya"),
    )
    private val open = listOf(
        OpenItem(10, 1, "I will send the solar quotation on Friday", Party.THEM, "k1", "Rahul Sharma", now - day, 3, 14_000, now - 2 * day, ActionKind.COMMITMENT),
        OpenItem(11, 1, "I'll check the subsidy paperwork", Party.ME, "k1", "Rahul Sharma", now + day, 6, 26_000, now - 2 * day, ActionKind.COMMITMENT),
    )
    private val names = listOf("Rahul Sharma", "Priya")

    @Test fun bm25RanksRelevantSegment() {
        val hits = ConversationSearch(docs).search("solar quotation")
        assertThat(hits.first().doc.conversationId).isEqualTo(1L)
        assertThat(ConversationSearch(docs).search("nonexistent words")).isEmpty()
    }

    @Test fun whatDidRahulPromise() {
        val a = Answerer.answer("What did Rahul promise?", docs, open, names, now)
        assertThat(a.citations.map { it.text }).containsExactly("I will send the solar quotation on Friday")
        assertThat(a.citations.single().startMs).isEqualTo(14_000L)
    }

    @Test fun myPromisesAndOverdue() {
        assertThat(Answerer.answer("what did I promise", docs, open, names, now).citations.single().text).contains("subsidy")
        assertThat(Answerer.answer("anything overdue?", docs, open, names, now).citations.single().text).contains("solar")
    }

    @Test fun decisionsAndTimeWindow() {
        assertThat(Answerer.answer("decisions this week", docs, open, names, now).citations).hasSize(1)
        assertThat(Answerer.answer("cake", docs, open, names, now).citations.map { it.conversationId }).contains(2L)
        assertThat(Answerer.answer("cake this week", docs, open, names, now).found).isFalse()
    }

    @Test fun noMatchSaysSo() {
        val a = Answerer.answer("what about the elephant", docs, open, names, now)
        assertThat(a.found).isFalse()
        assertThat(a.headline).startsWith("Nothing found")
    }

    @Test fun aiAnswerMustBeCitedAndSupported() {
        val c = Answerer.answer("solar quotation", docs, open, names, now).citations
        assertThat(Answerer.acceptAi("The solar quotation total is 4.2 lakh [1].", c)).isNotNull()
        assertThat(Answerer.acceptAi("The quotation is 9 lakh [1].", c)).isNull()
        assertThat(Answerer.acceptAi("The solar quotation total is 4.2 lakh.", c)).isNull()
        assertThat(Answerer.acceptAi("NOT FOUND", c)).isNull()
    }

    @Test fun promiseTrackerDedupes() {
        val anchor = ZonedDateTime.of(2026, 12, 2, 11, 0, 0, 0, ZoneId.of("Asia/Kolkata"))
        val segs = listOf(Segment(0, 0, 1, 1, "I will send the quotation tomorrow"), Segment(1, 2, 3, 1, "Yes I will send the quotation tomorrow for sure"))
        val ex = ActionExtractor.extract(segs, anchor, 2)
        val first = PromiseTracker.proposals(ex, emptyList(), "k")
        assertThat(first).hasSize(1)
        val stored = first.map { TrackedItem(it.dedupeKey, "k", ActionStatus.DISMISSED, null) }
        assertThat(PromiseTracker.proposals(ex, stored, "k")).isEmpty()
        assertThat(PromiseTracker.proposals(ex, stored, "other")).hasSize(1)
    }

    @Test fun factsOnlyFromContactAndConfident() {
        val segs = listOf(
            Segment(0, 0, 1, 0, "My birthday is on 12 March"),
            Segment(1, 0, 1, 1, "My birthday is on 3 June"),
            Segment(2, 0, 1, 1, "I moved to Pune last month", confidence = 0.3f),
            Segment(3, 0, 1, 1, "I prefer WhatsApp over calls"),
        )
        val f = MemoryFacts.suggest(segs, contactSpeaker = 1)
        assertThat(f.map { it.segmentIdx }).containsExactly(1, 3)
        assertThat(MemoryFacts.suggest(segs, contactSpeaker = null)).isEmpty()
    }

    @Test fun retentionRules() {
        val old = RetentionSubject(now - 100 * day, hasAudio = true, hasTranscript = true, pinned = false, favourite = false, override = null)
        assertThat(RetentionPolicy.due(old, RetentionRule(RetentionMode.TRANSCRIPT_ONLY, 30), now)).containsExactly(RetentionStep.DELETE_AUDIO)
        assertThat(RetentionPolicy.due(old, RetentionRule(RetentionMode.SUMMARY_ONLY, 30), now)).containsExactly(RetentionStep.DELETE_AUDIO, RetentionStep.DELETE_TRANSCRIPT)
        assertThat(RetentionPolicy.due(old.copy(createdAt = now - day), RetentionRule(RetentionMode.TRANSCRIPT_ONLY, 30), now)).isEmpty()
        assertThat(RetentionPolicy.due(old.copy(pinned = true), RetentionRule(RetentionMode.DELETE_ALL, 30), now)).isEmpty()
        assertThat(RetentionPolicy.due(old.copy(pinned = true, override = RetentionMode.DELETE_ALL), RetentionRule(RetentionMode.KEEP_ALL, 0), now)).containsExactly(RetentionStep.DELETE_ALL)
        RetentionMode.entries.forEach { assertThat(RetentionPolicy.explain(it)).isNotEmpty() }
    }
}
