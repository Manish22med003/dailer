package com.gitdailer.core.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StripReasoningTest {
    @Test fun removesThinkBlocks() {
        assertThat(LocalModelEngine.stripReasoning("<think>\nhmm\n</think>\n\nIn a meeting, call you soon.")).isEqualTo("In a meeting, call you soon.")
        assertThat(LocalModelEngine.stripReasoning("<think>never closed")).isEmpty()
        assertThat(LocalModelEngine.stripReasoning("Plain answer")).isEqualTo("Plain answer")
    }
}
