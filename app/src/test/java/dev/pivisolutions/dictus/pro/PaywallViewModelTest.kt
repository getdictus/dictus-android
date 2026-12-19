package dev.pivisolutions.dictus.pro

import android.app.Activity
import android.os.Looper
import dev.pivisolutions.dictus.core.premium.ProOffers
import dev.pivisolutions.dictus.core.premium.ProPurchaseState
import dev.pivisolutions.dictus.core.premium.ProUnlocker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The paywall's ViewModel (#5) against a channel that only counts what it is asked. */
@RunWith(RobolectricTestRunner::class)
class PaywallViewModelTest {

    private class CountingUnlocker(purchase: ProPurchaseState) : ProUnlocker {
        override val salesOpen: Flow<Boolean> = flowOf(true)
        override val offers: StateFlow<ProOffers> = MutableStateFlow(ProOffers.Unavailable)
        override val purchaseState: StateFlow<ProPurchaseState> = MutableStateFlow(purchase)
        var reads = 0

        override fun start() = Unit
        override fun refreshOffers() = Unit
        override fun launchPurchase(activity: Activity, productId: String) = Unit
        override suspend fun restorePurchase(): Boolean {
            reads++
            return false
        }
        override fun refreshAfterStore() {
            reads++
        }
        override fun clearPurchaseState() = Unit
    }

    @Test
    fun `back from the Play Store during a restore, the purchases are still read again`() {
        val unlocker = CountingUnlocker(ProPurchaseState.Purchasing)
        val viewModel = PaywallViewModel(unlocker)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(ProPurchaseState.Purchasing, viewModel.state.value.purchase)

        viewModel.onReturnFromStore()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, unlocker.reads)
    }
}
