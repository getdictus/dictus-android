package dev.pivisolutions.dictus.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.pivisolutions.dictus.core.premium.NoPurchaseProUnlocker
import dev.pivisolutions.dictus.core.premium.ProUnlocker
import javax.inject.Singleton

/**
 * The purchase channel of the libre flavor: the APK of GitHub Releases and F-Droid (#2).
 *
 * Nothing is sold there yet: a redeemed code (#214) will replace [NoPurchaseProUnlocker]. No
 * Google library may back this channel, F-Droid builds this flavor.
 */
@Module
@InstallIn(SingletonComponent::class)
object ProUnlockerModule {

    @Provides
    @Singleton
    fun provideProUnlocker(): ProUnlocker = NoPurchaseProUnlocker()
}
