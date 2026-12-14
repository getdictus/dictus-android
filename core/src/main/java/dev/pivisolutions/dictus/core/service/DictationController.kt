package dev.pivisolutions.dictus.core.service

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Explicit caller-owned lifetime for a successful transcription. */
enum class TranscriptionRetention {
    EPHEMERAL,
    PERSIST_HISTORY,
}

/**
 * Contract for controlling dictation recording from the IME.
 *
 * This interface lives in the core module so the ime module can reference it
 * without depending on the app module. DictationService in the app module
 * implements this interface and exposes it through its LocalBinder.
 *
 * WHY an interface: The ime module cannot depend on the app module (that would
 * create a circular dependency). By defining the contract in core, both modules
 * can share the type without coupling.
 */
interface DictationController {

    /** Observable state for the IME to collect via collectAsState(). */
    val state: StateFlow<DictationState>

    /** Observable native engine readiness, independent from recording state. */
    val engineState: StateFlow<SttEngineState>

    /** Warm the downloaded active model without starting audio or downloading data. */
    fun prewarmEngine()

    /**
     * Start recording via foreground service, for the surface [source].
     * Returns false, and changes nothing, when [DictationStartGuard] refuses the start.
     */
    fun startRecording(source: DictationSource): Boolean

    /** Stop recording and return captured audio buffer. */
    fun stopRecording(): FloatArray

    /** Cancel recording and discard all audio data. */
    fun cancelRecording()

    /**
     * Stop recording, transcribe the audio, and return what it produced.
     * Transitions: Recording -> Transcribing -> Idle.
     * Returns the post-processed text, [TranscriptionOutcome.NoWordsDetected] when there is
     * nothing to insert, or [TranscriptionOutcome.Failed].
     */
    suspend fun confirmAndTranscribe(retention: TranscriptionRetention): TranscriptionOutcome

    /**
     * True when a phone call holds the microphone and the call guard (#523) is on: [startRecording]
     * would refuse. A surface asks first so it can say why, with iOS's sentence. False by default.
     */
    fun isCallHoldingMicrophone(): Boolean = false

    /**
     * A call arrived while recording (#523), or the microphone's input ended on an error (#525): emits the
     * source of the dictation it ended. The surface that started it stops it as its ✓ would, so the text
     * reaches the same place. Empty by default.
     */
    val recordingInterruptions: Flow<DictationSource>
        get() = emptyFlow()

    /**
     * The user stopped talking while recording, with the silence auto-stop setting on (#485): emits the
     * source of the dictation. The surface that started it stops it as its ✓ would. Empty by default.
     */
    val silenceStops: Flow<DictationSource>
        get() = emptyFlow()
}
