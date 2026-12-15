package dev.pivisolutions.dictus.service

import dev.pivisolutions.dictus.core.service.DictationSource
import dev.pivisolutions.dictus.core.service.DictationState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The microphone capture [DictationRecorder] drives; [AudioCaptureManager] in production. */
interface AudioCapture {
    /** Called after each read chunk, once the waveform levels include it. */
    var onEnergyUpdate: (() -> Unit)?

    /** Called from the read loop when the input ends without a stop, with the read's code (#525). */
    var onInputFailed: ((code: Int) -> Unit)?
    fun start(scope: CoroutineScope)
    /** Stop at once and return the samples. */
    fun stop(): FloatArray

    /** Stop once the audio after this call, the stop tap, is kept, and return the samples (#516). */
    suspend fun stopAfterPostRoll(): FloatArray

    /** Discard the capture at once, also during a [stopAfterPostRoll] wait. */
    fun cancel()
    fun getEnergyHistory(): List<Float>

    /** The samples captured so far, read by the call guard (#523). */
    val capturedSampleCount: Int get() = 0
}

/**
 * Owns the one live capture and its timer, and publishes [DictationState.Recording] (#237).
 *
 * WHY: the keyboard and the app share the dictation service. A second start used to replace the
 * capture and its timer without stopping them, so the first AudioRecord kept reading and its
 * callbacks kept writing Recording after every stop. Here a start releases any previous capture
 * first, and a capture's callbacks and timer write only while it is the current one.
 *
 * [start], [stop] and [cancel] run on the main thread. Energy callbacks arrive from the read loop.
 *
 * @param onCaptureFailed called on [scope] when the live capture's input ends on an error (#525), with
 *   the capture still current: a capture already stopped or replaced reports nothing.
 */
class DictationRecorder(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<DictationState>,
    private val onCaptureFailed: (source: DictationSource, code: Int) -> Unit = { _, _ -> },
    private val newCapture: (DictationSource) -> AudioCapture,
) {
    @Volatile
    private var current: AudioCapture? = null

    @Volatile
    private var elapsedMs = 0L
    private var timerJob: Job? = null

    // Detached, but still keeping the audio after the stop tap (#516): a cancel must reach it.
    private var stopping: AudioCapture? = null

    val isCapturing: Boolean get() = current != null

    /** The samples the live capture holds; 0 when nothing records. */
    val capturedSampleCount: Int get() = current?.capturedSampleCount ?: 0

    fun start(source: DictationSource) {
        cancel()
        val capture = newCapture(source)
        current = capture
        elapsedMs = 0L
        state.value = DictationState.Recording(source, elapsedMs = 0L, energy = emptyList())
        capture.onEnergyUpdate = {
            if (current === capture) {
                state.value = DictationState.Recording(source, elapsedMs, capture.getEnergyHistory())
            }
        }
        capture.onInputFailed = { code ->
            scope.launch { if (current === capture) onCaptureFailed(source, code) }
        }
        capture.start(scope)
        timerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                if (current !== capture) break
                elapsedMs += 1000L
                state.value = DictationState.Recording(source, elapsedMs, capture.getEnergyHistory())
            }
        }
    }

    /** Stop the live capture now and return its samples; empty when nothing records. */
    fun stop(): FloatArray = release()?.stop() ?: FloatArray(0)

    /**
     * Stop the live capture once the audio after the stop tap is kept (#516), and return its
     * samples; empty when nothing records or a [cancel] came meanwhile. The capture is detached at
     * once: [isCapturing] is false and nothing writes Recording during the wait.
     */
    suspend fun stopAfterPostRoll(): FloatArray {
        val capture = release() ?: return FloatArray(0)
        stopping = capture
        try {
            return capture.stopAfterPostRoll()
        } finally {
            if (stopping === capture) stopping = null
        }
    }

    /** Discard the live capture, and a capture still keeping its tail, if any. */
    fun cancel() {
        release()?.cancel()
        stopping?.let { capture ->
            stopping = null
            capture.cancel()
        }
    }

    // Detach before stopping: stop() and cancel() join the read loop, so a callback already
    // past its check lands before the caller writes the next state, and none comes after.
    private fun release(): AudioCapture? {
        val capture = current
        current = null
        timerJob?.cancel()
        timerJob = null
        elapsedMs = 0L
        return capture
    }
}
