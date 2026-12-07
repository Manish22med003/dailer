package com.gitdailer.domain.protection

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SpamLearnerTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private fun seen(d: String, ago: Long, bad: Boolean = true, talked: Boolean = false, saved: Boolean = false) = SpamLearner.Seen(d, now - ago, bad, talked, saved)

    @Test fun campaignCountsSimilarUnknownNumbersToday() {
        val s = listOf(seen("9876543101", hour), seen("9876543202", 2 * hour), seen("9876543303", 30 * hour), seen("9876543404", hour, saved = true))
        assertThat(SpamLearner.campaignToday(s, "9876543999", now)).isEqualTo(2)
    }

    @Test fun learnedBlockIgnoresNumbersYouTalkedTo() {
        val s = listOf(seen("9876501111", 24 * hour), seen("9876502222", 48 * hour), seen("9876503333", 72 * hour),
            seen("9876504444", hour, bad = false, talked = true))
        assertThat(SpamLearner.learnedBlock(s, "9876509999", now)).isEqualTo(3)
    }

    @Test fun telemarketingSeriesAndReasons() {
        val f = CallFacts("14012345678", "+9114012345678", isHidden = false, minuteOfDay = 12 * 60, samePrefixCallsToday = 3)
        val score = SpamScorer.score(f)
        assertThat(score.probability).isAtLeast(SpamScorer.WARN_THRESHOLD)
        val reasons = SpamScorer.reasonsOf(SpamScorer.detail(score))
        assertThat(reasons.first()).isEqualTo(SpamScorer.Feature.TELEMARKETING_SERIES)
        assertThat(reasons).contains(SpamScorer.Feature.CAMPAIGN_BURST)
    }

    @Test fun bankSeriesIsNotSpam() {
        val f = CallFacts("16001234567", "+9116001234567", isHidden = false, minuteOfDay = 12 * 60, lineType = LineType.SHARED_COST)
        assertThat(SpamScorer.score(f).probability).isLessThan(SpamScorer.WARN_THRESHOLD)
    }
}
