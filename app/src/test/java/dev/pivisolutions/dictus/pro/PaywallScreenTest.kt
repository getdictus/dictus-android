package dev.pivisolutions.dictus.pro

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.pivisolutions.dictus.core.premium.ProOffers
import dev.pivisolutions.dictus.core.premium.ProPlan
import dev.pivisolutions.dictus.core.premium.ProPlanPeriod
import dev.pivisolutions.dictus.core.premium.ProProductId
import dev.pivisolutions.dictus.core.premium.ProPurchaseState
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Dictus Pro paywall (#5) and the row that leads to it, in the default (English) locale. */
@RunWith(RobolectricTestRunner::class)
class PaywallScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val plans = listOf(
        ProPlan(ProProductId.MONTHLY, "$4.99", 4_990_000, "USD", ProPlanPeriod.MONTHLY),
        ProPlan(ProProductId.YEARLY, "$39.99", 39_990_000, "USD", ProPlanPeriod.YEARLY),
        ProPlan(ProProductId.LIFETIME, "$79.99", 79_990_000, "USD", ProPlanPeriod.UNLABELLED),
    )

    private fun show(state: PaywallViewModel.State, onSelect: (String) -> Unit = {}, onShowAllPlans: () -> Unit = {}) {
        composeRule.setContent {
            DictusTheme {
                PaywallScreen(
                    state = state,
                    onClose = {},
                    onSelect = onSelect,
                    onShowAllPlans = onShowAllPlans,
                    onPurchase = {},
                    onRestore = {},
                    onRedeem = {},
                    onDismissOutcome = {},
                    onSuccessContinue = {},
                )
            }
        }
    }

    @Test
    fun `with nothing to sell the paywall says so and the CTA stays disabled`() {
        show(PaywallViewModel.State(offers = ProOffers.Unavailable))

        composeRule.onNodeWithText("All the power of your voice").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("History search").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Custom vocabulary").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Transcribed voice messages").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("paywall_unavailable").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("paywall_cta").assertIsNotEnabled()
        composeRule.onNodeWithText("…").assertIsDisplayed()
        composeRule.onNodeWithText("Restore purchases").assertIsDisplayed()
        composeRule.onNodeWithText("Redeem a code").assertIsDisplayed()
        composeRule.onNodeWithText("Terms of Service").assertIsDisplayed()
        composeRule.onNodeWithText("Smart Mode", substring = true).assertDoesNotExist()
    }

    @Test
    fun `the yearly and lifetime are in view, the monthly behind the link, prices from the store`() {
        var revealed = false
        show(PaywallViewModel.State(offers = ProOffers.Loaded(plans)), onShowAllPlans = { revealed = true })

        composeRule.onNodeWithText("$39.99/year").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("-33%").assertIsDisplayed()
        composeRule.onNodeWithText("$79.99").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("$4.99/month").assertDoesNotExist()
        composeRule.onNodeWithText("$39.99/year, auto-renews, cancel anytime").assertIsDisplayed()
        composeRule.onNodeWithTag("paywall_cta").assertIsEnabled()
        composeRule.onNodeWithTag("paywall_see_all_plans").performScrollTo().performClick()
        assertTrue(revealed)
    }

    @Test
    fun `revealed, the monthly row selects the monthly`() {
        var selected: String? = null
        show(PaywallViewModel.State(offers = ProOffers.Loaded(plans), showsAllPlans = true), onSelect = { selected = it })

        composeRule.onNodeWithText("$4.99/month").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("paywall_plan_monthly").performClick()
        assertEquals(ProProductId.MONTHLY, selected)
    }

    @Test
    fun `the lifetime selected bills once`() {
        show(PaywallViewModel.State(offers = ProOffers.Loaded(plans), selectedId = ProProductId.LIFETIME))

        composeRule.onNodeWithText("$79.99, one-time payment").assertIsDisplayed()
    }

    @Test
    fun `a pending payment is said, a purchase thanks`() {
        show(PaywallViewModel.State(offers = ProOffers.Loaded(plans), purchase = ProPurchaseState.Pending))
        composeRule.onNodeWithTag("paywall_pending").assertIsDisplayed()
    }

    @Test
    fun `a purchase shows the thank-you screen`() {
        show(PaywallViewModel.State(offers = ProOffers.Loaded(plans), purchase = ProPurchaseState.Purchased))
        composeRule.onNodeWithText("Welcome to Dictus Pro").assertIsDisplayed()
    }

    @Test
    fun `a purchase settling while the lifetime terms are open closes them`() {
        var state by mutableStateOf(PaywallViewModel.State(offers = ProOffers.Loaded(plans), selectedId = ProProductId.LIFETIME))
        composeRule.setContent {
            DictusTheme {
                PaywallScreen(
                    state = state,
                    onClose = {},
                    onSelect = {},
                    onShowAllPlans = {},
                    onPurchase = {},
                    onRestore = {},
                    onRedeem = {},
                    onDismissOutcome = {},
                    onSuccessContinue = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("What the lifetime purchase covers").performScrollTo().performClick()
        composeRule.onNodeWithText("The lifetime purchase covers", substring = true).assertIsDisplayed()

        // A pending payment completes through the listener meanwhile.
        state = state.copy(purchase = ProPurchaseState.Purchased)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("The lifetime purchase covers", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("paywall_success").assertIsDisplayed()
    }

    @Test
    fun `under the thank-you screen nothing of the sales page can be tapped`() {
        show(PaywallViewModel.State(offers = ProOffers.Loaded(plans), purchase = ProPurchaseState.Purchased))
        composeRule.onNodeWithTag("paywall_success").assertIsDisplayed()
        composeRule.onNodeWithTag("paywall_restore").assertDoesNotExist()
        composeRule.onNodeWithTag("paywall_cta").assertDoesNotExist()
        composeRule.onNodeWithTag("paywall_close").assertDoesNotExist()
    }

    @Test
    fun `back from the Play Store after a code, the purchases are read once, not before`() {
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }
        owner.registry.currentState = Lifecycle.State.RESUMED
        var returns = 0
        lateinit var markOpened: () -> Unit
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                markOpened = rememberStoreReturn(onReturn = { returns++ })
            }
        }

        // « Saisir un code »: Dictus is still in front until the Play Store page opens.
        composeRule.runOnIdle { markOpened() }
        composeRule.waitForIdle()
        assertEquals(0, returns)

        // The Play Store page in front, then back to Dictus.
        composeRule.runOnIdle { owner.registry.currentState = Lifecycle.State.STARTED }
        composeRule.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        composeRule.waitForIdle()
        assertEquals(1, returns)

        // A later return without a code reads nothing.
        composeRule.runOnIdle { owner.registry.currentState = Lifecycle.State.STARTED }
        composeRule.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        composeRule.waitForIdle()
        assertEquals(1, returns)
    }

    @Test
    fun `the Settings row opens the paywall only while something is for sale and the user has no Pro`() {
        val off = ProViewModel.State()
        assertFalse(off.settingsRowVisible)
        assertFalse(off.settingsRowOpensPaywall)

        val selling = ProViewModel.State(salesOpen = true)
        assertTrue(selling.settingsRowVisible)
        assertTrue(selling.settingsRowOpensPaywall)

        val paid = ProViewModel.State(isPro = true, isPaid = true, salesOpen = true)
        assertTrue(paid.settingsRowVisible)
        assertFalse(paid.settingsRowOpensPaywall)

        val forced = ProViewModel.State(isPro = true, debugForced = true)
        assertTrue(forced.settingsRowVisible)
        assertFalse(forced.settingsRowOpensPaywall)
    }
}
