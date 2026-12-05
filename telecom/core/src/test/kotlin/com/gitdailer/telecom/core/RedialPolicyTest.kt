package com.gitdailer.telecom.core

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RedialPolicyTest {
    private fun ended(kind: DisconnectKind, incoming: Boolean = false, connected: Long? = null, emergency: Boolean = false) =
        CallSnapshot(id = "c", state = CallState.DISCONNECTED, isIncoming = incoming, number = "+911234567890", isHidden = false,
            isEmergency = emergency, connectedAtMillis = connected, disconnect = DisconnectInfo(kind))

    @Test fun busyOutgoingRedialsAutomaticallyUpToThreeTimes() {
        val c = ended(DisconnectKind.BUSY)
        assertThat(RedialPolicy.offer(c)).isTrue()
        assertThat(RedialPolicy.auto(c, 0)).isTrue()
        assertThat(RedialPolicy.auto(c, RedialPolicy.MAX_AUTO)).isFalse()
    }

    @Test fun unansweredOffersManualRedialOnly() {
        val c = ended(DisconnectKind.REMOTE)
        assertThat(RedialPolicy.offer(c)).isTrue()
        assertThat(RedialPolicy.auto(c, 0)).isFalse()
    }

    @Test fun neverForConnectedIncomingEmergencyOrErrors() {
        assertThat(RedialPolicy.offer(ended(DisconnectKind.BUSY, connected = 1L))).isFalse()
        assertThat(RedialPolicy.offer(ended(DisconnectKind.BUSY, incoming = true))).isFalse()
        assertThat(RedialPolicy.offer(ended(DisconnectKind.BUSY, emergency = true))).isFalse()
        assertThat(RedialPolicy.offer(ended(DisconnectKind.ERROR))).isFalse()
        assertThat(RedialPolicy.offer(ended(DisconnectKind.LOCAL))).isFalse()
    }
}
