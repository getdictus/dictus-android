package dev.pivisolutions.dictus.core.premium

/**
 * The period suffix a price may carry, iOS `ProPlanPeriod` (ProPlanPeriod.swift, #350):
 * « 39,99 €/an », « 4,99 €/mois », or the bare price.
 */
enum class ProPlanPeriod {
    MONTHLY,
    YEARLY,

    /** No suffix: a one-time purchase, or a duration Dictus does not sell. */
    UNLABELLED;

    companion object {
        /**
         * From the store's ISO 8601 billing period (`P1M`, `P1Y`), null for a one-time product.
         *
         * WHY only `P1M` and `P1Y`: a Play base plan can also renew every 3 or 6 months, and
         * « /mois » under a six-month price would be false, as iOS checks the length too. Anything
         * else gets the bare price, less informative but never wrong.
         */
        fun fromBillingPeriod(billingPeriod: String?): ProPlanPeriod = when (billingPeriod) {
            "P1M" -> MONTHLY
            "P1Y" -> YEARLY
            else -> UNLABELLED
        }
    }
}

/**
 * One plan as the store prices it (#5): what the paywall draws, nothing it would have to write.
 *
 * @param formattedPrice the price as the store formats it for the user's country, « 39,99 € ».
 * @param priceMicros the same amount in millionths of [currencyCode], for the per-month
 *   equivalent and the discount badge.
 */
data class ProPlan(
    val productId: String,
    val formattedPrice: String,
    val priceMicros: Long,
    val currencyCode: String,
    val period: ProPlanPeriod,
)

/** The plans a [ProUnlocker] offers, for the paywall. */
sealed interface ProOffers {

    /** Asked to the store, no answer yet: the CTA reads « … », as iOS before StoreKit answers. */
    data object Loading : ProOffers

    /**
     * Nothing to sell: no store connection, or no product found under [ProProductId]. What the
     * paywall shows until the Play Console has the products (#5).
     */
    data object Unavailable : ProOffers

    /** The plans found, in no particular order: the paywall orders them ([ProPaywallPlans]). */
    data class Loaded(val plans: List<ProPlan>) : ProOffers
}

/** Where the last purchase or restore stands, iOS `SubscriptionManager.PurchaseState`. */
sealed interface ProPurchaseState {
    data object Idle : ProPurchaseState

    /** The store's sheet is up, or a restore is running: the CTA shows a spinner. */
    data object Purchasing : ProPurchaseState

    /**
     * Paid by a means that settles later (cash, some bank transfers): nothing is unlocked until
     * the store says the payment went through, at the next launch at the latest.
     */
    data object Pending : ProPurchaseState

    /** A purchase or a restore found Pro: the thank-you screen. */
    data object Purchased : ProPurchaseState

    /** The store refused. [code] is its response code, for the log. */
    data class Failed(val code: Int) : ProPurchaseState
}
