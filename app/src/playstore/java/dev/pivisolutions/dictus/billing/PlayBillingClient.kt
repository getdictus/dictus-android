package dev.pivisolutions.dictus.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import dev.pivisolutions.dictus.core.premium.ProProductId
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import kotlin.coroutines.resume

/**
 * [PlayBilling] over the real `BillingClient` (Play Billing Library 9, #5).
 *
 * Built only once the debug switch is on (`PlayStoreUnlocker`), so with it off the library is
 * never even instantiated. The client reconnects by itself after the Play Store service drops
 * (`enableAutoServiceReconnection`), and pending purchases are allowed for one-time products,
 * which Play requires from every app.
 */
class PlayBillingClient(context: Context) : PlayBilling {

    private val updateChannel = Channel<PlayPurchasesUpdate>(Channel.UNLIMITED)
    override val updates: Flow<PlayPurchasesUpdate> = updateChannel.receiveAsFlow()

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener { result, purchases -> updateChannel.trySend(update(result, purchases)) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    /** What the last [queryProducts] found, needed to open the purchase sheet. */
    @Volatile
    private var details: Map<String, ProductDetails> = emptyMap()

    override suspend fun connect(): Boolean {
        if (client.isReady) return true
        return suspendCancellableCoroutine { continuation ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (result.responseCode != BillingResponseCode.OK) log("connect", result)
                    if (continuation.isActive) continuation.resume(result.responseCode == BillingResponseCode.OK)
                }

                override fun onBillingServiceDisconnected() {
                    Timber.w("playBilling action=disconnected")
                    if (continuation.isActive) continuation.resume(false)
                }
            })
        }
    }

    override suspend fun queryProducts(): List<PlayProduct>? {
        val subscriptions = queryDetails(ProductType.SUBS, ProProductId.subscriptions)
        val oneTime = queryDetails(ProductType.INAPP, ProProductId.oneTime)
        if (subscriptions == null && oneTime == null) return null
        val found = subscriptions.orEmpty() + oneTime.orEmpty()
        details = found.associateBy { it.productId }
        return found.mapNotNull(::product)
    }

    override suspend fun queryPurchases(): List<PlayPurchase>? {
        val subscriptions = queryPurchases(ProductType.SUBS) ?: return null
        val oneTime = queryPurchases(ProductType.INAPP) ?: return null
        return (subscriptions + oneTime).map(::purchase)
    }

    override suspend fun acknowledge(purchaseToken: String): Boolean = suspendCancellableCoroutine { continuation ->
        val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchaseToken).build()
        client.acknowledgePurchase(params) { result ->
            if (result.responseCode != BillingResponseCode.OK) log("acknowledge", result)
            continuation.resume(result.responseCode == BillingResponseCode.OK)
        }
    }

    override fun launchPurchase(activity: Activity, productId: String): PlayLaunchResult {
        val productDetails = details[productId] ?: return PlayLaunchResult.Failed(BillingResponseCode.ITEM_UNAVAILABLE)
        val params = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)
            .apply { offerToken(productDetails)?.let(::setOfferToken) }
            .build()
        val result = client.launchBillingFlow(
            activity,
            BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params)).build(),
        )
        return when (result.responseCode) {
            BillingResponseCode.OK -> PlayLaunchResult.Launched
            BillingResponseCode.USER_CANCELED -> PlayLaunchResult.Cancelled
            BillingResponseCode.ITEM_ALREADY_OWNED -> PlayLaunchResult.AlreadyOwned
            else -> PlayLaunchResult.Failed(result.responseCode).also { log("launch", result) }
        }
    }

    private suspend fun queryDetails(type: String, ids: List<String>): List<ProductDetails>? =
        suspendCancellableCoroutine { continuation ->
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(
                    ids.map { QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(type).build() },
                )
                .build()
            client.queryProductDetailsAsync(params) { result, found ->
                if (result.responseCode != BillingResponseCode.OK) log("queryProducts type=$type", result)
                // A product missing from the Console comes back in the unfetched list, not as an
                // error: name it, it is the whole diagnosis (iOS logs the same, #350).
                found.unfetchedProductList.forEach { Timber.w("playBilling action=unfetched product=%s", it.productId) }
                continuation.resume(found.productDetailsList.takeIf { result.responseCode == BillingResponseCode.OK })
            }
        }

    private suspend fun queryPurchases(type: String): List<Purchase>? = suspendCancellableCoroutine { continuation ->
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(type).build()) { result, purchases ->
            if (result.responseCode != BillingResponseCode.OK) log("queryPurchases type=$type", result)
            continuation.resume(purchases.takeIf { result.responseCode == BillingResponseCode.OK })
        }
    }

    private fun update(result: BillingResult, purchases: List<Purchase>?): PlayPurchasesUpdate = when (result.responseCode) {
        BillingResponseCode.OK -> PlayPurchasesUpdate.Purchases(purchases.orEmpty().map(::purchase))
        BillingResponseCode.USER_CANCELED -> PlayPurchasesUpdate.Cancelled
        BillingResponseCode.ITEM_ALREADY_OWNED -> PlayPurchasesUpdate.AlreadyOwned
        else -> PlayPurchasesUpdate.Failed(result.responseCode).also { log("purchasesUpdated", result) }
    }

    private fun product(details: ProductDetails): PlayProduct? {
        if (details.subscriptionOfferDetails != null) {
            // The recurring phase of the base plan: no introductory offer is sold (iOS has none).
            val phase = baseOffer(details)?.pricingPhases?.pricingPhaseList?.lastOrNull() ?: return null
            return PlayProduct(
                productId = details.productId,
                formattedPrice = phase.formattedPrice,
                priceMicros = phase.priceAmountMicros,
                currencyCode = phase.priceCurrencyCode,
                billingPeriod = phase.billingPeriod,
            )
        }
        val oneTime = details.oneTimePurchaseOfferDetails ?: return null
        return PlayProduct(
            productId = details.productId,
            formattedPrice = oneTime.formattedPrice,
            priceMicros = oneTime.priceAmountMicros,
            currencyCode = oneTime.priceCurrencyCode,
            billingPeriod = null,
        )
    }

    /** A subscription's base plan: the offer with no offer id. */
    private fun baseOffer(details: ProductDetails): ProductDetails.SubscriptionOfferDetails? =
        details.subscriptionOfferDetails?.let { offers -> offers.firstOrNull { it.offerId == null } ?: offers.firstOrNull() }

    /** The offer the sheet sells: the base plan, or the one-time product's purchase option. */
    private fun offerToken(details: ProductDetails): String? =
        (baseOffer(details)?.offerToken ?: details.oneTimePurchaseOfferDetails?.offerToken)?.takeIf { it.isNotEmpty() }

    private fun purchase(purchase: Purchase) = PlayPurchase(
        productIds = purchase.products,
        state = when (purchase.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> PlayPurchase.State.PURCHASED
            Purchase.PurchaseState.PENDING -> PlayPurchase.State.PENDING
            else -> PlayPurchase.State.UNSPECIFIED
        },
        purchaseToken = purchase.purchaseToken,
        isAcknowledged = purchase.isAcknowledged,
    )

    private fun log(action: String, result: BillingResult) {
        Timber.w("playBilling action=%s code=%d message=%s", action, result.responseCode, result.debugMessage)
    }
}
