package dev.pivisolutions.dictus.core.premium

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** The paywall's plan rules (#5), as iOS `ProPaywallPlansTests` and `PaywallView`'s pricing. */
class ProPaywallPlansTest {

    private val monthly = ProPlan(ProProductId.MONTHLY, "4,99 €", 4_990_000, "EUR", ProPlanPeriod.MONTHLY)
    private val yearly = ProPlan(ProProductId.YEARLY, "39,99 €", 39_990_000, "EUR", ProPlanPeriod.YEARLY)
    private val lifetime = ProPlan(ProProductId.LIFETIME, "79,99 €", 79_990_000, "EUR", ProPlanPeriod.UNLABELLED)

    @Test
    fun `the identifiers are iOS's`() {
        assertEquals("solutions.pivi.dictus.pro.monthly", ProProductId.MONTHLY)
        assertEquals("solutions.pivi.dictus.pro.yearly", ProProductId.YEARLY)
        assertEquals("solutions.pivi.dictus.pro.lifetime2", ProProductId.LIFETIME)
        assertEquals(setOf(ProProductId.MONTHLY, ProProductId.YEARLY, ProProductId.LIFETIME), ProProductId.all)
        // Play accepts lowercase letters, digits, periods and underscores, starting with a letter or digit.
        ProProductId.all.forEach { assertTrue(it, Regex("[a-z0-9][a-z0-9._]*").matches(it)) }
    }

    @Test
    fun `the yearly is preselected and the monthly hides behind the link`() {
        assertEquals(ProProductId.YEARLY, ProPaywallPlans.DEFAULT_SELECTION)
        val selected = ProProductId.YEARLY
        assertTrue(ProPaywallPlans.isVisible(ProProductId.YEARLY, showsAllPlans = false, selectedId = selected))
        assertTrue(ProPaywallPlans.isVisible(ProProductId.LIFETIME, showsAllPlans = false, selectedId = selected))
        assertFalse(ProPaywallPlans.isVisible(ProProductId.MONTHLY, showsAllPlans = false, selectedId = selected))
        assertTrue(ProPaywallPlans.isVisible(ProProductId.MONTHLY, showsAllPlans = true, selectedId = selected))
    }

    @Test
    fun `a selected monthly stays visible`() {
        assertTrue(ProPaywallPlans.isVisible(ProProductId.MONTHLY, showsAllPlans = false, selectedId = ProProductId.MONTHLY))
    }

    @Test
    fun `the link shows only while it would reveal a loaded monthly`() {
        val all = ProProductId.all
        assertTrue(ProPaywallPlans.showsSeeAllPlansLink(all, showsAllPlans = false, selectedId = ProProductId.YEARLY))
        assertFalse(ProPaywallPlans.showsSeeAllPlansLink(all, showsAllPlans = true, selectedId = ProProductId.YEARLY))
        assertFalse(
            ProPaywallPlans.showsSeeAllPlansLink(all - ProProductId.MONTHLY, showsAllPlans = false, selectedId = ProProductId.YEARLY),
        )
    }

    @Test
    fun `a missing yearly falls to the cheapest plan, never the lifetime`() {
        assertEquals(ProProductId.YEARLY, ProPaywallPlans.reconcileSelection(ProProductId.YEARLY, listOf(monthly, yearly, lifetime)))
        assertEquals(ProProductId.MONTHLY, ProPaywallPlans.reconcileSelection(ProProductId.YEARLY, listOf(lifetime, monthly)))
        assertNull(ProPaywallPlans.reconcileSelection(ProProductId.YEARLY, emptyList()))
    }

    @Test
    fun `the monthly equivalent takes its decimals from the store currency, not the locale`() {
        // A yen locale formats with no decimals: a USD price must still read 3.33, not 3.
        val usdYearly = yearly.copy(formattedPrice = "$39.99", currencyCode = "USD")
        assertEquals("$3.33", ProPaywallPlans.perMonthEquivalent(usdYearly, Locale.JAPAN))
        // And the other way round: yen keeps no decimals under a French locale.
        val yenYearly = yearly.copy(formattedPrice = "￥6,000", priceMicros = 6_000_000_000, currencyCode = "JPY")
        assertEquals("500", ProPaywallPlans.perMonthEquivalent(yenYearly, Locale.FRANCE).filter { it.isDigit() || it == ',' })
    }

    @Test
    fun `the yearly row shows its monthly equivalent and its saving`() {
        assertEquals("3,33 €", ProPaywallPlans.perMonthEquivalent(yearly, Locale.FRANCE).replace(' ', ' ').replace(' ', ' '))
        assertEquals(33, ProPaywallPlans.yearlyDiscountPercent(yearly, monthly))
        assertNull(ProPaywallPlans.yearlyDiscountPercent(yearly, null))
        assertNull(ProPaywallPlans.yearlyDiscountPercent(yearly, monthly.copy(currencyCode = "USD")))
        assertNull(ProPaywallPlans.yearlyDiscountPercent(yearly, monthly.copy(priceMicros = 3_000_000)))
    }

    @Test
    fun `only a one-month or one-year period earns a suffix`() {
        assertEquals(ProPlanPeriod.MONTHLY, ProPlanPeriod.fromBillingPeriod("P1M"))
        assertEquals(ProPlanPeriod.YEARLY, ProPlanPeriod.fromBillingPeriod("P1Y"))
        assertEquals(ProPlanPeriod.UNLABELLED, ProPlanPeriod.fromBillingPeriod("P6M"))
        assertEquals(ProPlanPeriod.UNLABELLED, ProPlanPeriod.fromBillingPeriod(null))
    }

    @Test
    fun `the libre channel sells nothing`() = runTest {
        val unlocker = NoPurchaseProUnlocker()
        assertFalse(unlocker.salesOpen.first())
        assertEquals(ProOffers.Unavailable, unlocker.offers.value)
        assertEquals(ProPurchaseState.Idle, unlocker.purchaseState.value)
    }
}
