package dev.pivisolutions.dictus.billing

import android.app.Activity
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.premium.ProOffers
import dev.pivisolutions.dictus.core.premium.ProPlanPeriod
import dev.pivisolutions.dictus.core.premium.ProProductId
import dev.pivisolutions.dictus.core.premium.ProPurchaseState
import dev.pivisolutions.dictus.core.premium.ProStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Google Play Billing's channel (#5) against a fake store: what grants Pro, what never takes it
 * away, and that with the debug switch off nothing at all happens.
 */
@RunWith(RobolectricTestRunner::class)
class PlayStoreUnlockerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val unlockerJob = SupervisorJob()
    private val scope = CoroutineScope(unlockerJob + Dispatchers.Default)
    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(scope = storeScope) { File(folder.root, "prefs.preferences_pb") }
    }
    private val proStatus by lazy { ProStatus(dataStore, debugBuild = true) }
    private val fake = FakePlayBilling()
    private var built = 0

    private fun unlocker(debugBuild: Boolean = true) = PlayStoreUnlocker(
        dataStore = dataStore,
        proStatus = proStatus,
        debugBuild = debugBuild,
        scope = scope,
        billingFactory = { built++; fake },
    )

    private suspend fun switchOn() = dataStore.edit { it[PreferenceKeys.DEBUG_PLAY_BILLING_ENABLED] = true }

    private suspend fun storedPaid(): Boolean? = dataStore.data.first()[PreferenceKeys.PRO_PAID]

    private suspend fun <T> Flow<T>.await(predicate: (T) -> Boolean): T = withTimeout(5_000) { first(predicate) }

    /** Waits for every coroutine the unlocker launched; only where no update collector runs. */
    private suspend fun settle() = unlockerJob.children.toList().forEach { it.join() }

    private val activity: Activity by lazy { Robolectric.buildActivity(Activity::class.java).get() }

    @After
    fun tearDown() {
        scope.cancel()
        storeScope.cancel()
    }

    @Test
    fun `switch off - no billing client, no write, nothing to sell`() = runBlocking<Unit> {
        val unlocker = unlocker()
        unlocker.start()
        unlocker.refreshOffers()
        unlocker.launchPurchase(activity, ProProductId.YEARLY)
        assertFalse(unlocker.restorePurchase())
        settle()

        assertEquals(0, built)
        assertFalse(unlocker.salesOpen.first())
        assertNull(storedPaid())
        assertEquals(ProOffers.Loading, unlocker.offers.value)
        assertEquals(ProPurchaseState.Idle, unlocker.purchaseState.value)
    }

    @Test
    fun `a release build ignores the switch`() = runBlocking<Unit> {
        switchOn()
        val unlocker = unlocker(debugBuild = false)
        unlocker.start()
        assertFalse(unlocker.restorePurchase())
        settle()

        assertEquals(0, built)
        assertFalse(unlocker.salesOpen.first())
        assertNull(storedPaid())
    }

    @Test
    fun `launch restores an owned subscription, acknowledges it, and loads the plans`() = runBlocking<Unit> {
        switchOn()
        fake.purchases = listOf(purchase(ProProductId.YEARLY, acknowledged = false))
        val unlocker = unlocker()
        unlocker.start()

        assertTrue(proStatus.isPaid.await { it })
        val offers = unlocker.offers.await { it is ProOffers.Loaded } as ProOffers.Loaded
        assertEquals(listOf("token-${ProProductId.YEARLY}"), fake.acknowledged)
        assertEquals(
            mapOf(
                ProProductId.MONTHLY to ProPlanPeriod.MONTHLY,
                ProProductId.YEARLY to ProPlanPeriod.YEARLY,
                ProProductId.LIFETIME to ProPlanPeriod.UNLABELLED,
            ),
            offers.plans.associate { it.productId to it.period },
        )
        assertEquals("39,99 €", offers.plans.first { it.productId == ProProductId.YEARLY }.formattedPrice)
    }

    @Test
    fun `a purchase grants Pro once Play says purchased, and is acknowledged`() = runBlocking<Unit> {
        switchOn()
        val unlocker = unlocker()
        unlocker.start()
        unlocker.offers.await { it is ProOffers.Loaded }

        unlocker.launchPurchase(activity, ProProductId.LIFETIME)
        fake.checkouts.await { it.size == 1 }
        fake.deliver(PlayPurchasesUpdate.Purchases(listOf(purchase(ProProductId.LIFETIME, acknowledged = false))))

        unlocker.purchaseState.await { it == ProPurchaseState.Purchased }
        assertTrue(proStatus.isPro.first())
        assertEquals(listOf(ProProductId.LIFETIME), fake.launched)
        assertEquals(listOf("token-${ProProductId.LIFETIME}"), fake.acknowledged)
    }

    @Test
    fun `a cancelled purchase grants nothing`() = runBlocking<Unit> {
        switchOn()
        val unlocker = unlocker()
        unlocker.start()
        unlocker.offers.await { it is ProOffers.Loaded }

        unlocker.launchPurchase(activity, ProProductId.YEARLY)
        fake.checkouts.await { it.size == 1 }
        fake.deliver(PlayPurchasesUpdate.Cancelled)

        unlocker.purchaseState.await { it == ProPurchaseState.Idle }
        assertFalse(proStatus.isPaid.first())

        // The sheet refusing to open at all reads the same.
        fake.launchResult = PlayLaunchResult.Cancelled
        unlocker.launchPurchase(activity, ProProductId.YEARLY)
        unlocker.purchaseState.await { it == ProPurchaseState.Idle }
        assertFalse(proStatus.isPaid.first())
    }

    @Test
    fun `a pending purchase grants nothing until it settles`() = runBlocking<Unit> {
        switchOn()
        val unlocker = unlocker()
        unlocker.start()
        unlocker.offers.await { it is ProOffers.Loaded }

        unlocker.launchPurchase(activity, ProProductId.MONTHLY)
        // The sheet is open, so Purchasing is set: a Pending delivered earlier would be overwritten.
        fake.checkouts.await { it.size == 1 }
        fake.deliver(PlayPurchasesUpdate.Purchases(listOf(purchase(ProProductId.MONTHLY, PlayPurchase.State.PENDING))))
        unlocker.purchaseState.await { it == ProPurchaseState.Pending }
        assertFalse(proStatus.isPaid.first())
        assertTrue(fake.acknowledged.isEmpty())

        fake.deliver(PlayPurchasesUpdate.Purchases(listOf(purchase(ProProductId.MONTHLY, acknowledged = false))))
        unlocker.purchaseState.await { it == ProPurchaseState.Purchased }
        assertTrue(proStatus.isPaid.first())
        assertEquals(listOf("token-${ProProductId.MONTHLY}"), fake.acknowledged)
    }

    @Test
    fun `a payment still pending at launch is shown as pending, not as Pro`() = runBlocking<Unit> {
        switchOn()
        fake.purchases = listOf(purchase(ProProductId.YEARLY, PlayPurchase.State.PENDING))
        val unlocker = unlocker()
        unlocker.start()

        unlocker.purchaseState.await { it == ProPurchaseState.Pending }
        assertFalse(proStatus.isPaid.first())
    }

    @Test
    fun `restore finds a purchase, and an ended subscription takes the paid half away`() = runBlocking<Unit> {
        switchOn()
        val unlocker = unlocker()
        fake.purchases = listOf(purchase(ProProductId.YEARLY))
        assertTrue(unlocker.restorePurchase())
        assertEquals(ProPurchaseState.Purchased, unlocker.purchaseState.value)
        assertTrue(proStatus.isPaid.first())
        assertTrue(fake.acknowledged.isEmpty())

        // Expired, refunded, paused or on hold: Play no longer returns it.
        fake.purchases = emptyList()
        assertFalse(unlocker.restorePurchase())
        assertEquals(ProPurchaseState.Idle, unlocker.purchaseState.value)
        assertFalse(proStatus.isPaid.first())
    }

    @Test
    fun `a lost connection keeps Pro and sells nothing`() = runBlocking<Unit> {
        switchOn()
        proStatus.setPaid(true)
        fake.reachable = false
        val unlocker = unlocker()
        unlocker.start()

        unlocker.offers.await { it == ProOffers.Unavailable }
        assertFalse(unlocker.restorePurchase())
        assertTrue(unlocker.purchaseState.value is ProPurchaseState.Failed)
        assertTrue(proStatus.isPaid.first())

        unlocker.launchPurchase(activity, ProProductId.YEARLY)
        unlocker.purchaseState.await { it is ProPurchaseState.Failed }
        assertTrue(fake.launched.isEmpty())

        // Back online, the paywall's retry finds the plans.
        fake.reachable = true
        unlocker.refreshOffers()
        unlocker.offers.await { it is ProOffers.Loaded }
    }

    @Test
    fun `no product in the Console leaves nothing to sell`() = runBlocking<Unit> {
        switchOn()
        fake.products = emptyList()
        val unlocker = unlocker()
        unlocker.start()

        unlocker.offers.await { it == ProOffers.Unavailable }
        assertFalse(proStatus.isPaid.first())
    }

    @Test
    fun `a purchase of another product is not Dictus Pro`() = runBlocking<Unit> {
        switchOn()
        fake.purchases = listOf(purchase("some.other.product"))
        val unlocker = unlocker()

        assertFalse(unlocker.restorePurchase())
        assertFalse(proStatus.isPaid.first())
        assertTrue(fake.acknowledged.isEmpty())
    }

    @Test
    fun `already owned reads the purchase back`() = runBlocking<Unit> {
        switchOn()
        val unlocker = unlocker()
        unlocker.start()
        unlocker.offers.await { it is ProOffers.Loaded }

        fake.purchases = listOf(purchase(ProProductId.LIFETIME))
        fake.launchResult = PlayLaunchResult.AlreadyOwned
        unlocker.launchPurchase(activity, ProProductId.LIFETIME)

        unlocker.purchaseState.await { it == ProPurchaseState.Purchased }
        assertTrue(proStatus.isPaid.first())
    }

    @Test
    fun `a query started before a purchase completed cannot take its Pro away`() = runBlocking<Unit> {
        switchOn()
        val unlocker = unlocker()
        // Restore's query reads Play's state before the purchase completes, then answers late.
        val gate = CompletableDeferred<Unit>()
        fake.queryGate = gate
        val restore = async(Dispatchers.Default) { unlocker.restorePurchase() }
        fake.queriesStarted.await { it == 1 }

        fake.queryGate = null
        fake.deliver(PlayPurchasesUpdate.Purchases(listOf(purchase(ProProductId.YEARLY, acknowledged = false))))
        // Unserialized, the listener grants here; serialized, it waits for the query.
        withTimeoutOrNull(500) { proStatus.isPaid.first { it } }
        gate.complete(Unit)

        assertFalse(restore.await())
        assertTrue(proStatus.isPaid.await { it })
        unlocker.purchaseState.await { it == ProPurchaseState.Purchased }
        assertTrue(proStatus.isPaid.first())
    }

    @Test
    fun `a paywall closed during a restore does not leave the next one on Purchasing`() = runBlocking<Unit> {
        switchOn()
        val unlocker = unlocker()
        val gate = CompletableDeferred<Unit>()
        fake.queryGate = gate
        // The paywall's ViewModel scope.
        val paywall = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        paywall.launch { unlocker.restorePurchase() }
        fake.queriesStarted.await { it == 1 }
        assertEquals(ProPurchaseState.Purchasing, unlocker.purchaseState.value)

        paywall.cancel()
        gate.complete(Unit)

        unlocker.purchaseState.await { it == ProPurchaseState.Idle }
    }

    @Test
    fun `back from the store during a restore, the purchases are read again after it`() = runBlocking<Unit> {
        switchOn()
        val unlocker = unlocker()
        val gate = CompletableDeferred<Unit>()
        fake.queryGate = gate
        val restore = async(Dispatchers.Default) { unlocker.restorePurchase() }
        fake.queriesStarted.await { it == 1 }

        // A code redeemed in the Play Store while that restore's query is in flight.
        fake.queryGate = null
        fake.purchases = listOf(purchase(ProProductId.YEARLY))
        unlocker.refreshAfterStore()
        gate.complete(Unit)

        assertFalse(restore.await())
        assertTrue(proStatus.isPaid.await { it })
        unlocker.purchaseState.await { it == ProPurchaseState.Purchased }
        assertEquals(2, fake.queriesStarted.value)
    }

    @Test
    fun `a second Restore joins the running one, and no checkout opens while it reads`() = runBlocking<Unit> {
        switchOn()
        val unlocker = unlocker()
        val first = CompletableDeferred<Unit>()
        fake.queryGate = first
        val restore = async(Dispatchers.Default) { unlocker.restorePurchase() }
        fake.queriesStarted.await { it == 1 }

        // A second tap on « Restaurer », then the CTA, while the first read is in flight.
        val again = async(Dispatchers.Default) { unlocker.restorePurchase() }
        unlocker.launchPurchase(activity, ProProductId.YEARLY)
        // Any read queued after the first would wait here.
        val second = CompletableDeferred<Unit>()
        fake.queryGate = second
        withTimeoutOrNull(300) { fake.checkouts.first { it.isNotEmpty() } }
        assertTrue(fake.launched.isEmpty())

        first.complete(Unit)
        assertFalse(restore.await())
        assertFalse(withTimeout(2_000) { again.await() })
        assertEquals(1, fake.queriesStarted.value)
        assertEquals(ProPurchaseState.Idle, unlocker.purchaseState.value)
        second.complete(Unit)
    }

    private fun purchase(
        productId: String,
        state: PlayPurchase.State = PlayPurchase.State.PURCHASED,
        acknowledged: Boolean = true,
    ) = PlayPurchase(listOf(productId), state, "token-$productId", acknowledged)

    /** The store, as [PlayStoreUnlocker] sees it. */
    private class FakePlayBilling : PlayBilling {
        private val channel = Channel<PlayPurchasesUpdate>(Channel.UNLIMITED)
        override val updates: Flow<PlayPurchasesUpdate> = channel.receiveAsFlow()

        @Volatile var reachable = true

        @Volatile var products = listOf(
            PlayProduct(ProProductId.MONTHLY, "4,99 €", 4_990_000, "EUR", "P1M"),
            PlayProduct(ProProductId.YEARLY, "39,99 €", 39_990_000, "EUR", "P1Y"),
            PlayProduct(ProProductId.LIFETIME, "79,99 €", 79_990_000, "EUR", null),
        )

        @Volatile var purchases: List<PlayPurchase> = emptyList()

        @Volatile var launchResult: PlayLaunchResult = PlayLaunchResult.Launched
        val acknowledged: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

        /** The products whose checkout opened: once one is here, the unlocker set Purchasing. */
        val checkouts = MutableStateFlow<List<String>>(emptyList())
        val launched: List<String> get() = checkouts.value

        /** Set, a purchases query reads [purchases] at once but answers only once it completes. */
        @Volatile var queryGate: CompletableDeferred<Unit>? = null
        val queriesStarted = MutableStateFlow(0)

        fun deliver(update: PlayPurchasesUpdate) {
            channel.trySend(update)
        }

        override suspend fun connect(): Boolean = reachable
        override suspend fun queryProducts(): List<PlayProduct>? = products.takeIf { reachable }
        override suspend fun queryPurchases(): List<PlayPurchase>? {
            val snapshot = purchases.takeIf { reachable }
            val gate = queryGate
            queriesStarted.update { it + 1 }
            gate?.await()
            return snapshot
        }
        override suspend fun acknowledge(purchaseToken: String): Boolean {
            acknowledged += purchaseToken
            return true
        }

        override fun launchPurchase(activity: Activity, productId: String): PlayLaunchResult {
            val result = launchResult
            checkouts.update { it + productId }
            return result
        }
    }
}
