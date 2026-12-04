package com.gitdailer.telecom.core

import com.gitdailer.core.model.ReasonCode
import com.gitdailer.core.model.SimAccount
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CallDisplaySelectorTest {
    private fun call(id: String, state: CallState, seq: Long, parent: String? = null) =
        CallSnapshot(id, state, isIncoming = false, number = "1", isHidden = false, sequence = seq, parentId = parent)

    @Test fun `ringing is primary over active`() {
        val s = CallDisplaySelector.select(listOf(call("a", CallState.ACTIVE, 0), call("b", CallState.RINGING, 1)))
        assertThat(s.primary?.id).isEqualTo("b")
        assertThat(s.secondary?.id).isEqualTo("a")
    }

    @Test fun `active is primary over held`() {
        val s = CallDisplaySelector.select(listOf(call("a", CallState.HOLDING, 0), call("b", CallState.ACTIVE, 1)))
        assertThat(s.primary?.id).isEqualTo("b")
        assertThat(s.secondary?.id).isEqualTo("a")
    }

    @Test fun `conference children are never selected`() {
        val s = CallDisplaySelector.select(listOf(
            call("conf", CallState.ACTIVE, 2), call("c1", CallState.ACTIVE, 0, "conf"), call("c2", CallState.ACTIVE, 1, "conf"),
        ))
        assertThat(s.primary?.id).isEqualTo("conf")
        assertThat(s.secondary).isNull()
    }

    @Test fun `disconnected calls ignored`() {
        assertThat(CallDisplaySelector.select(listOf(call("a", CallState.DISCONNECTED, 0))).primary).isNull()
    }

    @Test fun `ties break by arrival`() {
        val s = CallDisplaySelector.select(listOf(call("late", CallState.HOLDING, 5), call("early", CallState.HOLDING, 1)))
        assertThat(s.primary?.id).isEqualTo("early")
        assertThat(s.secondary?.id).isEqualTo("late")
    }
}

class PoliciesTest {
    @Test fun hold() {
        assertThat(CallActionPolicy.holdAction(CallState.ACTIVE, true, null)).isEqualTo(CallActionPolicy.HoldAction.HOLD)
        assertThat(CallActionPolicy.holdAction(CallState.ACTIVE, false, null)).isEqualTo(CallActionPolicy.HoldAction.NONE)
        assertThat(CallActionPolicy.holdAction(CallState.HOLDING, false, null)).isEqualTo(CallActionPolicy.HoldAction.UNHOLD)
        assertThat(CallActionPolicy.holdAction(CallState.HOLDING, true, true)).isEqualTo(CallActionPolicy.HoldAction.NONE)
        assertThat(CallActionPolicy.holdAction(CallState.ACTIVE, true, false)).isEqualTo(CallActionPolicy.HoldAction.NONE)
        assertThat(CallActionPolicy.holdAction(CallState.DIALING, true, true)).isEqualTo(CallActionPolicy.HoldAction.NONE)
    }

    @Test fun answerRejectDtmf() {
        assertThat(CallActionPolicy.canAnswer(CallState.RINGING)).isTrue()
        assertThat(CallActionPolicy.canAnswer(CallState.ACTIVE)).isFalse()
        assertThat(CallActionPolicy.canPlayDtmf(CallState.ACTIVE)).isTrue()
        assertThat(CallActionPolicy.canPlayDtmf(CallState.DIALING)).isFalse()
    }

    @Test fun routes() {
        val all = listOf(AudioRouteType.EARPIECE, AudioRouteType.SPEAKER, AudioRouteType.BLUETOOTH)
        assertThat(AudioRouteSelector.speakerTarget(AudioRouteType.EARPIECE, all)).isEqualTo(AudioRouteType.SPEAKER)
        assertThat(AudioRouteSelector.speakerTarget(AudioRouteType.SPEAKER, all)).isEqualTo(AudioRouteType.EARPIECE)
        assertThat(AudioRouteSelector.speakerTarget(AudioRouteType.SPEAKER, all + AudioRouteType.WIRED_HEADSET)).isEqualTo(AudioRouteType.WIRED_HEADSET)
        assertThat(AudioRouteSelector.speakerTarget(AudioRouteType.SPEAKER, listOf(AudioRouteType.SPEAKER, AudioRouteType.BLUETOOTH))).isEqualTo(AudioRouteType.BLUETOOTH)
        assertThat(AudioRouteSelector.bluetoothTarget(AudioRouteType.BLUETOOTH, all)).isEqualTo(AudioRouteType.EARPIECE)
    }

    @Test fun `missed tracker`() {
        fun t(vararg s: CallState, declined: Boolean = false, kind: DisconnectKind = DisconnectKind.MISSED) = MissedCallTracker().apply {
            s.forEach(::onStateChanged); if (declined) markLocallyDeclined(); onDisconnected(kind)
        }.shouldNotify()
        assertThat(t(CallState.RINGING, CallState.DISCONNECTED)).isTrue()
        assertThat(t(CallState.RINGING, CallState.ACTIVE, CallState.DISCONNECTED)).isFalse()
        assertThat(t(CallState.RINGING, declined = true)).isFalse()
        assertThat(t(CallState.RINGING, kind = DisconnectKind.ANSWERED_ELSEWHERE)).isFalse()
        assertThat(t(CallState.DIALING, CallState.DISCONNECTED)).isFalse()
    }
}

