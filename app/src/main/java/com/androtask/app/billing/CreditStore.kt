package com.androtask.app.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.androtask.app.ai.AiCredits
import com.androtask.app.ai.CreditPack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Sells AI Pro credit packs through Google Play Billing (consumable in-app products).
 *
 * A purchase adds its credits to [AiCredits] first and is then consumed so it can be bought
 * again. If the app dies in between, Google Play re-delivers the purchase on the next
 * [connect]; [AiCredits.grant] ignores the repeat because it remembers the purchase token.
 */
class CreditStore(context: Context, private val credits: AiCredits) : PurchasesUpdatedListener {

    data class Offer(val pack: CreditPack, val price: String, val details: ProductDetails)

    sealed interface State {
        data object Connecting : State
        data class Unavailable(val reason: String) : State
        data class Ready(val offers: List<Offer>) : State
    }

    private val _state = MutableStateFlow<State>(State.Connecting)
    val state: StateFlow<State> = _state.asStateFlow()

    /** The latest purchase outcome for the UI ("Added 50 credits"), cleared with [clearMessage]. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    private val client = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private var started = false

    /** Connects to Google Play, loads prices and finishes any purchase that wasn't counted yet. */
    fun connect() {
        if (started) { if (_state.value is State.Ready) finishPendingPurchases(); return }
        started = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingResponseCode.OK) {
                    loadOffers()
                    finishPendingPurchases()
                } else {
                    started = false
                    _state.value = State.Unavailable(
                        "Google Play purchases aren't available on this device right now (${describe(result)}).",
                    )
                }
            }

            override fun onBillingServiceDisconnected() {
                // enableAutoServiceReconnection() reconnects on the next call.
            }
        })
    }

    private fun loadOffers() {
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            CreditPack.entries.map {
                QueryProductDetailsParams.Product.newBuilder().setProductId(it.productId).setProductType(ProductType.INAPP).build()
            },
        ).build()
        client.queryProductDetailsAsync(params) { result, details ->
            val offers = details.productDetailsList.mapNotNull { d ->
                val pack = CreditPack.forProduct(d.productId) ?: return@mapNotNull null
                val price = d.oneTimePurchaseOfferDetails?.formattedPrice ?: return@mapNotNull null
                Offer(pack, price, d)
            }.sortedBy { it.pack.credits }
            _state.value = when {
                offers.isNotEmpty() -> State.Ready(offers)
                result.responseCode != BillingResponseCode.OK ->
                    State.Unavailable("Couldn't load credit packs from Google Play (${describe(result)}).")
                else -> State.Unavailable("Credit packs aren't on sale yet. Install the app from Google Play to buy them.")
            }
        }
    }

    fun buy(activity: Activity, offer: Offer) {
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(offer.details).build()),
        ).build()
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingResponseCode.OK) _message.value = "Couldn't start the purchase (${describe(result)})."
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingResponseCode.OK -> purchases.orEmpty().forEach(::handle)
            BillingResponseCode.USER_CANCELED -> Unit
            // Bought before but not consumed yet (e.g. the app closed mid-purchase): count it now.
            BillingResponseCode.ITEM_ALREADY_OWNED -> finishPendingPurchases()
            else -> _message.value = "The purchase didn't go through (${describe(result)})."
        }
    }

    private fun finishPendingPurchases() {
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build()) { result, purchases ->
            if (result.responseCode == BillingResponseCode.OK) purchases.forEach(::handle)
        }
    }

    private fun handle(p: Purchase) {
        when (p.purchaseState) {
            Purchase.PurchaseState.PENDING ->
                _message.value = "Payment pending. Your credits are added as soon as the payment completes."
            Purchase.PurchaseState.PURCHASED -> {
                val added = p.products.mapNotNull(CreditPack::forProduct).sumOf { it.credits } * p.quantity.coerceAtLeast(1)
                if (added > 0 && credits.grant(p.purchaseToken, added)) _message.value = "Added $added AI credits. Thank you!"
                // Consume so the pack can be bought again; credits were already counted above.
                client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { _, _ -> }
            }
            else -> Unit
        }
    }

    fun close() {
        if (client.isReady) client.endConnection()
    }

    private fun describe(r: BillingResult) = r.debugMessage.ifBlank { "code ${r.responseCode}" }
}
