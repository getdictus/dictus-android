package dev.pivisolutions.dictus.service

import android.Manifest
import android.app.Application
import android.content.Intent
import android.media.AudioRecord
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowAudioRecord
import java.io.File
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * Every confirmed take ends with one purge of the debug log, whatever its outcome (#597), on the real
 * service. The engine is a fake, since the native one does not load here, and the log is this test's own,
 * which the purge of the process start does not touch.
 */
@RunWith(RobolectricTestRunner::class)
class DictationServiceJournalPurgeTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val log by lazy { File(folder.root, TranscriptionDebugStore.FILE_NAME) }

    // The store reads the clock once per purge, and for nothing else.
    private val purges = AtomicInteger()
    private val store by lazy {
        TranscriptionDebugStore(log, folder.root, now = { purges.incrementAndGet(); System.currentTimeMillis() })
    }
    private val purgeJobs = SupervisorJob()
    private val debugRecorder by lazy { TranscriptionDebugRecorder(store, purgeScope = CoroutineScope(purgeJobs)) }

    private lateinit var controller: ServiceController<DictationService>
    private val service get() = controller.get()
    private val surface = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val samplesRead = AtomicInteger()

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ShadowAudioRecord.setSourceProvider { record ->
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInFloatArray(audioData: FloatArray, offsetInFloats: Int, sizeInFloats: Int, isBlocking: Boolean): Int {
                    if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) return AudioRecord.ERROR_INVALID_OPERATION
                    Thread.sleep(8)
                    samplesRead.addAndGet(sizeInFloats)
                    return sizeInFloats
                }
            }
        }
        store.append(entry("old", System.currentTimeMillis() - TranscriptionDebugStore.RETENTION_MS - 60_000))
        controller = Robolectric.buildService(DictationService::class.java).create()
        replace("transcriptionDebugRecorder", debugRecorder)
    }

    @After
    fun tearDown() {
        surface.cancel()
        controller.destroy()
        ShadowAudioRecord.clearSource()
        LastTranscriptionStore.instance.clear()
    }

    @Test
    fun `a take the engine fails on drops the expired text`() {
        engine(modelPath = null)
        val stop = take()

        assertEquals(TranscriptionOutcome.Failed, outcomeOf(stop))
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
        val transcribing = CompletableDeferred<Unit>()
        engine { transcribing.complete(Unit); awaitCancellation() }
        val stop = take()
        runMainUntil("the engine runs") { transcribing.isCompleted }
        stop.cancel()
        runMainUntil("the take is over") { stop.isCompleted }

        assertPurgedOnce(left = emptyList())
    }

    @Test
    fun `a take with text writes its entry and purges once`() {
        engine { "Bonjour" }
        val stop = take()

        assertEquals(TranscriptionOutcome.Text("Bonjour. "), outcomeOf(stop))
        assertPurgedOnce(left = listOf("Bonjour"))
    }

    /** Records from the keyboard for more than the minimum, then confirms as its surface does. */
    private fun take(): Deferred<TranscriptionOutcome> {
        assertTrue(service.startRecording(DictationSource.KEYBOARD))
        controller.withIntent(Intent(DictationService.ACTION_START)).startCommand(0, 1)
        assertTrue(service.state.value is DictationState.Recording)
        runMainUntil("enough audio is captured") { samplesRead.get() >= 3 * RecordingDurationPolicy.MINIMUM_SAMPLE_COUNT }
        return surface.async { service.confirmAndTranscribe(TranscriptionRetention.EPHEMERAL) }
    }

    private fun outcomeOf(stop: Deferred<TranscriptionOutcome>): TranscriptionOutcome {
        runMainUntil("the take is over") { stop.isCompleted }
        return runBlocking { stop.await() }
    }

    /** Call it once the take is over: its purges are all launched by then, and are waited for here. */
    private fun assertPurgedOnce(left: List<String>) {
        runBlocking { withTimeout(10_000) { purgeJobs.children.forEach { it.join() } } }
        assertEquals("purges", 1, purges.get())
        assertEquals(left, log.readLines().map { TranscriptionDebugEntry.fromJson(JSONObject(it))?.raw })
    }

    /** Runs the main looper, as the real one would, until [done], for ten seconds of real time at most. */
    private fun runMainUntil(what: String, done: () -> Boolean) {
        val until = System.nanoTime() + 10_000_000_000L
        while (!done() && System.nanoTime() < until) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        }
        assertTrue(what, done())
    }

    /** Replaces the service's engine, and nothing else of the take: the entry goes to the log. */
    private fun engine(modelPath: String? = "/models/tiny.bin", text: suspend () -> String = { "" }) = replace(
        "transcriber",
        DictationTranscriber(
            ensureModel = { modelPath },
            withProvider = { _, _, use -> use(FakeProvider(text)) },
            wakeLock = FakeWakeLock(),
            lastTranscription = LastTranscriptionStore.instance,
            recordTally = { _, _ -> null },
            recordDebugEntry = debugRecorder::record,
            correctVocabulary = { VocabularyReplacer.Outcome(it) },
        ),
    )

    /** The service builds its parts lazily, from the app's singletons. */
    private fun replace(property: String, value: Any) =
        DictationService::class.java.getDeclaredField("$property\$delegate").apply { isAccessible = true }
            .set(service, lazyOf(value))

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
