package dev.pivisolutions.dictus.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.pivisolutions.dictus.BuildConfig
import dev.pivisolutions.dictus.core.premium.ProFeatureSwitches
import dev.pivisolutions.dictus.core.premium.ProStatus
import javax.inject.Singleton

/**
 * Hilt module providing the Pro entitlement (#3).
 *
 * The channel that sells it, the `ProUnlocker`, is bound by each distribution flavor's own
 * `ProUnlockerModule` (#2); every caller keeps reading [ProStatus.isPro].
 */
@Module
@InstallIn(SingletonComponent::class)
object ProModule {

    @Provides
    @Singleton
    fun provideProStatus(dataStore: DataStore<Preferences>): ProStatus =
        ProStatus(dataStore, debugBuild = BuildConfig.DEBUG)

    @Provides
    @Singleton
    fun provideProFeatureSwitches(dataStore: DataStore<Preferences>): ProFeatureSwitches =
        ProFeatureSwitches(dataStore, debugBuild = BuildConfig.DEBUG)
}
