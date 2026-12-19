package dev.pivisolutions.dictus.billing

import android.app.Activity
import kotlinx.coroutines.flow.Flow

/**
 * What [PlayStoreUnlocker] needs from Google Play Billing, and nothing else (#5).
 *
 * WHY an interface over `BillingClient`: the client only talks to the Play Store app, which a
 * unit test does not have. Behind this seam the unlocker's rules (what grants Pro, what never
 * takes it away, what a lost connection leaves alone) are tested against a fake;
 * [PlayBillingClient] is the one place the real library is called.
 *
 * Every call returns null, or false, when the store could not answer: the caller keeps what it
 * knew rather than reading « no purchase » into a failure.
 */
interface PlayBilling {

    /** What the purchase listener delivers: a purchase made in the app, or out of it while it runs. */
    val updates: Flow<PlayPurchasesUpdate>

    /** Connects if needed. False when the Play Store cannot be reached. */
    suspend fun connect(): Boolean

    /** The products found among [ProProductId][dev.pivisolutions.dictus.core.premium.ProProductId], null on failure. */
    suspend fun queryProducts(): List<PlayProduct>?

    /** Every purchase the account holds, subscriptions and one-time, null if either query failed. */
    suspend fun queryPurchases(): List<PlayPurchase>?

    /** Acknowledges a purchase, which Play refunds after three days otherwise. */
    suspend fun acknowledge(purchaseToken: String): Boolean

    /** Opens Play's purchase sheet for a product found by the last [queryProducts]. */
    fun launchPurchase(activity: Activity, productId: String): PlayLaunchResult
}

/** A product as Play prices it: the base plan of a subscription, the offer of a one-time product. */
data class PlayProduct(
    val productId: String,
    val formattedPrice: String,
    val priceMicros: Long,
    val currencyCode: String,
    /** ISO 8601, `P1M` or `P1Y`; null for a one-time product. */
    val billingPeriod: String?,
)

/** A purchase the store holds for this account. */
data class PlayPurchase(
    val productIds: List<String>,
    val state: State,
    val purchaseToken: String,
    val isAcknowledged: Boolean,
) {
    enum class State { PURCHASED, PENDING, UNSPECIFIED }
}

/** What the purchase listener reports. */
sealed interface PlayPurchasesUpdate {
    data class Purchases(val purchases: List<PlayPurchase>) : PlayPurchasesUpdate
    data object Cancelled : PlayPurchasesUpdate
    data object AlreadyOwned : PlayPurchasesUpdate
    data class Failed(val code: Int) : PlayPurchasesUpdate
}

/** Whether Play's sheet opened. */
sealed interface PlayLaunchResult {
    data object Launched : PlayLaunchResult
    data object Cancelled : PlayLaunchResult
    data object AlreadyOwned : PlayLaunchResult
    data class Failed(val code: Int) : PlayLaunchResult
}
