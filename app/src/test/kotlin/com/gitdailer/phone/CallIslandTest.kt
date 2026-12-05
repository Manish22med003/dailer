package com.gitdailer.phone

import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.CallsState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CallIslandTest {
    private fun call(state: CallState) = CallSnapshot(id = "c", state = state, isIncoming = true, number = "+911234567890", isHidden = false)

    @Test fun showsOnlyForALiveCallWhileTheAppIsInTheBackground() {
        assertThat(CallIsland.isLive(CallsState(listOf(call(CallState.ACTIVE))))).isTrue()
        assertThat(CallIsland.isLive(CallsState(listOf(call(CallState.HOLDING))))).isTrue()
        assertThat(CallIsland.isLive(CallsState(listOf(call(CallState.RINGING))))).isFalse()
        assertThat(CallIsland.isLive(CallsState())).isFalse()
        assertThat(CallIsland.shouldShow(live = true, appInForeground = false, enabled = true)).isTrue()
        assertThat(CallIsland.shouldShow(live = true, appInForeground = true, enabled = true)).isFalse()
        assertThat(CallIsland.shouldShow(live = true, appInForeground = false, enabled = false)).isFalse()
        assertThat(CallIsland.shouldShow(live = false, appInForeground = false, enabled = true)).isFalse()
    }
}
