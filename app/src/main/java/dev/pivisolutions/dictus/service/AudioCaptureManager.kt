package dev.pivisolutions.dictus.service

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import dev.pivisolutions.dictus.core.audio.WaveformEnergy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * The microphone as the capture loop reads it: [AudioRecord] on a device, a fake in unit tests.
 */
internal interface PcmRecorder {
    /**
     * Blocking read of up to [size] samples into [buffer]; returns the count read, or <= 0 when the input
     * ended: after [stop], or on an error such as `AudioRecord.ERROR_DEAD_OBJECT` when the audio server dies.
     */
    fun read(buffer: FloatArray, size: Int): Int

    /** Stop recording. A read blocked in [read] returns with what it holds. */
    fun stop()

    fun release()
}

private class AudioRecordPcm(private val record: AudioRecord) : PcmRecorder {
    override fun read(buffer: FloatArray, size: Int): Int =
        record.read(buffer, 0, size, AudioRecord.READ_BLOCKING)

    override fun stop() = record.stop()

    override fun release() = record.release()
}

/**
 * Wraps the Android AudioRecord API to capture 16kHz mono Float32 audio.
 *
 * Audio samples accumulate in an in-memory buffer (ArrayList<Float>).
 * Each read chunk also feeds [WaveformEnergy], the iOS waveform pipeline, and [takeWriter]
 * when the take is kept on disk (#251). With [audioFocus], other apps' audio is lowered for the
 * length of the capture (#25).
 *
 * WHY Float32 (ENCODING_PCM_FLOAT): whisper.cpp expects float input.
 * Capturing directly in float avoids a PCM_16BIT-to-float conversion step.
 * Supported on all devices since API 23 (our minSdk is 29).
 *
 * WHY 16kHz: Whisper models expect 16kHz mono audio. Capturing at this rate
 * avoids resampling.
 *
 * [start], [stop], [stopAfterPostRoll] and [cancel] run on one thread (the main thread in the
 * service); the read loop runs on [Dispatchers.Default].
 *
 * @param openRecorder opens and starts the recorder; the default opens the device microphone.
 * @param nowMs a monotonic clock in ms, for the stop's post-roll (#516).
 * @param silenceAutoStop when the user setting is on (#485), judges each chunk; [onSilence] is called
 *   once, from the read loop, when the dictation must stop.
 */
