package com.gitdailer.core.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BriefFactsTest {
    @Test fun bulletsBecomeSingleFacts() {
        val facts = BriefFacts.split("• 89 conversations, 2 h 5 min in total\n• Last talked today (26 Dec 2026) for 14 sec\n• 5 calls didn't connect this week")
        assertThat(facts).containsExactly("89 conversations, 2 h 5 min in total", "Last talked today (26 Dec 2026) for 14 sec", "5 calls didn't connect this week").inOrder()
        assertThat(facts.map(BriefFacts::kind)).containsExactly(BriefFacts.Kind.TOTAL, BriefFacts.Kind.LAST, BriefFacts.Kind.MISSED).inOrder()
    }

    @Test fun aParagraphIsCutAtSentences() {
        assertThat(BriefFacts.split("You talk often. Mostly in the evening.")).containsExactly("You talk often.", "Mostly in the evening.").inOrder()
    }

    @Test fun trendAndHabit() {
        assertThat(BriefFacts.kind("You're talking more than last month (73 vs 16)")).isEqualTo(BriefFacts.Kind.TREND)
        assertThat(BriefFacts.kind("You usually talk in the afternoon")).isEqualTo(BriefFacts.Kind.HABIT)
    }
}
