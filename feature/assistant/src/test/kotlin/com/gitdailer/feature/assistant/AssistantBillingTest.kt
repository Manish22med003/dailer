package com.gitdailer.feature.assistant

import com.gitdailer.core.common.ProStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AssistantBillingTest {
    @Test fun productList() {
        assertThat(AssistantProducts.ALL).containsExactly("ai_assistant_monthly", "minutes_30", "minutes_60", "minutes_120").inOrder()
        assertThat(AssistantProducts.isSubscription("ai_assistant_monthly")).isTrue()
        assertThat(AssistantProducts.PACKS.none(AssistantProducts::isSubscription)).isTrue()
    }

    @Test fun plansStateTellsUnavailableFromLoaded() {
        // Play Billing didn't connect: never "Loading…" for ever.
        assertThat(PlansState.of(connected = false, products = 0)).isEqualTo(PlansState.UNAVAILABLE)
        // Connected but Play returned no plans (query failed, products not published for this account).
        assertThat(PlansState.of(connected = true, products = 0)).isEqualTo(PlansState.UNAVAILABLE)
        assertThat(PlansState.of(connected = true, products = 4)).isEqualTo(PlansState.LOADED)
        // A later refresh that can't connect keeps showing the plans already loaded.
        assertThat(PlansState.of(connected = false, products = 4)).isEqualTo(PlansState.UNAVAILABLE)
    }

    private class Calls { val log = mutableListOf<String>() }

    private suspend fun finish(id: String, verified: Boolean, c: Calls) = PurchaseFinisher.finish(id,
        verify = { c.log += "verify"; verified }, acknowledge = { c.log += "ack" }, consume = { c.log += "consume" })

    @Test fun subscriptionAcknowledgedOnlyAfterServer200() = runTest {
        val ok = Calls()
        assertThat(finish(AssistantProducts.SUBSCRIPTION, true, ok)).isTrue()
        assertThat(ok.log).containsExactly("verify", "ack").inOrder()
        val refused = Calls()
        assertThat(finish(AssistantProducts.SUBSCRIPTION, false, refused)).isFalse()
        assertThat(refused.log).containsExactly("verify")
    }

    @Test fun packsConsumedOnlyAfterServer200() = runTest {
        val ok = Calls()
        assertThat(finish("minutes_60", true, ok)).isTrue()
        assertThat(ok.log).containsExactly("verify", "consume").inOrder()
        val refused = Calls()
        finish("minutes_60", false, refused)
        assertThat(refused.log).containsExactly("verify")
    }

    @Test fun activeSubscriptionIncludesPro() {
        val now = 1_800_000_000_000L
        assertThat(ProStatus.isPro(null, now, purchased = true, enforced = true)).isTrue()
        assertThat(ProStatus.isPro(null, now, purchased = false, enforced = true)).isFalse()
    }
}