class AudioCaptureManager internal constructor(
    private val audioManager: AudioManager?,
    private val takeWriter: TakeWriter?,
    private val audioFocus: DictationAudioFocus?,
    private val openRecorder: (() -> PcmRecorder?)?,
    private val nowMs: () -> Long,
    private val silenceAutoStop: SilenceAutoStop? = null,
    private val onSilence: () -> Unit = {},
) : AudioCapture {

    constructor(
        audioManager: AudioManager? = null,
        takeWriter: TakeWriter? = null,
        audioFocus: DictationAudioFocus? = null,
        silenceAutoStop: SilenceAutoStop? = null,
        onSilence: () -> Unit = {},
    ) : this(audioManager, takeWriter, audioFocus, null, { System.nanoTime() / 1_000_000L }, silenceAutoStop, onSilence)

    companion object {
        private const val SAMPLE_RATE = RecordingDurationPolicy.SAMPLE_RATE_HZ
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_FLOAT

        /**
         * Samples per read: the iOS tap delivers 4096 frames at 48 kHz, so ~1365 samples
         * once converted to 16 kHz. Reading the same amount keeps the waveform history
         * scrolling at the iOS speed (6 buckets every ~85 ms).
         */
        internal const val READ_CHUNK_SAMPLES = 4096 * SAMPLE_RATE / 48_000
    }

    private var recorder: PcmRecorder? = null
    private var captureJob: Job? = null
    private val samples = ArrayList<Float>()
    private val waveformEnergy = WaveformEnergy()

    // Written by the read loop, read by the stop's post-roll.
    @Volatile
    private var lastReadAtMs = 0L

    @Volatile
    private var readCount = 0

    // Set before the recorder is stopped: an input that ends without it ended on an error (#525).
    @Volatile
    private var stopRequested = false

    // A post-roll stop is joining the read loop; a cancel meanwhile only marks the take abandoned.
    private var collecting = false
    private var abandonedWhileCollecting = false

    override var onEnergyUpdate: (() -> Unit)? = null

    override var onInputFailed: ((code: Int) -> Unit)? = null

    override val capturedSampleCount: Int get() = synchronized(samples) { samples.size }

    /**
     * Start capturing audio.
     *
     * Opens the recorder and launches a coroutine that continuously
     * reads samples into the in-memory buffer. Energy updates are posted via
     * [onEnergyUpdate].
     *
     * @param scope CoroutineScope tied to the service lifecycle. The read loop
     *              runs on Dispatchers.Default (background thread pool) so it
     *              doesn't block the main thread.
     */
    override fun start(scope: CoroutineScope) {
        val activeRecorder = (openRecorder ?: ::openAudioRecord).invoke() ?: run {
            onInputFailed?.invoke(AudioRecord.ERROR_INVALID_OPERATION)
            return
        }
        recorder = activeRecorder
        stopRequested = false

        // Read loop on a background thread.
        // Each read produces a chunk of float samples. We accumulate them
        // and feed the waveform pipeline.
        captureJob = scope.launch(Dispatchers.Default) {
            val readBuffer = FloatArray(READ_CHUNK_SAMPLES)
            while (isActive) {
                val read = activeRecorder.read(readBuffer, readBuffer.size)
                if (read <= 0) {
                    if (!stopRequested) {
                        Timber.e("AudioRecord read ended without a stop: code=%d, samples=%d", read, capturedSampleCount)
                        onInputFailed?.invoke(read)
                    }
                    break
                }
                takeWriter?.append(readBuffer, read)
                synchronized(samples) {
                    for (i in 0 until read) {
                        samples.add(readBuffer[i])
                    }
                }
                lastReadAtMs = nowMs()
                readCount++
                waveformEnergy.push(readBuffer, read)
                onEnergyUpdate?.invoke()
                if (silenceAutoStop?.push(readBuffer, read) == true) onSilence()
            }
        }
    }

    private fun openAudioRecord(): PcmRecorder? {
        val minBufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
        if (minBufferSize <= 0) {
            Timber.e("AudioRecord.getMinBufferSize returned $minBufferSize -- device may not support ENCODING_PCM_FLOAT")
            return null
        }

        // Room for two read chunks, and never less than twice the minimum, so a chunk
        // being processed cannot overrun the recorder's buffer.
        val bufferSize = maxOf(minBufferSize * 2, READ_CHUNK_SAMPLES * Float.SIZE_BYTES * 2)

        val rec = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            bufferSize,
        )
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            Timber.e("AudioRecord failed to initialize (state=${rec.state})")
            rec.release()
            return null
        }
        val inputBackend = audioManager?.let { AndroidAudioInputRouteBackend(it, rec) }
        val route = dictationAudioRoute(inputBackend?.availableInputs().orEmpty())
        val routeResult = inputBackend?.let { requestInput(it, route) } ?: AudioInputRouteResult.NoBuiltInMic
        val focusHeld = audioFocus?.acquire(route.focusGain)
        rec.startRecording()
        Timber.d(
            "AudioRecord started: ${SAMPLE_RATE}Hz mono Float32, buffer=$bufferSize, " +
                "inputPreference=$routeResult, routedType=${rec.routedDevice?.type ?: "unknown"}, " +
                "audioFocus=${focusHeld?.let { if (it) "held" else "denied" } ?: "off"}",
        )
        return AudioRecordPcm(rec)
    }

    /**
     * Stop capturing now and return the collected audio samples.
     *
     * @return FloatArray of all captured samples at 16kHz mono.
     */
    override fun stop(): FloatArray {
        val job = captureJob
        val activeRecorder = recorder
        stopCaptureAndAwait(job) { stopRecorder(activeRecorder) }
        return finishStop(activeRecorder)
    }

    /**
     * Stop after keeping at least [StopPostRoll.KEEP_AFTER_TAP_MS] of audio past this call, the
     * stop tap, and return all the samples, the chunk in flight at the recorder's stop included
     * (#516). Suspends without blocking the caller's thread. A [cancel] during the wait discards
     * the take and returns an empty array; so does cancelling the caller.
     */
    override suspend fun stopAfterPostRoll(): FloatArray {
        val job = captureJob ?: return stop()
        val tapAtMs = nowMs()
        val readsAtTap = readCount
        val samplesAtTap = synchronized(samples) { samples.size }

        var end: StopPostRoll.End? = null
        try {
            while (true) {
                end = StopPostRoll.end(
                    nowMs = nowMs(),
                    tapAtMs = tapAtMs,
                    lastReadAtMs = lastReadAtMs,
                    readLoopEnded = job.isCompleted,
                    abandoned = captureJob !== job,
                )
                if (end != null) break
                delay(StopPostRoll.POLL_MS)
            }
        } finally {
            // The caller was cancelled mid-wait: release the microphone, keep nothing.
            if (end == null) cancel()
        }
        if (end == StopPostRoll.End.ABANDONED) {
            logPostRoll(tapAtMs, readsAtTap, samplesAtTap, samplesAtTap, end)
            return FloatArray(0)
        }

        val activeRecorder = recorder
        collecting = true
        withContext(NonCancellable) {
            // Stopping the recorder releases the blocking read: its chunk lands before the join returns.
            stopRecorder(activeRecorder)
            job.join()
        }
        collecting = false
        val samplesAtEnd = synchronized(samples) { samples.size }
        if (abandonedWhileCollecting) {
            abandonedWhileCollecting = false
            finishStop(activeRecorder)
            logPostRoll(tapAtMs, readsAtTap, samplesAtTap, samplesAtTap, StopPostRoll.End.ABANDONED)
            return FloatArray(0)
        }
        logPostRoll(tapAtMs, readsAtTap, samplesAtTap, samplesAtEnd, end!!)
        return finishStop(activeRecorder)
    }

    // keptAfterTapMs: from the tap to the return of the last chunk kept, as iOS logs it.
    private fun logPostRoll(tapAtMs: Long, readsAtTap: Int, samplesAtTap: Int, samplesAtEnd: Int, end: StopPostRoll.End) {
        val readAfterTap = readCount > readsAtTap
        val keptAfterTapMs = if (end == StopPostRoll.End.ABANDONED || !readAfterTap) 0L else lastReadAtMs - tapAtMs
        Timber.i(
            "stopTiming step=postRoll keptAfterTapMs=%d buffers=%d samplesAfterTapMs=%d ended=%s",
            keptAfterTapMs,
            readCount - readsAtTap,
            (samplesAtEnd - samplesAtTap) * 1_000L / SAMPLE_RATE,
            end.logName,
        )
    }

    private fun stopRecorder(activeRecorder: PcmRecorder?) {
        stopRequested = true
        activeRecorder?.stop()
    }

    private fun finishStop(activeRecorder: PcmRecorder?): FloatArray {
        captureJob = null
        activeRecorder?.release()
        recorder = null
        audioFocus?.release()
        takeWriter?.close()
        Timber.d("AudioRecord stopped, captured ${samples.size} samples")
        val result: FloatArray
        synchronized(samples) {
            result = samples.toFloatArray()
            samples.clear()
        }
        waveformEnergy.reset()
        return result
    }

    /**
     * Cancel capturing and discard all audio data, at once: it never waits for a post-roll.
     */
    override fun cancel() {
        if (collecting) {
            // The post-roll stop is joining the read loop: it releases everything and keeps nothing.
            abandonedWhileCollecting = true
            Timber.d("AudioRecord cancelled while its stop collects, samples discarded")
            return
        }
        val job = captureJob
        // Clear it before the blocking join: a post-roll stop that resumes during the join
        // (nested runBlocking shares its event loop) must see the take abandoned, not ended.
        captureJob = null
        val activeRecorder = recorder
        job?.cancel()
        stopCaptureAndAwait(job) { stopRecorder(activeRecorder) }
        activeRecorder?.release()
        recorder = null
        audioFocus?.release()
        takeWriter?.close()
        synchronized(samples) {
            samples.clear()
        }
        waveformEnergy.reset()
        Timber.d("AudioRecord cancelled, samples discarded")
    }

    /** The 30 waveform levels for the audio read so far (all zero before the first read). */
    override fun getEnergyHistory(): List<Float> = waveformEnergy.snapshot()

    /**
     * Stop the recorder before waiting for the capture loop. AudioRecord.stop()
     * releases a blocking read, allowing its final chunk to be appended before
     * the caller snapshots [samples]. The controller API is synchronous, so the
     * short join is intentionally bridged here rather than exposing a racy result.
     */
    internal fun stopCaptureAndAwait(job: Job?, stopRecorder: () -> Unit) {
        stopRecorder()
        if (job != null) {
            runBlocking { job.join() }
        }
    }
}
