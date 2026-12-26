package dev.pivisolutions.dictus.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.pivisolutions.dictus.BuildConfig
import dev.pivisolutions.dictus.billing.PlayBillingClient
import dev.pivisolutions.dictus.billing.PlayStoreUnlocker
import dev.pivisolutions.dictus.core.premium.ProStatus
import dev.pivisolutions.dictus.core.premium.ProUnlocker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

/**
 * The purchase channel of the playstore flavor: the AAB sent to Google Play (#2).
 *
 * Google Play Billing (#5), behind the debug switch `debug_play_billing_enabled`: off, which a
 * release build always is, [PlayStoreUnlocker] sells nothing and never builds the billing client.
 */
@Module
@InstallIn(SingletonComponent::class)
object ProUnlockerModule {

    @Provides
    @Singleton
    fun provideProUnlocker(
        @ApplicationContext context: Context,
        dataStore: DataStore<Preferences>,
        proStatus: ProStatus,
    ): ProUnlocker = PlayStoreUnlocker(
        dataStore = dataStore,
        proStatus = proStatus,
        debugBuild = BuildConfig.DEBUG,
        // Main: Play's sheet opens from the UI thread, and its callbacks land there.
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        billingFactory = { PlayBillingClient(context) },
    )
}
