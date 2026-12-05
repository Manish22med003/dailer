package com.gitdailer.feature.assistant

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AssistantCodesTest {
    private val n = "+919876543210"

    @Test fun onCodes() {
        assertThat(AssistantCodes.on(ForwardType.NO_ANSWER, n)).isEqualTo("**61*+919876543210*11*20#")
        assertThat(AssistantCodes.on(ForwardType.BUSY, n)).isEqualTo("**67*+919876543210#")
        assertThat(AssistantCodes.on(ForwardType.UNREACHABLE, n)).isEqualTo("**62*+919876543210#")
    }

    @Test fun offAndStatusCodes() {
        assertThat(ForwardType.entries.map(AssistantCodes::off)).containsExactly("##61#", "##67#", "##62#").inOrder()
        assertThat(ForwardType.entries.map(AssistantCodes::status)).containsExactly("*#61#", "*#67#", "*#62#").inOrder()
    }

    @Test fun neverClearsAllForwarding() {
        val all = ForwardType.entries.flatMap { listOf(AssistantCodes.on(it, n), AssistantCodes.off(it), AssistantCodes.status(it)) }
        assertThat(all.none { it.contains("002") || it.contains("##21#") }).isTrue()
    }

    @Test fun normalisesE164() {
        assertThat(AssistantCodes.normalise(" +91 98765-43210 ")).isEqualTo(n)
        assertThat(AssistantCodes.normalise("+1 (555) 010-0199")).isEqualTo("+15550100199")
    }

    @Test fun rejectsNonE164() {
        assertThat(AssistantCodes.normalise("9876543210")).isNull()
        assertThat(AssistantCodes.normalise("+0123456789")).isNull()
        assertThat(AssistantCodes.normalise("+12")).isNull()
        assertThat(AssistantCodes.normalise("")).isNull()
        assertThat(AssistantCodes.normalise("+1234567890123456")).isNull()
    }
}
