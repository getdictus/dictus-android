package dev.pivisolutions.dictus.pro

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.pivisolutions.dictus.core.premium.ProOffers
import dev.pivisolutions.dictus.core.premium.ProPaywallPlans
import dev.pivisolutions.dictus.core.premium.ProPlan
import dev.pivisolutions.dictus.core.premium.ProProductId
import dev.pivisolutions.dictus.core.premium.ProPurchaseState
import dev.pivisolutions.dictus.core.premium.ProUnlocker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The paywall's state (#5), after iOS `PaywallView`'s sales layout: the plans the store priced,
 * the selected one, whether the monthly is revealed, and where a purchase stands.
 */
@HiltViewModel
class PaywallViewModel @Inject constructor(
    private val unlocker: ProUnlocker,
) : ViewModel() {

    data class State(
        val offers: ProOffers = ProOffers.Loading,
        val selectedId: String = ProPaywallPlans.DEFAULT_SELECTION,
        val showsAllPlans: Boolean = false,
        val purchase: ProPurchaseState = ProPurchaseState.Idle,
    ) {
        private val plans: List<ProPlan> get() = (offers as? ProOffers.Loaded)?.plans.orEmpty()

        fun plan(productId: String): ProPlan? = plans.firstOrNull { it.productId == productId }

        /** The rows drawn, in iOS order. */
        val visibleRows: List<ProPlan>
            get() = ProPaywallPlans.rowOrder
                .filter { ProPaywallPlans.isVisible(it, showsAllPlans, selectedId) }
                .mapNotNull(::plan)

        val showsSeeAllPlansLink: Boolean
            get() = ProPaywallPlans.showsSeeAllPlansLink(plans.map { it.productId }.toSet(), showsAllPlans, selectedId)

        /** What the CTA buys; null while nothing loaded, and the CTA is then disabled. */
        val selectedPlan: ProPlan? get() = plan(selectedId)

        val yearlyDiscountPercent: Int?
            get() = ProPaywallPlans.yearlyDiscountPercent(plan(ProProductId.YEARLY), plan(ProProductId.MONTHLY))
    }

    private val selection = MutableStateFlow(Selection())

    private data class Selection(val selectedId: String = ProPaywallPlans.DEFAULT_SELECTION, val showsAllPlans: Boolean = false)

    val state: StateFlow<State> = combine(unlocker.offers, unlocker.purchaseState, selection) { offers, purchase, selection ->
        val plans = (offers as? ProOffers.Loaded)?.plans.orEmpty()
        val selectedId = ProPaywallPlans.reconcileSelection(selection.selectedId, plans) ?: selection.selectedId
        State(offers, selectedId, selection.showsAllPlans, purchase)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, State())

    init {
        // A launch fetch that came back empty is retried as the paywall opens, as on iOS.
        unlocker.refreshOffers()
    }

    fun select(productId: String) = selection.update { it.copy(selectedId = productId) }

    fun showAllPlans() = selection.update { it.copy(showsAllPlans = true) }

    fun purchase(activity: Activity) {
        val plan = state.value.selectedPlan ?: return
        unlocker.launchPurchase(activity, plan.productId)
    }

    fun restore() {
        viewModelScope.launch { unlocker.restorePurchase() }
    }

    /** After the code was redeemed in the Play Store, back in the app: read the purchases again. */
    fun onReturnFromStore() {
        if (state.value.purchase == ProPurchaseState.Purchasing) return
        viewModelScope.launch {
            unlocker.restorePurchase()
        }
    }

    fun clearPurchaseState() = unlocker.clearPurchaseState()
}
