package dev.pivisolutions.dictus.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import dev.pivisolutions.dictus.model.ModelManager
import dev.pivisolutions.dictus.history.RoomTranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionHistoryDatabase
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionHistoryWriter
import dev.pivisolutions.dictus.service.ModelInstaller
import java.io.File
import javax.inject.Singleton

/**
 * Hilt module providing application-level singletons for model management.
 *
 * WHY singletons: ModelManager maintains model directory state and ModelInstaller
 * fronts WorkManager, itself a process-wide singleton. The installs themselves run in
 * ModelInstallWorker, which builds its own ModelDownloader.
 *
 * WHY not @Inject constructor on ModelManager: ModelManager takes a Context parameter.
 * Hilt cannot inject Context directly into a non-Android class constructor without a
 * @Provides method that uses @ApplicationContext.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideModelManager(@ApplicationContext context: Context): ModelManager =
        ModelManager(context)

    @Provides
    @Singleton
    fun provideModelInstaller(@ApplicationContext context: Context): ModelInstaller =
        ModelInstaller(context)

    @Provides
    @Singleton
    fun provideTranscriptionHistoryDatabase(
        @ApplicationContext context: Context,
    ): TranscriptionHistoryDatabase = Room.databaseBuilder(
        context,
        TranscriptionHistoryDatabase::class.java,
        TranscriptionHistoryDatabase.NAME,
    ).addMigrations(TranscriptionHistoryDatabase.MIGRATION_1_2).build()

    @Provides
    @Singleton
    fun provideTranscriptionHistoryRepository(
        database: TranscriptionHistoryDatabase,
    ): TranscriptionHistoryRepository = RoomTranscriptionHistoryRepository(
        database.transcriptionHistoryDao(),
    )

    @Provides
    @Singleton
    fun provideTranscriptionHistoryWriter(
        repository: TranscriptionHistoryRepository,
    ): TranscriptionHistoryWriter = TranscriptionHistoryWriter(repository)

    /** One instance per process: its lock is what serializes the keyboard's and the app's writes. */
    @Provides
    @Singleton
    fun provideTranscriptionDebugStore(@ApplicationContext context: Context): TranscriptionDebugStore =
        TranscriptionDebugStore(File(context.filesDir, TranscriptionDebugStore.FILE_NAME), exportDirectory = context.cacheDir)
}
