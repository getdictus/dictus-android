package dev.pivisolutions.dictus.service

import android.Manifest
import android.app.Application
import android.content.Intent
import android.media.AudioRecord
import android.os.Looper
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import dagger.hilt.android.EntryPointAccessors
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.service.DictationSource
import dev.pivisolutions.dictus.core.service.DictationState
import dev.pivisolutions.dictus.recording.LastTranscriptionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
import java.time.Duration
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Silence auto-stop (#485) on the real service, its microphone fed with quiet, a word, then silence
 * (CodeRabbit on #538).
 */
@RunWith(RobolectricTestRunner::class)
class DictationServiceSilenceStopTest {

    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val dataStore get() = EntryPointAccessors.fromApplication(app, DictationServiceEntryPoint::class.java).dataStore()

    private lateinit var controller: ServiceController<DictationService>
    private val service get() = controller.get()
    private val collectScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        // Per recorder: 4 quiet reads, 6 voiced ones (~0.5 s), then silence until the recorder stops,
        // at roughly ten times the real pace.
        val reads = Collections.synchronizedMap(IdentityHashMap<AudioRecord, Int>())
        ShadowAudioRecord.setSourceProvider { record ->
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInFloatArray(audioData: FloatArray, offsetInFloats: Int, sizeInFloats: Int, isBlocking: Boolean): Int {
                    if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) return AudioRecord.ERROR_INVALID_OPERATION
                    val count = reads.merge(record, 1, Int::plus)!!
                    Thread.sleep(8)
                    val level = if (count in 5..10) 0.1f else 0f
                    for (i in offsetInFloats until offsetInFloats + sizeInFloats) {
                        audioData[i] = if (i % 2 == 0) level else -level
                    }
                    return sizeInFloats
                }
            }
        }
        runBlocking { dataStore.edit { it[PreferenceKeys.SILENCE_AUTO_STOP] = true } }
    }

    @After
    fun tearDown() {
        collectScope.cancel()
        if (::controller.isInitialized) controller.destroy()
        ShadowAudioRecord.clearSource()
        LastTranscriptionStore.instance.clear()
        // The DataStore outlives one test in this JVM: leave the setting as other tests expect it.
        runBlocking { dataStore.edit { it.remove(PreferenceKeys.SILENCE_AUTO_STOP) } }
    }

    private fun start(source: DictationSource) {
        assertTrue(service.startRecording(source))
        controller.withIntent(Intent(DictationService.ACTION_START)).startCommand(0, 1)
    }

    /** Runs the main looper, as the real one would, until [done] or about [timeoutMs] of real time. */
    private fun runMainUntil(timeoutMs: Long, done: () -> Boolean) {
        val until = System.nanoTime() + timeoutMs * 1_000_000L
        while (!done() && System.nanoTime() < until) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        }
    }

    @Test
    fun `a setting saved before the service starts applies to its first take`() {
        // onCreate without running the main looper after it (ServiceController.create() would): the mic
        // tap lands before the setting's DataStore read has reached the main thread.
        controller = Robolectric.buildService(DictationService::class.java)
        service.onCreate()
        val stops = Collections.synchronizedList(ArrayList<DictationSource>())
        collectScope.launch { service.silenceStops.collect { stops += it } }
        Thread.sleep(100)

        start(DictationSource.KEYBOARD)
        runMainUntil(5_000) { stops.isNotEmpty() }

        assertEquals(listOf(DictationSource.KEYBOARD), stops.toList())
    }

    @Test
    fun `an app take with no screen to take the silence stop is stopped by the service`() {
        controller = Robolectric.buildService(DictationService::class.java).create()
        runMainUntil(300) { false } // the setting is loaded: only the missing collector is tested

        // Nobody collects silenceStops: the app's recording screen was left while its take records (#248).
        start(DictationSource.APP)
        assertTrue(service.state.value is DictationState.Recording)
        runMainUntil(8_000) { service.state.value !is DictationState.Recording }

        assertTrue(
            "still ${service.state.value::class.simpleName} after the silence",
            service.state.value !is DictationState.Recording,
        )
    }
}
