package dev.pivisolutions.dictus.core.premium

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Which plans the paywall shows and what it says about their prices, after iOS
 * `ProPaywallPlans` (ProPaywallPlans.swift, #724) and `PaywallView.planSelector`.
 *
 * Two plans in view, the yearly (preselected) and the lifetime, the monthly behind « Voir toutes
 * les formules ». iOS's offer of the monthly plan when the end-of-trial paywall closes is left
 * out: Android has no trial.
 */
object ProPaywallPlans {

    /** The plan checked when the paywall opens, iOS `selectedProductID = ProProductID.yearly`. */
    const val DEFAULT_SELECTION = ProProductId.YEARLY

    /** The rows in drawing order: yearly, monthly, lifetime, as iOS. */
    val rowOrder: List<String> = listOf(ProProductId.YEARLY, ProProductId.MONTHLY, ProProductId.LIFETIME)

    /**
     * Whether a plan's row is drawn. The selected plan always is, so the checked row, the CTA and
     * the charge never disagree (iOS `isVisible`).
     */
    fun isVisible(productId: String, showsAllPlans: Boolean, selectedId: String): Boolean =
        productId != ProProductId.MONTHLY || showsAllPlans || selectedId == ProProductId.MONTHLY

    /** Whether « Voir toutes les formules » is drawn: only while it would reveal a loaded monthly. */
    fun showsSeeAllPlansLink(loaded: Set<String>, showsAllPlans: Boolean, selectedId: String): Boolean =
        ProProductId.MONTHLY in loaded && !isVisible(ProProductId.MONTHLY, showsAllPlans, selectedId)

    /**
     * The selection once the plans are known, iOS `reconcileSelection`: kept while its plan
     * loaded, otherwise the cheapest plan that did, so a missing yearly can only ever demote the
     * user to a cheaper plan, never put the lifetime under a button they read as yearly.
     */
    fun reconcileSelection(selectedId: String, plans: List<ProPlan>): String? =
        if (plans.any { it.productId == selectedId }) selectedId else plans.minByOrNull { it.priceMicros }?.productId

    /** The yearly price over twelve, « 3,33 € », iOS `perMonthEquivalent`. */
    fun perMonthEquivalent(yearly: ProPlan, locale: Locale): String =
        currencyFormat(yearly.currencyCode, locale).format(yearly.priceMicros / 12.0 / MICROS)

    /**
     * The yearly plan's saving over twelve months, as a whole percentage (33 for « -33 % »), iOS
     * `discountBadgeText`; null without both prices in one currency, or with no saving.
     */
    fun yearlyDiscountPercent(yearly: ProPlan?, monthly: ProPlan?): Int? {
        if (yearly == null || monthly == null || monthly.priceMicros <= 0) return null
        if (yearly.currencyCode != monthly.currencyCode) return null
        val percent = ((1 - yearly.priceMicros.toDouble() / (monthly.priceMicros * 12.0)) * 100).roundToInt()
        return percent.takeIf { it > 0 }
    }

    /**
     * The locale's separators, the store currency's decimals: `setCurrency` keeps the locale's
     * own fraction digits, so a Japanese phone would show a USD price as « $3 » for $3.33.
     */
    private fun currencyFormat(currencyCode: String, locale: Locale): NumberFormat =
        NumberFormat.getCurrencyInstance(locale).apply {
            runCatching { Currency.getInstance(currencyCode) }.getOrNull()?.let { storeCurrency ->
                currency = storeCurrency
                storeCurrency.defaultFractionDigits.takeIf { it >= 0 }?.let { digits ->
                    minimumFractionDigits = digits
                    maximumFractionDigits = digits
                }
            }
        }

    private const val MICROS = 1_000_000.0
}
