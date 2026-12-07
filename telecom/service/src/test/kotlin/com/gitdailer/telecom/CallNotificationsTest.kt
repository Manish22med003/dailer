package com.gitdailer.telecom

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.telecom.PhoneAccountHandle
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.gitdailer.core.model.Reason
import com.gitdailer.core.model.ReasonCode
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.model.SimAccount
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.sim.SimRepository
import com.gitdailer.telecom.core.CallSnapshot
import com.gitdailer.telecom.core.CallState
import com.gitdailer.telecom.core.CallsState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CallNotificationsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var n: CallNotifications

    private object Sims : SimRepository {
        override val accounts: StateFlow<List<SimAccount>> = MutableStateFlow(emptyList())
        override fun refresh() = Unit
        override fun handleFor(simKey: String): PhoneAccountHandle? = null
        override fun accountFor(handle: PhoneAccountHandle): SimAccount? = null
        override fun accountForKey(simKey: String?): SimAccount? = null
        override fun defaultOutgoing(): SimAccount? = null
        override fun regionIso(simKey: String?) = "US"
    }

    private object Intents : CallUiIntents {
        override fun inCallScreen(context: Context) = Intent("test.INCALL")
        override fun recents(context: Context) = Intent("test.RECENTS")
        override fun dial(context: Context, number: String) = Intent("test.DIAL")
    }

    @Before fun setUp() {
        n = CallNotifications(context, Intents, PhoneNumbers(), Sims)
        n.ensureChannels()
    }

    private fun call(state: CallState, name: String? = "Ada Lovelace", hidden: Boolean = false, incoming: Boolean = true) = CallSnapshot(
        id = "1", state = state, isIncoming = incoming, number = if (hidden) "" else "+12025550123", isHidden = hidden, displayName = name,
    )

    @Test fun incomingCallUsesHighPriorityChannelAndFullScreenIntent() {
        val notification = n.buildCallNotification(CallsState(listOf(call(CallState.RINGING))), privateOnLockScreen = false)!!
        assertThat(notification.channelId).isEqualTo(CallNotifications.CH_INCOMING)
        assertThat(notification.fullScreenIntent).isNotNull()
        assertThat(notification.category).isEqualTo(Notification.CATEGORY_CALL)
        assertThat(notification.extras.getString(NotificationCompat.EXTRA_TITLE)).isEqualTo("Ada Lovelace")
        assertThat(notification.flags and Notification.FLAG_ONGOING_EVENT).isNotEqualTo(0)
    }

    @Test fun ongoingCallUsesOngoingChannelWithoutFullScreen() {
        val active = call(CallState.ACTIVE).copy(connectedAtMillis = 1_000L)
        val notification = n.buildCallNotification(CallsState(listOf(active)), privateOnLockScreen = false)!!
        assertThat(notification.channelId).isEqualTo(CallNotifications.CH_ONGOING)
        assertThat(notification.fullScreenIntent).isNull()
        assertThat(notification.`when`).isEqualTo(1_000L)
    }

    @Test fun privateLockScreenHidesCallerInPublicVersion() {
        val notification = n.buildCallNotification(CallsState(listOf(call(CallState.RINGING))), privateOnLockScreen = true)!!
        assertThat(notification.visibility).isEqualTo(Notification.VISIBILITY_PRIVATE)
        val pub = notification.publicVersion
        assertThat(pub).isNotNull()
        assertThat(pub.extras.getString(NotificationCompat.EXTRA_TITLE)).doesNotContain("Ada")
    }

    @Test fun fallbackStyleHasExplicitActions() {
        val notification = n.buildCallNotification(CallsState(listOf(call(CallState.RINGING))), privateOnLockScreen = false, useCallStyle = false)!!
        // Decline, Answer, and Reply (preset texts as RemoteInput choices, shown on watches).
        assertThat(notification.actions).hasLength(3)
        assertThat(notification.actions[2].remoteInputs.single().choices).isNotEmpty()
    }

    @Test fun titlesForUnknownAndHiddenCallers() {
        assertThat(n.titleFor(call(CallState.ACTIVE, name = null))).isEqualTo("(202) 555-0123")
        assertThat(n.titleFor(call(CallState.ACTIVE, name = null, hidden = true))).isEqualTo(context.getString(R.string.call_private))
    }

    @Test fun silencedCallShowsLocalizedReason() {
        val silenced = call(CallState.RINGING, name = null).copy(protection = RuleAction.SILENCE, protectionReasons = listOf(Reason(ReasonCode.QUIET_HOURS)))
        val notification = n.buildCallNotification(CallsState(listOf(silenced)), privateOnLockScreen = false)!!
        assertThat(notification.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()).contains(context.getString(R.string.reason_quiet_hours))
    }

    @Test fun noCallsMeansNoNotification() {
        assertThat(n.buildCallNotification(CallsState(), privateOnLockScreen = false)).isNull()
    }
}
