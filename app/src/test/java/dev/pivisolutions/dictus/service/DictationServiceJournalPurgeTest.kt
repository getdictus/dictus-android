package dev.pivisolutions.dictus.service

import android.Manifest
import android.app.Application
import android.content.Intent
import android.media.AudioRecord
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dagger.hilt.android.EntryPointAccessors
import dev.pivisolutions.dictus.core.service.DictationSource
import dev.pivisolutions.dictus.core.service.DictationState
import dev.pivisolutions.dictus.core.service.TranscriptionOutcome
import dev.pivisolutions.dictus.core.service.TranscriptionRetention
import dev.pivisolutions.dictus.core.stt.SttProvider
import dev.pivisolutions.dictus.core.stt.SttTranscript
import dev.pivisolutions.dictus.core.vocabulary.VocabularyReplacer
import dev.pivisolutions.dictus.debug.TranscriptionDebugEntry
import dev.pivisolutions.dictus.debug.TranscriptionDebugMetrics
import dev.pivisolutions.dictus.debug.TranscriptionDebugRecorder
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import dev.pivisolutions.dictus.recording.LastTranscriptionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowAudioRecord
import timber.log.Timber
import java.io.File
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Every take ends with one purge of the debug log, whatever its outcome (#597), on the real service.
 * Only the engine is a fake: the native one does not load here.
 */
@RunWith(RobolectricTestRunner::class)
class DictationServiceJournalPurgeTest {

    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val store
        get() = EntryPointAccessors.fromApplication(app, DictationServiceEntryPoint::class.java).transcriptionDebugStore()
    private val log get() = File(app.filesDir, TranscriptionDebugStore.FILE_NAME)

    private lateinit var controller: ServiceController<DictationService>
    private val service get() = controller.get()
    private val surface = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val purges = CopyOnWriteArrayList<String>()
    private val tree = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (message.startsWith("Transcription debug log purged")) purges += message
        }
    }

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ShadowAudioRecord.setSourceProvider { record ->
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInFloatArray(audioData: FloatArray, offsetInFloats: Int, sizeInFloats: Int, isBlocking: Boolean): Int {
                    if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) return AudioRecord.ERROR_INVALID_OPERATION
                    Thread.sleep(8)
                    return sizeInFloats
                }
            }
        }
        controller = Robolectric.buildService(DictationService::class.java).create()
        // The purge of the process start is over before the expired entry is written.
        Thread.sleep(300)
        store.clear()
        store.append(entry("old", System.currentTimeMillis() - TranscriptionDebugStore.RETENTION_MS - 60_000))
        Timber.plant(tree)
    }

    @After
    fun tearDown() {
        Timber.uproot(tree)
        surface.cancel()
        controller.destroy()
        ShadowAudioRecord.clearSource()
        LastTranscriptionStore.instance.clear()
        store.clear()
    }

    @Test
    fun `a take the engine fails on drops the expired text`() {
        engine(modelPath = null)
        val stop = take()
        runMainUntil { stop.isCompleted }

        assertEquals(TranscriptionOutcome.Failed, runBlocking { stop.await() })
        assertPurgedOnce(left = emptyList())
    }

    @Test
    fun `a take that is too short drops the expired text`() {
        val outcome = runBlocking { service.confirmAndTranscribe(TranscriptionRetention.EPHEMERAL) }

        assertEquals(TranscriptionOutcome.NoWordsDetected, outcome)
        assertPurgedOnce(left = emptyList())
    }

    @Test
    fun `a cancelled transcription drops the expired text`() {
        var transcribing = false
        engine { transcribing = true; awaitCancellation() }
        val stop = take()
        runMainUntil { transcribing }
        assertTrue(transcribing)
        stop.cancel()

        assertPurgedOnce(left = emptyList())
    }

    @Test
    fun `a take with text writes its entry and purges once`() {
        engine { "Bonjour" }
        val stop = take()
        runMainUntil { stop.isCompleted }

        assertEquals(TranscriptionOutcome.Text("Bonjour. "), runBlocking { stop.await() })
        assertPurgedOnce(left = listOf("Bonjour"))
    }

    /** Records from the keyboard for more than the minimum, then confirms as its surface does. */
    private fun take(): Deferred<TranscriptionOutcome> {
        assertTrue(service.startRecording(DictationSource.KEYBOARD))
        controller.withIntent(Intent(DictationService.ACTION_START)).startCommand(0, 1)
        assertTrue(service.state.value is DictationState.Recording)
        Thread.sleep(400)
        return surface.async { service.confirmAndTranscribe(TranscriptionRetention.EPHEMERAL) }
    }

    private fun assertPurgedOnce(left: List<String>) {
        runMainUntil { purges.isNotEmpty() }
        // A second purge would follow at once.
        Thread.sleep(300)
        assertEquals("purges", 1, purges.size)
        assertEquals(left, log.readLines().map { TranscriptionDebugEntry.fromJson(JSONObject(it))?.raw })
    }

    /** Runs the main looper, as the real one would, until [done] or five seconds of real time. */
    private fun runMainUntil(done: () -> Boolean) {
        val until = System.nanoTime() + 5_000_000_000L
        while (!done() && System.nanoTime() < until) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        }
    }

    /** Replaces the service's engine, and nothing else of the take: the entry goes to the real log. */
    private fun engine(modelPath: String? = "/models/tiny.bin", text: suspend () -> String = { "" }) {
        val transcriber = DictationTranscriber(
            ensureModel = { modelPath },
            withProvider = { _, _, use -> use(FakeProvider(text)) },
            wakeLock = FakeWakeLock(),
            lastTranscription = LastTranscriptionStore.instance,
            recordTally = { _, _ -> null },
            recordDebugEntry = TranscriptionDebugRecorder(store, purgeScope = surface)::record,
            correctVocabulary = { VocabularyReplacer.Outcome(it) },
        )
        DictationService::class.java.getDeclaredField("transcriber\$delegate").apply { isAccessible = true }
            .set(service, lazyOf(transcriber))
    }

    private class FakeProvider(private val text: suspend () -> String) : SttProvider {
        override val providerId = "fake"
        override val displayName = "Fake"
        override val supportedLanguages = listOf("fr")
        override val isReady = true
        override suspend fun initialize(modelPath: String) = true
        override suspend fun transcribe(samples: FloatArray, language: String) = text()
        override suspend fun transcribe(samples: FloatArray, language: String, timeoutMs: Long) =
            SttTranscript(text(), segmentCount = null, complete = true)
        override suspend fun release() = Unit
    }

    private fun entry(id: String, timestampMs: Long) = TranscriptionDebugEntry(
        id = id,
        timestampMs = timestampMs,
        raw = "Phrase inventée",
        writer = "<KBD>",
        metrics = TranscriptionDebugMetrics(
            detectedLanguage = null,
            languageResolution = null,
            rawCharCount = 15,
            polishedCharCount = 15,
            latencyMs = 120,
            sttEngine = "WK",
            sttModelID = "tiny",
            timings = null,
        ),
    )
}
