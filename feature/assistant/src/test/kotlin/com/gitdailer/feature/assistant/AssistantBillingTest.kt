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
