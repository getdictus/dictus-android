package dev.pivisolutions.dictus.service

import android.media.AudioRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class AudioCaptureManagerTest {

    private val manager = AudioCaptureManager()

    @Test
    fun `energy history starts with 30 zero entries`() {
        // Before the first read the waveform renders all 30 bars flat, no slide-in.
        val history = manager.getEnergyHistory()
        assertEquals(30, history.size)
        history.forEach { assertEquals(0f, it, 0.0001f) }
    }

    @Test
    fun `read chunk matches the iOS tap converted to 16 kHz`() {
        // 4096 frames at 48 kHz = 1365 samples at 16 kHz -> 6 buckets per read, as on iOS.
        assertEquals(1365, AudioCaptureManager.READ_CHUNK_SAMPLES)
    }

    @Test
    fun `stop waits for final read reaching exact minimum sample count`() = runBlocking {
        assertFinalReadIsIncluded(RecordingDurationPolicy.MINIMUM_SAMPLE_COUNT)
    }

    @Test
    fun `stop waits for final read above minimum sample count`() = runBlocking {
        assertFinalReadIsIncluded(RecordingDurationPolicy.MINIMUM_SAMPLE_COUNT + 1)
    }

    private suspend fun assertFinalReadIsIncluded(finalSampleCount: Int) {
        val stopSignal = CompletableDeferred<Unit>()
        val collectedSamples = ArrayList<Float>()
        val captureJob = CoroutineScope(Dispatchers.Default).launch {
            stopSignal.await()
            // Model a blocking AudioRecord read that completes only after stop().
            delay(20)
            repeat(finalSampleCount) { collectedSamples.add(0.1f) }
        }

        manager.stopCaptureAndAwait(captureJob) { stopSignal.complete(Unit) }

        assertEquals(finalSampleCount, collectedSamples.size)
        assertTrue(RecordingDurationPolicy.canTranscribe(collectedSamples.size))
    }

    // --- Post-roll after the stop tap (#516), against a fake microphone on the real clock ---

    private fun now() = System.nanoTime() / 1_000_000L

    /**
     * A microphone that returns a full chunk every [chunkMs], each filled with its own index.
     * Like AudioRecord, stop() releases the read in flight: it returns a half chunk of [IN_FLIGHT],
     * and the next read ends the input. [stallAfterMs] stops delivering chunks (a stuck route);
     * [endAfterChunks] ends the input on its own with [endCode] (a recorder error).
     */
    private inner class FakeMic(
        private val chunkMs: Long = 20L,
        private val stallAfterMs: Long = Long.MAX_VALUE,
        private val endAfterChunks: Int = Int.MAX_VALUE,
        private val endCode: Int = -1,
    ) : PcmRecorder {
        private val openedAt = now()

        @Volatile var stopAtMs = -1L

        @Volatile var released = false

        @Volatile private var inFlightGiven = false
        val chunkReturnedAtMs = CopyOnWriteArrayList<Long>()

        override fun read(buffer: FloatArray, size: Int): Int {
            if (inFlightGiven) return -1
            if (chunkReturnedAtMs.size >= endAfterChunks) return endCode
            val until = now() + chunkMs
            while (now() < until || now() - openedAt >= stallAfterMs) {
                if (stopAtMs >= 0) {
                    inFlightGiven = true
                    buffer.fill(IN_FLIGHT, 0, size / 2)
                    return size / 2
                }
                Thread.sleep(1)
            }
            buffer.fill(chunkReturnedAtMs.size.toFloat(), 0, size)
            chunkReturnedAtMs += now()
            return size
        }

        override fun stop() {
            if (stopAtMs < 0) stopAtMs = now()
        }

        override fun release() {
            released = true
        }
    }

    private val readScope = CoroutineScope(Dispatchers.Default)

    @After
    fun tearDown() = readScope.cancel()

    private fun managerOn(mic: FakeMic) = AudioCaptureManager(null, null, null, { mic }, ::now)

    @Test
    fun `stop keeps reading 300 ms after the tap and keeps the chunk in flight`() = runBlocking {
        val mic = FakeMic()
        val manager = managerOn(mic)
        manager.start(readScope)
        delay(100)

        val tapAtMs = now()
        val samples = manager.stopAfterPostRoll()

        val stopDelayMs = mic.stopAtMs - tapAtMs
        assertTrue("recorder stopped $stopDelayMs ms after the tap, expected >= 300", stopDelayMs >= 300)
        assertTrue("recorder stopped $stopDelayMs ms after the tap, expected a bounded wait", stopDelayMs < 1_000)
        // Every chunk read, those after the tap included, is in the take.
        val chunk = AudioCaptureManager.READ_CHUNK_SAMPLES
        assertEquals(mic.chunkReturnedAtMs.size * chunk + chunk / 2, samples.size)
        val lastChunk = mic.chunkReturnedAtMs.size - 1
        assertTrue(mic.chunkReturnedAtMs[lastChunk] - tapAtMs >= 300)
        assertEquals(lastChunk.toFloat(), samples[lastChunk * chunk], 0f)
        // The read the recorder's stop released is kept, last.
        assertEquals(IN_FLIGHT, samples.last(), 0f)
        assertTrue(mic.released)
    }

    @Test
    fun `cancel stops at once and keeps nothing`() = runBlocking {
        val mic = FakeMic()
        val manager = managerOn(mic)
        manager.start(readScope)
        delay(100)

        val tapAtMs = now()
        manager.cancel()

        val stopDelayMs = mic.stopAtMs - tapAtMs
        assertTrue("cancel stopped the recorder $stopDelayMs ms after the tap", stopDelayMs < 100)
        assertTrue(mic.released)
        assertEquals(0, manager.stopAfterPostRoll().size)
    }

    @Test
    fun `cancel during the post-roll abandons it and keeps nothing`() = runBlocking {
        val mic = FakeMic()
        val manager = managerOn(mic)
        manager.start(readScope)
        delay(100)

        val tapAtMs = now()
        val stop = async { manager.stopAfterPostRoll() }
        delay(50)
        manager.cancel()
        val samples = stop.await()

        assertEquals("the cancelled take was returned", 0, samples.size)
        assertTrue("cancel waited for the post-roll", now() - tapAtMs < 300)
        assertTrue(mic.released)
    }

    @Test
    fun `stop gives up 400 ms past the deadline when no chunk comes`() = runBlocking {
        val mic = FakeMic(stallAfterMs = 100)
        val manager = managerOn(mic)
        manager.start(readScope)
        delay(150)
        val chunksBeforeTap = mic.chunkReturnedAtMs.size

        val tapAtMs = now()
        val samples = manager.stopAfterPostRoll()

        val stopDelayMs = mic.stopAtMs - tapAtMs
        assertTrue("recorder stopped $stopDelayMs ms after the tap, expected ~700", stopDelayMs in 700..1_500)
        val chunk = AudioCaptureManager.READ_CHUNK_SAMPLES
        assertEquals(chunksBeforeTap * chunk + chunk / 2, samples.size)
    }

    // --- The input ending on an error, the audio server's death (#525) ---

    private fun managerReportingFailures(mic: FakeMic, failures: MutableList<Int>) =
        managerOn(mic).apply { onInputFailed = { code -> failures += code } }

    @Test
    fun `an input that ends on an error is reported once with its code and keeps the audio`() = runBlocking {
        val failures = CopyOnWriteArrayList<Int>()
        val manager = managerReportingFailures(FakeMic(endAfterChunks = 3, endCode = AudioRecord.ERROR_DEAD_OBJECT), failures)
        manager.start(readScope)
        delay(150)

        assertEquals(listOf(AudioRecord.ERROR_DEAD_OBJECT), failures)
        assertEquals(3 * AudioCaptureManager.READ_CHUNK_SAMPLES, manager.capturedSampleCount)
        assertEquals(3 * AudioCaptureManager.READ_CHUNK_SAMPLES, manager.stopAfterPostRoll().size)
        assertEquals(1, failures.size)
    }

    @Test
    fun `a stop or a cancel ends the input without reporting an error`() = runBlocking {
        val failures = CopyOnWriteArrayList<Int>()
        for (end in listOf<suspend (AudioCaptureManager) -> Unit>({ it.stopAfterPostRoll() }, { it.stop() }, { it.cancel() })) {
            val manager = managerReportingFailures(FakeMic(), failures)
            manager.start(readScope)
            delay(60)
            end(manager)
        }

        assertTrue(failures.isEmpty())
    }

    @Test
    fun `stop does not wait when the input already ended`() = runBlocking {
        val mic = FakeMic(endAfterChunks = 3)
        val manager = managerOn(mic)
        manager.start(readScope)
        delay(150)

        val tapAtMs = now()
        val samples = manager.stopAfterPostRoll()

        assertTrue(now() - tapAtMs < 100)
        assertEquals(3 * AudioCaptureManager.READ_CHUNK_SAMPLES, samples.size)
    }

    @Test
    fun `post-roll ends on the first chunk read 300 ms after the tap`() {
        val tap = 1_000L
        assertEquals(null, StopPostRoll.end(1_299, tap, lastReadAtMs = 1_250, readLoopEnded = false, abandoned = false))
        assertEquals(null, StopPostRoll.end(1_350, tap, lastReadAtMs = 1_299, readLoopEnded = false, abandoned = false))
        assertEquals(StopPostRoll.End.DEADLINE, StopPostRoll.end(1_301, tap, lastReadAtMs = 1_300, readLoopEnded = false, abandoned = false))
        assertEquals(StopPostRoll.End.TIMEOUT, StopPostRoll.end(1_700, tap, lastReadAtMs = 900, readLoopEnded = false, abandoned = false))
        assertEquals(StopPostRoll.End.INPUT_STOPPED, StopPostRoll.end(1_010, tap, lastReadAtMs = 900, readLoopEnded = true, abandoned = false))
        assertEquals(StopPostRoll.End.ABANDONED, StopPostRoll.end(1_010, tap, lastReadAtMs = 1_400, readLoopEnded = true, abandoned = true))
    }

    @Test
    fun `null recorder from opener reports input failure`() = runBlocking {
        var failureCode: Int? = null
        val manager = AudioCaptureManager(null, null, null, openRecorder = { null }, nowMs = ::now)
        manager.onInputFailed = { code -> failureCode = code }

        manager.start(this)

        assertEquals(AudioRecord.ERROR_INVALID_OPERATION, failureCode)
    }

    private companion object {
        const val IN_FLIGHT = -1f
    }
}
