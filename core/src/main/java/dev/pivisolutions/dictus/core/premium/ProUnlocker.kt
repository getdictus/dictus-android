package dev.pivisolutions.dictus.core.premium

import android.app.Activity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * A channel that sells Dictus Pro: Google Play Billing (#5) or a redeemed code for the GitHub
 * APK (#214). Mirrors the role of iOS `SubscriptionManager` (DictusApp/Subscription).
 *
 * WHY the entitlement is not here: on iOS the purchase channel only writes the **paid** half
 * (`ProStatusManager.setProActive`), and whether the user is Pro is decided in one place,
 * `ProStatusManager.isProActiveStatic`, from that half and inputs no channel owns (the Debug
 * override of #460, later the trial). [ProStatus] is that one place on Android; an
 * implementation reports a purchase through [ProStatus.setPaid].
 */
interface ProUnlocker {

    /**
     * Whether this channel sells Pro right now, so the paywall may open. While false the channel
     * does nothing at all: no store connection, no write.
     */
    val salesOpen: Flow<Boolean>

    /** The plans as the store prices them. */
    val offers: StateFlow<ProOffers>

    /** Where the last purchase or restore stands, for the paywall. */
    val purchaseState: StateFlow<ProPurchaseState>

    /**
     * Once per process, at launch: re-reads the purchases the store holds, as iOS scans
     * `Transaction.currentEntitlements` at launch, so a renewal, a refund or a reinstall is seen.
     */
    fun start()

    /** Asks the store for the plans again while none loaded, when the paywall opens. */
    fun refreshOffers()

    /** Opens the channel's checkout for [productId], one of [ProProductId]. */
    fun launchPurchase(activity: Activity, productId: String)

    /**
     * Re-validates a previous purchase. Returns whether one was found. A restore asked while
     * another runs joins it rather than queuing a second.
     */
    suspend fun restorePurchase(): Boolean

    /**
     * Back from the store after leaving for it (a redeemed code): reads the purchases again, as a
     * new read queued after any read in flight, never merged into one that started before.
     */
    fun refreshAfterStore()

    /** Back to [ProPurchaseState.Idle] once the paywall has shown the outcome. */
    fun clearPurchaseState()
}

/**
 * The channel of the libre flavor (#2): nothing is sold there yet (a redeemed code, #214, will
 * be), so nothing can be bought or restored, and the paid half stays as stored.
 */
class NoPurchaseProUnlocker : ProUnlocker {

    override val salesOpen: Flow<Boolean> = flowOf(false)

    override val offers: StateFlow<ProOffers> = MutableStateFlow(ProOffers.Unavailable).asStateFlow()

    override val purchaseState: StateFlow<ProPurchaseState> = MutableStateFlow(ProPurchaseState.Idle).asStateFlow()

    override fun start() = Unit

    override fun refreshOffers() = Unit

    override fun launchPurchase(activity: Activity, productId: String) = Unit

    override suspend fun restorePurchase(): Boolean = false

    override fun refreshAfterStore() = Unit

    override fun clearPurchaseState() = Unit
}
