package dev.pivisolutions.dictus.billing

import android.app.Activity
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.premium.ProOffers
import dev.pivisolutions.dictus.core.premium.ProPlan
import dev.pivisolutions.dictus.core.premium.ProPlanPeriod
import dev.pivisolutions.dictus.core.premium.ProProductId
import dev.pivisolutions.dictus.core.premium.ProPurchaseState
import dev.pivisolutions.dictus.core.premium.ProStatus
import dev.pivisolutions.dictus.core.premium.ProUnlocker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * The purchase channel of the playstore flavor: Google Play Billing (#5), the role of iOS
 * `SubscriptionManager` (DictusApp/Subscription/SubscriptionManager.swift).
 *
 * **Behind [PreferenceKeys.DEBUG_PLAY_BILLING_ENABLED]**, read once per process and only in a
 * debuggable build. Off, which is every release build and the default, this does exactly what
 * the `NoPurchaseProUnlocker` it replaced did: [billingFactory] is never called, so no
 * `BillingClient` exists, no connection is made, the paywall never opens and nothing is written.
 *
 * On, the paid half of [ProStatus] follows what Play holds:
 * - at launch, and on « Restaurer les achats », `queryPurchasesAsync` for subscriptions and the
 *   one-time product: a purchased product of [ProProductId] means paid, none means not paid
 *   (an expired, refunded, paused or on-hold subscription is not returned). A query that fails
 *   leaves the stored value alone: a phone offline must not take Pro away.
 * - a purchase made in the app, or one Play delivers while it runs, grants Pro once its state is
 *   PURCHASED. A PENDING one grants nothing until it settles, delivered by the listener or by the
 *   next launch's query.
 * - every purchased product is acknowledged, or Play refunds it after three days. A failed
 *   acknowledgement is retried by the next query; Pro is granted meanwhile.
 */
class PlayStoreUnlocker(
    dataStore: DataStore<Preferences>,
    private val proStatus: ProStatus,
    debugBuild: Boolean,
    private val scope: CoroutineScope,
    private val billingFactory: () -> PlayBilling,
) : ProUnlocker {

    override val salesOpen: Flow<Boolean> = dataStore.data
        .map { debugBuild && it[PreferenceKeys.DEBUG_PLAY_BILLING_ENABLED] == true }
        .distinctUntilChanged()

    private val mutableOffers = MutableStateFlow<ProOffers>(ProOffers.Loading)
    override val offers: StateFlow<ProOffers> = mutableOffers.asStateFlow()

    private val mutablePurchaseState = MutableStateFlow<ProPurchaseState>(ProPurchaseState.Idle)
    override val purchaseState: StateFlow<ProPurchaseState> = mutablePurchaseState.asStateFlow()

    private val lock = Mutex()

    /**
     * Orders what writes the paid half: a reconciliation (query, then write) and the listener's
     * grant never interleave, so a query that started before a purchase completed cannot write
     * its older « not paid » after the listener granted Pro (#5, CodeRabbit). Separate from [lock],
     * which [billing] takes inside it.
     */
    private val purchasesLock = Mutex()

    /** The last restore or store-return read, guarded by [restoreGuard]. */
    private var restoreJob: Deferred<Boolean>? = null
    private val restoreGuard = Any()

    /** The switch as read once for this process: null until read. */
    private var open: Boolean? = null

    /** Created on first use with the switch on, never with it off. */
    private var billing: PlayBilling? = null

    override fun start() {
        scope.launch {
            if (billing() == null) return@launch
            purchasesLock.withLock { refreshPurchases() }
            loadOffers()
        }
    }

    override fun refreshOffers() {
        scope.launch {
            if (mutableOffers.value is ProOffers.Loaded) return@launch
            loadOffers()
        }
    }

    override fun launchPurchase(activity: Activity, productId: String) {
        scope.launch {
            val billing = billing() ?: return@launch
            // No checkout while a restore reads: its result would overwrite the checkout's state.
            if (restoreRunning()) return@launch
            mutablePurchaseState.value = ProPurchaseState.Purchasing
            if (!billing.connect()) {
                mutablePurchaseState.value = ProPurchaseState.Failed(CODE_NOT_CONNECTED)
                return@launch
            }
            when (val result = billing.launchPurchase(activity, productId)) {
                // The outcome comes through the purchase listener.
                PlayLaunchResult.Launched -> Timber.i("playBilling action=launched product=%s", productId)
                PlayLaunchResult.Cancelled -> mutablePurchaseState.value = ProPurchaseState.Idle
                PlayLaunchResult.AlreadyOwned -> settleAlreadyOwned()
                is PlayLaunchResult.Failed -> mutablePurchaseState.value = ProPurchaseState.Failed(result.code)
            }
        }
    }

    override suspend fun restorePurchase(): Boolean {
        if (billing() == null) return false
        return restore(fresh = false).await()
    }

    override fun refreshAfterStore() {
        scope.launch {
            if (billing() == null) return@launch
            restore(fresh = true)
        }
    }

    private fun restoreRunning(): Boolean = synchronized(restoreGuard) { restoreJob?.isActive == true }

    /**
     * One read of the purchases, in the unlocker's scope, not the caller's: a paywall closed
     * mid-restore cancels its ViewModel, and the restore must still settle the shared state rather
     * than leave it on Purchasing for the next paywall (#5, CodeRabbit).
     *
     * A second « Restaurer » while one runs joins it ([fresh] false): two queued restores left
     * the state on Idle, checkout open, while the second still read (#5, review). Back from the
     * store ([fresh] true), the read is queued after the running one, whose query may predate a
     * redeemed code. Only the last read queued writes the outcome, so the state stays Purchasing
     * until every queued read is done.
     */
    private fun restore(fresh: Boolean): Deferred<Boolean> = synchronized(restoreGuard) {
        val running = restoreJob?.takeIf { it.isActive }
        if (running != null && !fresh) return running
        mutablePurchaseState.value = ProPurchaseState.Purchasing
        lateinit var job: Deferred<Boolean>
        job = scope.async(start = CoroutineStart.LAZY) {
            running?.join()
            purchasesLock.withLock {
                val paid = refreshPurchases()
                val last = synchronized(restoreGuard) { restoreJob === job }
                // `paid` and not `isPro`, as iOS reads `isPaid` (#593): a forced entitlement is no purchase.
                if (last) {
                    mutablePurchaseState.value = when (paid) {
                        true -> ProPurchaseState.Purchased
                        null -> ProPurchaseState.Failed(CODE_NOT_CONNECTED)
                        false -> if (mutablePurchaseState.value == ProPurchaseState.Pending) ProPurchaseState.Pending else ProPurchaseState.Idle
                    }
                }
                paid == true
            }
        }
        restoreJob = job
        job.start()
        job
    }

    override fun clearPurchaseState() {
        mutablePurchaseState.value = ProPurchaseState.Idle
    }

    /** The billing client, built on first call with the switch on; null with it off. */
    private suspend fun billing(): PlayBilling? = lock.withLock {
        val isOpen = open ?: salesOpen.first().also { open = it }
        if (!isOpen) return@withLock null
        billing ?: billingFactory().also { created ->
            billing = created
            scope.launch { created.updates.collect(::onUpdate) }
        }
    }

    private suspend fun loadOffers() {
        val billing = billing() ?: return
        mutableOffers.value = ProOffers.Loading
        val products = if (billing.connect()) billing.queryProducts() else null
        val plans = products.orEmpty().filter { it.productId in ProProductId.all }.map(::plan)
        mutableOffers.value = if (plans.isEmpty()) ProOffers.Unavailable else ProOffers.Loaded(plans)
        Timber.i("playBilling action=offers found=%s", plans.joinToString(",") { it.productId })
    }

    /**
     * Reads what Play holds and writes the paid half from it. Returns whether Pro was found, or
     * null when Play could not answer, in which case nothing is written. Callers hold
     * [purchasesLock].
     */
    private suspend fun refreshPurchases(): Boolean? {
        val billing = billing() ?: return null
        val purchases = if (billing.connect()) billing.queryPurchases() else null
        if (purchases == null) {
            Timber.w("playBilling action=restore result=unreachable")
            return null
        }
        val ours = purchases.filter { purchase -> purchase.productIds.any { it in ProProductId.all } }
        val purchased = ours.filter { it.state == PlayPurchase.State.PURCHASED }
        acknowledge(billing, purchased)
        val paid = purchased.isNotEmpty()
        proStatus.setPaid(paid)
        if (!paid && ours.any { it.state == PlayPurchase.State.PENDING }) {
            mutablePurchaseState.value = ProPurchaseState.Pending
        }
        Timber.i("playBilling action=restore paid=%s pending=%d", paid, ours.count { it.state == PlayPurchase.State.PENDING })
        return paid
    }

    private suspend fun onUpdate(update: PlayPurchasesUpdate) {
        when (update) {
            is PlayPurchasesUpdate.Purchases -> {
                val ours = update.purchases.filter { purchase -> purchase.productIds.any { it in ProProductId.all } }
                val purchased = ours.filter { it.state == PlayPurchase.State.PURCHASED }
                if (purchased.isNotEmpty()) {
                    billing?.let { acknowledge(it, purchased) }
                    // Only ever grants: a listener event never says that an older purchase ended.
                    // After any reconciliation in flight, so its older snapshot cannot undo this.
                    purchasesLock.withLock {
                        proStatus.setPaid(true)
                        mutablePurchaseState.value = ProPurchaseState.Purchased
                    }
                } else if (ours.any { it.state == PlayPurchase.State.PENDING }) {
                    mutablePurchaseState.value = ProPurchaseState.Pending
                }
                Timber.i("playBilling action=purchasesUpdated purchased=%d pending=%d", purchased.size, ours.size - purchased.size)
            }
            PlayPurchasesUpdate.Cancelled -> mutablePurchaseState.value = ProPurchaseState.Idle
            PlayPurchasesUpdate.AlreadyOwned -> settleAlreadyOwned()
            is PlayPurchasesUpdate.Failed -> mutablePurchaseState.value = ProPurchaseState.Failed(update.code)
        }
    }

    /** Play says the account owns it already: read it back rather than sell it twice. */
    private suspend fun settleAlreadyOwned() = purchasesLock.withLock {
        mutablePurchaseState.value = when (refreshPurchases()) {
            true -> ProPurchaseState.Purchased
            else -> ProPurchaseState.Failed(CODE_ALREADY_OWNED)
        }
    }

    private suspend fun acknowledge(billing: PlayBilling, purchased: List<PlayPurchase>) {
        purchased.filterNot { it.isAcknowledged }.forEach { purchase ->
            val acknowledged = billing.acknowledge(purchase.purchaseToken)
            Timber.i("playBilling action=acknowledge products=%s ok=%s", purchase.productIds.joinToString(","), acknowledged)
        }
    }

    private fun plan(product: PlayProduct) = ProPlan(
        productId = product.productId,
        formattedPrice = product.formattedPrice,
        priceMicros = product.priceMicros,
        currencyCode = product.currencyCode,
        period = ProPlanPeriod.fromBillingPeriod(product.billingPeriod),
    )

    private companion object {
        /** Not a Play code: the store could not be reached. Play's own codes are 0 to 12. */
        const val CODE_NOT_CONNECTED = -100

        /** Play's `ITEM_ALREADY_OWNED`, when reading the purchase back failed too. */
        const val CODE_ALREADY_OWNED = 7
    }
}
