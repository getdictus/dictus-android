package dev.pivisolutions.dictus

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dagger.hilt.android.HiltAndroidApp
import dev.pivisolutions.dictus.core.logging.TimberSetup
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.premium.ProFeature
import dev.pivisolutions.dictus.core.premium.ProFeatureSwitches
import dev.pivisolutions.dictus.core.premium.ProStatus
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import dev.pivisolutions.dictus.ime.haptics.HapticHelper
import dev.pivisolutions.dictus.ime.language.KeyboardLayoutPreference
import dev.pivisolutions.dictus.ui.settings.LogExporter
import dev.pivisolutions.dictus.voicenotes.KeyboardVoiceNoteReceipts
import dev.pivisolutions.dictus.voicenotes.VoiceNoteProcessor
import dev.pivisolutions.dictus.voicenotes.VoiceNoteShareTarget
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Main application entry point for Dictus.
 *
 * @HiltAndroidApp triggers Hilt code generation, creating a base class
 * that serves as the application-level dependency container. All Hilt
 * components attach to this application lifecycle.
 */
@HiltAndroidApp
class DictusApplication : Application() {

    @Inject
    lateinit var dataStore: DataStore<Preferences>

    @Inject
    lateinit var proStatus: ProStatus

    @Inject
    lateinit var proFeatureSwitches: ProFeatureSwitches

    @Inject
    lateinit var voiceNoteProcessor: VoiceNoteProcessor

    @Inject
    lateinit var voiceNoteQueue: VoiceNoteQueueStore

    @Inject
    lateinit var keyboardVoiceNoteReceipts: KeyboardVoiceNoteReceipts

    @Inject
    lateinit var transcriptionDebugStore: TranscriptionDebugStore

    override fun onCreate() {
        super.onCreate()
        TimberSetup.init(BuildConfig.DEBUG, filesDir)
        // One banner per process (#112): the IME runs in this process too, so a keyboard-only
        // session gets it as well, and a log read in isolation still names its build.
        Timber.i(
            "Session start: app=%s (%d) %s, rev=%s, pid=%d",
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE,
            BuildConfig.BUILD_TYPE,
            LogExporter.revision(),
            android.os.Process.myPid(),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        // Every Dictus vibration, keyboard and app, reads this mirror of the haptic setting
        // (#246, #244). The IME runs in this process, so one collector serves both.
        scope.launch {
            dataStore.data
                .map { it[PreferenceKeys.HAPTICS_ENABLED] ?: true }
                .collect { HapticHelper.isEnabled = it }
        }
        // Freeze the layout an updating install is already typing on before anything can move
        // the active language (#134). The IME runs in this process, so this covers it too; the
        // reads also resolve as if migrated, in case the keyboard reads before this lands.
        scope.launch { KeyboardLayoutPreference.migrateIfNeeded(dataStore) }
        scope.launch { RetiredPreferences.remove(dataStore) }
        // Dictated text past its 7 days goes even if nobody dictates again (#597). The IME runs in
        // this process, so a start by the keyboard alone counts too.
        scope.launch { transcriptionDebugStore.purgeExpired() }
        // Dictus is in the share sheet for audio only while the user has Pro (#204).
        scope.launch {
            proStatus.isPro.collect { VoiceNoteShareTarget.setVisible(this@DictusApplication, it) }
        }
        // Notes left waiting resume when the process comes back (the keyboard's included) and when
        // Pro or the switch does: nothing in the app has to be opened for them any more (#428). A
        // queue with nothing waiting returns at once, without binding the dictation service.
        scope.launch {
            proFeatureSwitches.isAvailable(ProFeature.VOICE_NOTES).distinctUntilChanged().filter { it }.collect { voiceNoteProcessor.kick() }
        }
        // A failed voice note keeps its audio 7 days (#598): checked now and at every change of the
        // queue. MainActivity adds the returns to the app.
        scope.launch { voiceNoteQueue.queue.collect { voiceNoteQueue.dropExpired() } }
        // What the keyboard showed or inserted becomes « read » in the history (#428).
        scope.launch { keyboardVoiceNoteReceipts.run() }
    }
}
