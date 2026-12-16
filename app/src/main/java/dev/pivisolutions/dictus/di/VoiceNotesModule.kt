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
import dev.pivisolutions.dictus.core.premium.ProFeature
import dev.pivisolutions.dictus.core.premium.ProFeatureSwitches
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioDecoder
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.VoiceNoteHistoryLock
import dev.pivisolutions.dictus.voicenotes.ServiceVoiceNoteEngine
import dev.pivisolutions.dictus.voicenotes.VoiceNoteHistoryRecorder
import dev.pivisolutions.dictus.voicenotes.VoiceNoteIntake
import dev.pivisolutions.dictus.voicenotes.VoiceNoteProcessor
import dev.pivisolutions.dictus.voicenotes.VoiceNoteProgressNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import java.io.File
import javax.inject.Singleton

/**
 * Hilt module for shared voice notes (#204): one queue on disk, one processor for the process.
 *
 * WHY the processor's scope is the process's and not a screen's: a note is transcribed in the
 * background, behind the app that shared it, as iOS keeps its queue running behind the app.
 */
@Module
@InstallIn(SingletonComponent::class)
object VoiceNotesModule {

    @Provides
    @Singleton
    fun provideVoiceNoteQueueStore(@ApplicationContext context: Context): VoiceNoteQueueStore =
        VoiceNoteQueueStore(File(context.filesDir, "voice_notes"))

    /** Read by the keyboard too: it runs in this process (#428). */
    @Provides
    @Singleton
    fun provideKeyboardVoiceNoteStore(@ApplicationContext context: Context): KeyboardVoiceNoteStore =
        KeyboardVoiceNoteStore(File(context.filesDir, "voice_notes"))

    @Provides
    @Singleton
    fun provideVoiceNoteProcessor(
        @ApplicationContext context: Context,
        store: VoiceNoteQueueStore,
        switches: ProFeatureSwitches,
        historyRecorder: VoiceNoteHistoryRecorder,
        keyboard: KeyboardVoiceNoteStore,
        historyLock: VoiceNoteHistoryLock,
    ): VoiceNoteProcessor = VoiceNoteProcessor(
        store = store,
        engine = ServiceVoiceNoteEngine(context),
        mayTranscribe = { switches.isAvailable(ProFeature.VOICE_NOTES).first() },
        decode = { file -> SharedAudioDecoder.decode(file) },
        saveToHistory = historyRecorder::save,
        keyboard = keyboard,
        progress = VoiceNoteProgressNotification(context),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        historyLock = historyLock.mutex,
    )

    @Provides
    fun provideVoiceNoteHistoryRecorder(
        repository: TranscriptionHistoryRepository,
        dataStore: DataStore<Preferences>,
    ): VoiceNoteHistoryRecorder = VoiceNoteHistoryRecorder(
        repository = repository,
        preferences = { dataStore.data.first() },
        debugBuild = BuildConfig.DEBUG,
    )

    @Provides
    fun provideVoiceNoteIntake(@ApplicationContext context: Context, store: VoiceNoteQueueStore): VoiceNoteIntake =
        VoiceNoteIntake(
            contentResolver = context.contentResolver,
            store = store,
            probeDurationSeconds = SharedAudioDecoder::probeDurationSeconds,
            hasVideoTrack = SharedAudioDecoder::hasVideoTrack,
        )
}
