package com.gitdailer.feature.assistant

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.gitdailer.core.common.AccountProvider
import com.gitdailer.core.common.AppLog
import com.gitdailer.data.preferences.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** The AI Assistant's Play products (owner pricing 2026-12-05). */
object AssistantProducts {
    /** ₹999/month: the assistant number, 100 minutes a month and Pro. */
    const val SUBSCRIPTION = "ai_assistant_monthly"
    /** Prepaid minute packs at ₹10/min. */
    val PACKS = listOf("minutes_30", "minutes_60", "minutes_120")
    val ALL = listOf(SUBSCRIPTION) + PACKS

    fun isSubscription(productId: String) = productId == SUBSCRIPTION
}

/**
 * Finishing a purchase: the server verifies it first; only after HTTP 200 is a subscription acknowledged or a
 * pack consumed. Unverified purchases stay unacknowledged, so Play refunds them automatically.
 */
object PurchaseFinisher {
    suspend fun finish(
        productId: String,
        verify: suspend () -> Boolean,
        acknowledge: suspend () -> Unit,
        consume: suspend () -> Unit,
    ): Boolean {
        if (!verify()) return false
        if (AssistantProducts.isSubscription(productId)) acknowledge() else consume()
        return true
    }
}

/** Where the Plans screen is: still asking Google Play, Play couldn't be reached (or has no plans to show), or shown. */
enum class PlansState {
    LOADING, UNAVAILABLE, LOADED;

    companion object {
        /** After a load: [connected] = Play Billing answered; [products] = how many plans it returned. */
        fun of(connected: Boolean, products: Int): PlansState = if (connected && products > 0) LOADED else UNAVAILABLE
    }
}

/** A product as the Plans screen shows it. */
data class PlanItem(val productId: String, val title: String, val price: String, internal val details: ProductDetails)

@Singleton
class AssistantBilling @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accounts: AccountProvider,
    private val settings: SettingsRepository,
    private val repo: AssistantRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _items = MutableStateFlow<List<PlanItem>>(emptyList())
    val items: StateFlow<List<PlanItem>> = _items.asStateFlow()
    private val _state = MutableStateFlow(PlansState.LOADING)
    /** Loading until Play answers; [PlansState.UNAVAILABLE] when it can't be reached, so the screen can offer Retry. */
    val state: StateFlow<PlansState> = _state.asStateFlow()
    private val _message = MutableStateFlow<Int?>(null)
    /** A short result for the user (string resource), or null. */
    val message: StateFlow<Int?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    private val client: BillingClient by lazy {
        BillingClient.newBuilder(context)
            .setListener { result, purchases ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) purchases?.forEach { p -> scope.launch { handle(p) } }
            }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
    }

    private suspend fun connected(): Boolean {
        if (client.isReady) return true
        val done = CompletableDeferred<Boolean>()
        runCatching {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(r: BillingResult) { done.complete(r.responseCode == BillingClient.BillingResponseCode.OK) }
                override fun onBillingServiceDisconnected() { done.complete(false) }
            })
        }.onFailure { done.complete(false) }
        return done.await()
    }

    /** Loads prices and re-checks existing purchases (renewals, purchases finished on another device). */
    fun refresh() = scope.launch {
        if (_items.value.isEmpty()) _state.value = PlansState.LOADING
        if (!connected()) { _state.value = PlansState.of(connected = false, products = _items.value.size); return@launch }
        val subs = query(BillingClient.ProductType.SUBS, listOf(AssistantProducts.SUBSCRIPTION))
        val packs = query(BillingClient.ProductType.INAPP, AssistantProducts.PACKS)
        _items.value = (subs + packs).sortedBy { AssistantProducts.ALL.indexOf(it.productId) }.map { d ->
            val price = d.subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
                ?: d.oneTimePurchaseOfferDetails?.formattedPrice.orEmpty()
            PlanItem(d.productId, d.name, price, d)
        }
        _state.value = PlansState.of(connected = true, products = _items.value.size)
        for (type in listOf(BillingClient.ProductType.SUBS, BillingClient.ProductType.INAPP)) {
            // Only a real answer counts: a failed query returns an empty list, which must not read as "not subscribed".
            val owned = CompletableDeferred<List<Purchase>?>()
            client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(type).build()) { r, list ->
                owned.complete(if (r.responseCode == BillingClient.BillingResponseCode.OK) list else null)
            }
            val list = owned.await() ?: continue
            if (type == BillingClient.ProductType.SUBS) {
                settings.setAssistantSubscribed(list.any { AssistantProducts.SUBSCRIPTION in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED })
            }
            list.filter { !it.isAcknowledged }.forEach { handle(it) }
        }
    }

    private suspend fun query(type: String, ids: List<String>): List<ProductDetails> {
        val params = QueryProductDetailsParams.newBuilder().setProductList(ids.map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(type).build()
        }).build()
        val out = CompletableDeferred<List<ProductDetails>>()
        runCatching { client.queryProductDetailsAsync(params) { _, result -> out.complete(result.productDetailsList) } }
            .onFailure { out.complete(emptyList()) }
        return out.await()
    }

    fun buy(activity: Activity, item: PlanItem) {
        val p = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(item.details)
        item.details.subscriptionOfferDetails?.firstOrNull()?.offerToken?.let { p.setOfferToken(it) }
        runCatching { client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(p.build())).build()) }
            .onFailure { AppLog.w("billing flow failed", it) }
    }

    private suspend fun handle(p: Purchase) {
        if (p.purchaseState != Purchase.PurchaseState.PURCHASED || p.isAcknowledged) return
        val productId = p.products.firstOrNull() ?: return
        val token = runCatching { accounts.idToken() }.getOrNull()
        val ok = PurchaseFinisher.finish(
            productId,
            verify = { withContext(Dispatchers.IO) { AssistantClient.verifyPurchase(token, productId, p.purchaseToken) } },
            acknowledge = {
                val d = CompletableDeferred<Unit>()
                client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { d.complete(Unit) }
                d.await()
                settings.setAssistantSubscribed(true)
            },
            consume = {
                val d = CompletableDeferred<Unit>()
                client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { _, _ -> d.complete(Unit) }
                d.await()
            },
        )
        _message.value = if (ok) R.string.assistant_purchase_done else R.string.assistant_purchase_pending
        if (ok) repo.loadConfig()
    }
}
