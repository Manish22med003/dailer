package com.gitdailer.feature.incall

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VoiceCommandsTest {
    @Test fun answers() {
        assertThat(VoiceCommands.parse("Answer")).isEqualTo(VoiceCommand.ANSWER)
        assertThat(VoiceCommands.parse("please pick up")).isEqualTo(VoiceCommand.ANSWER)
    }

    @Test fun declines() {
        assertThat(VoiceCommands.parse("Decline.")).isEqualTo(VoiceCommand.DECLINE)
        assertThat(VoiceCommands.parse("I'm busy")).isEqualTo(VoiceCommand.DECLINE)
    }

    @Test fun unclearOrUnrelated() {
        assertThat(VoiceCommands.parse("answer no decline")).isNull()
        assertThat(VoiceCommands.parse("who is calling")).isNull()
        assertThat(VoiceCommands.parse("answering machine")).isNull()
    }
}
