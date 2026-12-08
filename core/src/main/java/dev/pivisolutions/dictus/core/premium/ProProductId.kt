package dev.pivisolutions.dictus.core.premium

/**
 * The product identifiers Dictus Pro is sold under, the same strings as iOS `ProProductID`
 * (DictusCore/Subscription/ProProductID.swift, #215).
 *
 * **To create in the Play Console** (#5): none of them exists there yet. An identifier is
 * permanent once its product exists, so they are created with exactly these strings: Play
 * accepts lowercase letters, digits, periods and underscores. Prices live in the Console and are
 * read from the store at run time, never written here.
 */
object ProProductId {

    /** Subscription, renewed every month: one base plan, `P1M`, no offer. */
    const val MONTHLY = "solutions.pivi.dictus.pro.monthly"

    /** Subscription, renewed every year: one base plan, `P1Y`, no offer. Preselected. */
    const val YEARLY = "solutions.pivi.dictus.pro.yearly"

    /**
     * One-time product, never consumed (iOS #54, #350). The `2` is iOS's: App Store Connect
     * retired the first identifier, and the same string on both stores keeps one name per plan.
     */
    const val LIFETIME = "solutions.pivi.dictus.pro.lifetime2"

    /** The two subscriptions, queried as `SUBS`. */
    val subscriptions: List<String> = listOf(MONTHLY, YEARLY)

    /** The one-time product, queried as `INAPP`. */
    val oneTime: List<String> = listOf(LIFETIME)

    /** Every identifier a purchase may carry to count as Pro. */
    val all: Set<String> = (subscriptions + oneTime).toSet()
}
