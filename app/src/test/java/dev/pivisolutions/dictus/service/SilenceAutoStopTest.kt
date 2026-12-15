package dev.pivisolutions.dictus.service

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Silence auto-stop (#485): when a dictation stops by itself once the user stops talking. */
class SilenceAutoStopTest {

    // One capture read: 1365 samples at 16 kHz.
    private val chunkMs = AudioCaptureManager.READ_CHUNK_SAMPLES * 1_000L / RecordingDurationPolicy.SAMPLE_RATE_HZ

    private val quiet = 0.001f
    private val voice = 0.1f

    /**
     * Feeds [ms] of audio at [rms], chunk by chunk, and returns the time in ms from the start of this
     * segment at which the detector fired, or null.
     */
    private fun SilenceAutoStop.feed(rms: Float, ms: Long): Long? {
        var elapsed = 0L
        while (elapsed < ms) {
            elapsed += chunkMs
            if (onChunk(rms, chunkMs)) return elapsed
        }
        return null
    }

    @Test
    fun `about 2 s of silence after speech stops the dictation`() {
        val detector = SilenceAutoStop()
        assertNull(detector.feed(quiet, 500))
        assertNull(detector.feed(voice, 3_000))

        val firedAt = detector.feed(quiet, 5_000)

        assertTrue("fired at $firedAt ms of silence", firedAt != null)
        assertTrue(firedAt!! >= SilenceAutoStop.SILENCE_TO_STOP_MS)
        assertTrue(firedAt < SilenceAutoStop.SILENCE_TO_STOP_MS + chunkMs)
    }

    @Test
    fun `pauses shorter than the silence duration do not stop`() {
        val detector = SilenceAutoStop()
        detector.feed(quiet, 500)
        repeat(10) {
            assertNull(detector.feed(voice, 1_000))
            assertNull(detector.feed(quiet, SilenceAutoStop.SILENCE_TO_STOP_MS - 2 * chunkMs))
        }
    }

    @Test
    fun `no stop before any speech is heard`() {
        val detector = SilenceAutoStop()
        assertNull(detector.feed(quiet, 60_000))
        assertNull(detector.feed(0f, 60_000))
    }

    @Test
    fun `a very short dictation of one word still stops`() {
        val detector = SilenceAutoStop()
        detector.feed(quiet, 700)
        // One short word: about 250 ms, three reads.
        assertNull(detector.feed(voice, 3 * chunkMs))

        assertTrue(detector.feed(quiet, 3_000) != null)
    }

    @Test
    fun `a single loud chunk, a click, is not speech`() {
        val detector = SilenceAutoStop()
        detector.feed(quiet, 700)
        assertNull(detector.feed(voice, chunkMs))
        assertNull(detector.feed(quiet, 30_000))
    }

    @Test
    fun `threshold - a chunk counts as speech from SPEECH_MIN_RMS over a quiet floor`() {
        val below = SilenceAutoStop()
        below.feed(quiet, 700)
        below.feed(SilenceAutoStop.SPEECH_MIN_RMS * 0.9f, 1_000)
        assertNull(below.feed(quiet, 10_000))

        val at = SilenceAutoStop()
        at.feed(quiet, 700)
        at.feed(SilenceAutoStop.SPEECH_MIN_RMS, 1_000)
        assertTrue(at.feed(quiet, 10_000) != null)
    }

    @Test
    fun `threshold - over background noise, speech must be SPEECH_OVER_NOISE times louder`() {
        val noise = 0.02f

        val notLoudEnough = SilenceAutoStop()
        notLoudEnough.feed(noise, 1_000)
        assertNull(notLoudEnough.feed(noise * SilenceAutoStop.SPEECH_OVER_NOISE * 0.8f, 600))
        assertNull(notLoudEnough.feed(noise, 30_000))

        val loudEnough = SilenceAutoStop()
        loudEnough.feed(noise, 1_000)
        assertNull(loudEnough.feed(noise * SilenceAutoStop.SPEECH_OVER_NOISE * 1.5f, 600))
        assertTrue(loudEnough.feed(noise, 30_000) != null)
    }

    @Test
    fun `long speech without a pause does not raise its own threshold`() {
        val detector = SilenceAutoStop()
        detector.feed(quiet, 500)
        // A perfectly steady voice for 18 s, the worst case: speech holds the floor, so the voice stays
        // speech (CodeRabbit on #538: with the floor rising under it, it was rejected at about 8 s).
        assertNull(detector.feed(voice, 18_000))
        assertNull(detector.feed(quiet, 300))
        assertNull(detector.feed(voice, 18_000))
    }

    @Test
    fun `a word said right at the tap still counts as speech`() {
        val detector = SilenceAutoStop()
        // Six reads of speech from the very first one, then quiet: the first read set the floor at the
        // voice's level (CodeRabbit on #538), the first pause judges them again.
        assertNull(detector.feed(voice, 6 * chunkMs))

        val firedAt = detector.feed(quiet, 5_000)

        assertTrue("fired at $firedAt ms of silence", firedAt != null)
        assertTrue(firedAt!! < SilenceAutoStop.SILENCE_TO_STOP_MS + chunkMs)
    }

    @Test
    fun `noise from the start that dips a little is still not speech`() {
        val detector = SilenceAutoStop()
        detector.feed(0.05f, 3_000)
        // The floor falls to the dip: the opening's noise is judged again, and is not 3 times louder.
        assertNull(detector.feed(0.045f, 30_000))
    }

    @Test
    fun `noise that starts before any speech still ends the dictation`() {
        val detector = SilenceAutoStop()
        detector.feed(quiet, 1_000)
        // A loud noise starts mid-dictation: it reads as speech for SPEECH_HOLDS_FLOOR_MS, then the floor
        // rises to it and it counts as silence.
        val firedAt = detector.feed(0.05f, 60_000)
        assertTrue("fired at $firedAt ms into the noise", firedAt != null && firedAt < 40_000)
    }

    @Test
    fun `background noise from the start is not speech`() {
        val detector = SilenceAutoStop()
        // A loud fan or a street: well above SPEECH_MIN_RMS, for a whole minute.
        assertNull(detector.feed(0.05f, 60_000))
    }

    @Test
    fun `background noise after speech does not keep the dictation open forever`() {
        val detector = SilenceAutoStop()
        detector.feed(quiet, 500)
        detector.feed(voice, 2_000)

        // Steady noise begins as the user stops talking: it reads as speech for SPEECH_HOLDS_FLOOR_MS, then
        // the floor rises to it and it counts as silence.
        val firedAt = detector.feed(0.03f, 60_000)

        assertTrue("fired at $firedAt ms into the noise", firedAt != null && firedAt < 40_000)
    }

    @Test
    fun `speech over background noise then the noise alone stops`() {
        val detector = SilenceAutoStop()
        detector.feed(0.02f, 1_000)
        detector.feed(0.15f, 2_000)
        val firedAt = detector.feed(0.02f, 10_000)
        assertTrue("fired at $firedAt ms", firedAt != null && firedAt < SilenceAutoStop.SILENCE_TO_STOP_MS + 500)
    }

    @Test
    fun `fires only once`() {
        val detector = SilenceAutoStop()
        detector.feed(quiet, 500)
        detector.feed(voice, 1_000)
        assertTrue(detector.feed(quiet, 3_000) != null)
        detector.feed(voice, 1_000)
        assertNull(detector.feed(quiet, 10_000))
    }

    @Test
    fun `push measures the RMS of the samples`() {
        assertEquals(0.5f, SilenceAutoStop.rms(floatArrayOf(0.5f, -0.5f, 0.5f, -0.5f)), 1e-6f)
        assertEquals(0f, SilenceAutoStop.rms(FloatArray(0)), 0f)
    }

    // --- The setting ---

    @Test
    fun `setting is off when unset`() {
        assertFalse(SilenceAutoStop.isEnabled(emptyPreferences()))
        assertFalse(SilenceAutoStop.isEnabled(preferencesOf(PreferenceKeys.SILENCE_AUTO_STOP to false)))
        assertTrue(SilenceAutoStop.isEnabled(preferencesOf(PreferenceKeys.SILENCE_AUTO_STOP to true)))
    }

    // --- Through the capture loop, on a scripted microphone ---

    private val readScope = CoroutineScope(Dispatchers.Default)

    @After
    fun tearDown() = readScope.cancel()

    /** Returns [quietChunks] quiet reads, [voiceChunks] voiced ones, then quiet reads until [totalChunks]. */
    private class ScriptedMic(
        private val quietChunks: Int,
        private val voiceChunks: Int,
        private val totalChunks: Int,
    ) : PcmRecorder {
        private var reads = 0
        val finished = CountDownLatch(1)

        override fun read(buffer: FloatArray, size: Int): Int {
            if (reads >= totalChunks) {
                finished.countDown()
                return -1
            }
            val level = if (reads in quietChunks until quietChunks + voiceChunks) 0.1f else 0.001f
            for (i in 0 until size) buffer[i] = if (i % 2 == 0) level else -level
            reads++
            return size
        }

        override fun stop() = Unit

        override fun release() = Unit
    }

    private fun captureCallsOnSilence(detector: SilenceAutoStop?): Int = runBlocking {
        // 1 s of quiet, 1 s of voice, then 5 s of quiet, read as fast as the loop goes.
        val chunksPerSecond = (1_000 / chunkMs).toInt() + 1
        val mic = ScriptedMic(chunksPerSecond, chunksPerSecond, 7 * chunksPerSecond)
        val calls = AtomicInteger()
        val manager = AudioCaptureManager(null, null, null, { mic }, { 0L }, detector, { calls.incrementAndGet() })
        manager.start(readScope)
        assertTrue(mic.finished.await(5, TimeUnit.SECONDS))
        manager.stop()
        calls.get()
    }

    @Test
    fun `capture with the setting on asks for the stop once`() {
        assertEquals(1, captureCallsOnSilence(SilenceAutoStop()))
    }

    @Test
    fun `capture with the setting off never asks for a stop`() {
        assertEquals(0, captureCallsOnSilence(null))
    }
}
