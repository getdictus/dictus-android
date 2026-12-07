package dev.pivisolutions.dictus.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.pivisolutions.dictus.core.premium.NoPurchaseProUnlocker
import dev.pivisolutions.dictus.core.premium.ProUnlocker
import javax.inject.Singleton

/**
 * The purchase channel of the playstore flavor: the AAB sent to Google Play (#2).
 *
 * Nothing is sold there yet: Play Billing (#5) will replace [NoPurchaseProUnlocker] once a
 * subscription exists in the Play Console.
 */
@Module
@InstallIn(SingletonComponent::class)
object ProUnlockerModule {

    @Provides
    @Singleton
    fun provideProUnlocker(): ProUnlocker = NoPurchaseProUnlocker()
}