class InCallControlsTest {
    private fun c(id: String, st: CallState, seq: Long = 0, caps: Set<Capability> = setOf(Capability.HOLD, Capability.MUTE), conf: List<String> = emptyList(), incoming: Boolean = false) =
        CallSnapshot(id, st, incoming, "123", false, capabilities = caps, sequence = seq, conferenceableIds = conf)

    @Test fun `single active call`() {
        val x = InCallControls.from(CallsState(listOf(c("a", CallState.ACTIVE)), canAddCall = true))
        assertThat(x.canHold).isTrue(); assertThat(x.canKeypad).isTrue(); assertThat(x.canAddCall).isTrue()
        assertThat(x.canSwap).isFalse(); assertThat(x.canMerge).isFalse(); assertThat(x.showIncoming).isFalse()
    }

    @Test fun `dialing call has no keypad or hold`() {
        val x = InCallControls.from(CallsState(listOf(c("a", CallState.DIALING))))
        assertThat(x.canKeypad).isFalse(); assertThat(x.canHold).isFalse(); assertThat(x.canEnd).isTrue(); assertThat(x.canMute).isTrue()
    }

    @Test fun `call waiting`() {
        val x = InCallControls.from(CallsState(listOf(c("a", CallState.ACTIVE, 0), c("b", CallState.RINGING, 1, caps = setOf(Capability.RESPOND_VIA_TEXT), incoming = true))))
        assertThat(x.showIncoming).isTrue(); assertThat(x.callWaiting).isTrue(); assertThat(x.canRespondViaText).isTrue(); assertThat(x.canMute).isFalse()
    }

    @Test fun `two calls swap and merge`() {
        val x = InCallControls.from(CallsState(listOf(c("a", CallState.HOLDING, 0), c("b", CallState.ACTIVE, 1, conf = listOf("a")))))
        assertThat(x.canSwap).isTrue(); assertThat(x.canMerge).isTrue(); assertThat(x.canAddCall).isFalse(); assertThat(x.canHold).isFalse()
    }

    @Test fun `no calls`() {
        val x = InCallControls.from(CallsState())
        assertThat(x.canEnd).isFalse(); assertThat(x.canMute).isFalse()
    }
}

class SimResolverTest {
    private val a = SimAccount("comp", "1", "Jio", "+91", 0, 0, 1, "in", "Jio", false, false, false)
    private val b = SimAccount("comp", "2", "Vodafone UK", "+44", 0, 1, 2, "gb", "Vodafone", false, false, false)
    private fun r(i: SimResolver.Inputs) = SimResolver.resolve(i)

    @Test fun `no accounts`() { assertThat(r(SimResolver.Inputs(emptyList()))).isEqualTo(SimResolver.Decision.NoAccount) }
    @Test fun `single sim used directly`() { assertThat((r(SimResolver.Inputs(listOf(a))) as SimResolver.Decision.Use).account).isEqualTo(a) }

    @Test fun `precedence chain`() {
        val base = SimResolver.Inputs(listOf(a, b), numberPreferenceKey = b.key, contactPreferenceKey = a.key, lastUsedKey = a.key, systemDefaultKey = a.key)
        assertThat((r(base) as SimResolver.Decision.Use).account).isEqualTo(b)
        assertThat((r(base.copy(explicitKey = a.key)) as SimResolver.Decision.Use).account).isEqualTo(a)
        assertThat((r(base.copy(numberPreferenceKey = null, contactPreferenceKey = b.key)) as SimResolver.Decision.Use).account).isEqualTo(b)
        val last = r(SimResolver.Inputs(listOf(a, b), lastUsedKey = b.key, systemDefaultKey = a.key)) as SimResolver.Decision.Use
        assertThat(last.account).isEqualTo(b); assertThat(last.reason?.code).isEqualTo(ReasonCode.LAST_USED_SIM)
        val def = r(SimResolver.Inputs(listOf(a, b), lastUsedKey = b.key, rememberLastSim = false, systemDefaultKey = a.key)) as SimResolver.Decision.Use
        assertThat(def.account).isEqualTo(a)
    }

    @Test fun `group sim sits between contact and last used`() {
        val g = SimResolver.Inputs(listOf(a, b), groupPreferenceKey = b.key, lastUsedKey = a.key)
        assertThat((r(g) as SimResolver.Decision.Use).account).isEqualTo(b)
        assertThat((r(g.copy(contactPreferenceKey = a.key)) as SimResolver.Decision.Use).account).isEqualTo(a)
    }

    @Test fun `stale preference is skipped`() {
        val d = r(SimResolver.Inputs(listOf(a, b), numberPreferenceKey = "gone/9", systemDefaultKey = b.key)) as SimResolver.Decision.Use
        assertThat(d.account).isEqualTo(b)
    }

    @Test fun `ask suggests same-country sim`() {
        val d = r(SimResolver.Inputs(listOf(a, b), numberRegion = "GB")) as SimResolver.Decision.Ask
        assertThat(d.suggested).isEqualTo(b); assertThat(d.reason?.code).isEqualTo(ReasonCode.SAME_COUNTRY_SIM)
    }

    @Test fun duration() {
        assertThat(CallDuration.format(7)).isEqualTo("0:07")
        assertThat(CallDuration.format(754)).isEqualTo("12:34")
        assertThat(CallDuration.format(3723)).isEqualTo("1:02:03")
    }
}
