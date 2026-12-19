package dev.pivisolutions.dictus.ime.voice

import dev.pivisolutions.dictus.core.service.DictationController
import dev.pivisolutions.dictus.core.service.DictationSource
import dev.pivisolutions.dictus.core.service.DictationStartGuard
import dev.pivisolutions.dictus.core.service.DictationState
import dev.pivisolutions.dictus.core.service.KeyboardMicTap
import dev.pivisolutions.dictus.core.service.SttEngineState
import dev.pivisolutions.dictus.core.service.TranscriptionOutcome
import dev.pivisolutions.dictus.ime.input.ImeTranscriptionRetentionSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI state rendered by [dev.pivisolutions.dictus.ime.DictusVoiceImeService].
 *
 * Unlike [dev.pivisolutions.dictus.ime.DictusImeService], the voice IME has no letter keys:
 * it opens directly into voice capture and returns to the caller keyboard once done.
 */
sealed interface VoiceImeUiState {
    /** Waiting for DictationService binding or ACTION_START delivery before capture opens. */
    data object Starting : VoiceImeUiState

    /** Active audio capture owned by the voice IME. */
    data class Recording(
        val elapsedMs: Long,
        val energy: List<Float>,
    ) : VoiceImeUiState

    /** Capture stopped; STT engine is transcribing. */
    data object Transcribing : VoiceImeUiState

    /**
     * Setup issue, busy dictation, or non-text outcome (no words / failed).
     * Always presents a clear message and a "Back to keyboard" action so the user is never trapped.
     */
    data class Message(
        val reason: VoiceImeMessageReason,
    ) : VoiceImeUiState
}

enum class VoiceImeMessageReason {
    MICROPHONE_MISSING,
    MODEL_MISSING,
    DICTATION_IN_PROGRESS,
    CALL_HOLDS_MICROPHONE,
    START_FAILED,
    NO_WORDS_DETECTED,
    TRANSCRIPTION_FAILED,
}

/** Platform callbacks needed by [VoiceImeSessionController], fakeable in pure unit tests. */
interface VoiceImeHost {
    fun isMicPermissionGranted(): Boolean
    fun commitText(text: String): Boolean
    fun onTextCommitted(committed: Boolean) {}
    fun switchToPreviousInputMethod(): Boolean
    fun requestHideSelf()
}

/**
 * Pure Kotlin session controller for [dev.pivisolutions.dictus.ime.DictusVoiceImeService] (#572).
 *
 * Owns the voice-mode lifecycle rules:
 * - Auto-starts recording in [onStartInputView] only when `!restarting` and [DictationStartGuard]
 *   allows a new dictation (waiting for service binding if needed).
 * - Honors mic permission, missing model, call guard, and active foreign dictations without ever
 *   looping on state updates or restarts.
 * - On Confirm: transcribes, commits text on [TranscriptionOutcome.Transcribed] (including
 *   [TranscriptionOutcome.Partial]), and immediately switches back to the previous IME while the
 *   window is still active. Surfaces [TranscriptionOutcome.NoWordsDetected] and
 *   [TranscriptionOutcome.Failed] cleanly without trapping the user.
 * - On Cancel / Back: cancels capture if active and switches back to the previous IME, falling
 *   back to [VoiceImeHost.requestHideSelf] whenever [VoiceImeHost.switchToPreviousInputMethod]
 *   returns false.
 */
class VoiceImeSessionController(
    private val host: VoiceImeHost,
    private val scope: CoroutineScope,
    private val retentionSession: ImeTranscriptionRetentionSession = ImeTranscriptionRetentionSession(),
    private val onDictationTraceBegin: () -> Unit = {},
    private val onDictationTraceEnd: () -> Unit = {},
    private val onOutcomeLogged: (TranscriptionOutcome) -> Unit = {},
) {
    private val _uiState = MutableStateFlow<VoiceImeUiState>(VoiceImeUiState.Starting)
    val uiState: StateFlow<VoiceImeUiState> = _uiState.asStateFlow()

    private var controller: DictationController? = null
    private var serviceState: DictationState = DictationState.Idle
    private var engineState: SttEngineState = SttEngineState.Cold

    private var inputViewActive = false
    private var editorActive = false
    private var editorSessionId = 0L
    private var windowVisible = false
    private var pendingAutoStart = false
    private var startPending = false
    private var ownsCurrentSession = false
    private var confirmInFlight = false
    private var confirmedEditorSessionId: Long? = null

    private var editorEligible = false
    private var personalizedLearningAllowed = false

    fun onEditorPolicyUpdated(editorEligible: Boolean, personalizedLearningAllowed: Boolean) {
        this.editorEligible = editorEligible
        this.personalizedLearningAllowed = personalizedLearningAllowed
        if (ownsCurrentSession || startPending) {
            retentionSession.restrict(editorEligible, personalizedLearningAllowed)
        }
    }

    fun onControllerBound(dictationController: DictationController) {
        controller = dictationController
        serviceState = dictationController.state.value
        engineState = dictationController.engineState.value
        dictationController.prewarmEngine()

        if (inputViewActive && pendingAutoStart && windowVisible) {
            pendingAutoStart = false
            tryStartRecording()
        } else if (inputViewActive) {
            reconcileWithoutAutoStart()
        }
    }

    fun onControllerUnbound() {
        controller = null
        serviceState = DictationState.Idle
        engineState = SttEngineState.Cold
        startPending = false
        ownsCurrentSession = false
        confirmInFlight = false
        pendingAutoStart = false
        retentionSession.reset()
        if (inputViewActive) {
            _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.START_FAILED)
        }
    }

    fun onStartInput(restarting: Boolean) {
        editorActive = true
        if (!restarting) {
            editorSessionId++
        }
    }

    fun onStartInputView(restarting: Boolean, windowVisible: Boolean = true) {
        editorActive = true
        inputViewActive = true
        this.windowVisible = windowVisible
        if (restarting) return

        syncFromController()

        // Already running or starting our own session — never trigger a second capture.
        if (confirmInFlight) {
            if (confirmedEditorSessionId != editorSessionId) {
                _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.DICTATION_IN_PROGRESS)
            }
            return
        }
        if (ownsCurrentSession || startPending) return

        if (!DictationStartGuard.canStartNewDictation(serviceState, startPending)) {
            _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.DICTATION_IN_PROGRESS)
            return
        }

        // Mic permission can be evaluated before DictationService finishes binding.
        if (!host.isMicPermissionGranted()) {
            pendingAutoStart = false
            _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.MICROPHONE_MISSING)
            return
        }

        if (controller == null || !windowVisible) {
            pendingAutoStart = true
            _uiState.value = VoiceImeUiState.Starting
            return
        }

        pendingAutoStart = false
        tryStartRecording()
    }

    /**
     * Called once the IME window is actually visible to WindowManager (Android 14+/15 requires
     * UID_VISIBLE before DictationService can start a microphone foreground service).
     */
    fun onWindowShown() {
        windowVisible = true
        if (inputViewActive && pendingAutoStart && controller != null) {
            pendingAutoStart = false
            tryStartRecording()
        }
    }

    fun onWindowHidden() {
        windowVisible = false
        pendingAutoStart = false
    }

    fun onServiceStateChanged(state: DictationState) {
        serviceState = state
        when (state) {
            is DictationState.Recording -> {
                if (state.source == DictationSource.VOICE_IME) {
                    startPending = false
                    ownsCurrentSession = true
                    _uiState.value = VoiceImeUiState.Recording(state.elapsedMs, state.energy)
                } else {
                    startPending = false
                    ownsCurrentSession = false
                    _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.DICTATION_IN_PROGRESS)
                }
            }
            DictationState.Transcribing -> {
                if (ownsCurrentSession || confirmInFlight) {
                    startPending = false
                    _uiState.value = VoiceImeUiState.Transcribing
                } else {
                    _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.DICTATION_IN_PROGRESS)
                }
            }
            DictationState.Idle -> {
                // Never auto-start on Idle updates; doing so would loop after errors or stops.
                if (confirmInFlight || startPending) return
                if (ownsCurrentSession) {
                    // Our recording ended externally (e.g. notification Stop action).
                    ownsCurrentSession = false
                    retentionSession.reset()
                    if (inputViewActive) {
                        returnToPreviousIme()
                    }
                }
            }
        }
    }

    fun onEngineStateChanged(state: SttEngineState) {
        engineState = state
        // Never auto-start on engine updates. Only handle a cold-start race where prewarm
        // discovers ModelMissing right after startRecording() was queued from Cold.
        if (state is SttEngineState.ModelMissing && !confirmInFlight &&
            (startPending || (ownsCurrentSession && serviceState is DictationState.Recording))
        ) {
            startPending = false
            ownsCurrentSession = false
            retentionSession.reset()
            controller?.cancelRecording()
            onDictationTraceEnd()
            _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.MODEL_MISSING)
        }
    }

    fun onRecordingInterruption(source: DictationSource) {
        if (source == DictationSource.VOICE_IME && ownsCurrentSession && serviceState is DictationState.Recording) {
            onConfirm()
        }
    }

    fun onSilenceStop(source: DictationSource) {
        if (source == DictationSource.VOICE_IME && ownsCurrentSession && serviceState is DictationState.Recording) {
            onConfirm()
        }
    }

    fun onConfirm() {
        val activeController = controller ?: return
        if (confirmInFlight || !ownsCurrentSession) return
        if (serviceState !is DictationState.Recording) return

        confirmInFlight = true
        startPending = false
        _uiState.value = VoiceImeUiState.Transcribing
        val retention = retentionSession.consume()
        val sessionAtConfirm = editorSessionId
        confirmedEditorSessionId = sessionAtConfirm

        scope.launch {
            val outcome = try {
                activeController.confirmAndTranscribe(retention)
            } finally {
                confirmInFlight = false
                confirmedEditorSessionId = null
                ownsCurrentSession = false
                syncFromController()
            }
            onOutcomeLogged(outcome)
            val sameEditor = editorActive && inputViewActive && editorSessionId == sessionAtConfirm
            handleOutcome(outcome, sameEditor)
        }
    }

    fun onCancel() {
        cancelActiveRecording()
        returnToPreviousIme()
    }

    fun onBackToKeyboard() {
        cancelActiveRecording()
        returnToPreviousIme()
    }

    fun onRetry() {
        if (!inputViewActive) return
        tryStartRecording()
    }

    fun onFinishInputView() {
        inputViewActive = false
        windowVisible = false
        pendingAutoStart = false
        if (!confirmInFlight) {
            cancelActiveRecording()
        }
    }

    fun onFinishInput() {
        editorActive = false
        editorEligible = false
        personalizedLearningAllowed = false
        retentionSession.restrict(editorEligible = false, personalizedLearningAllowed = false)
    }

    fun onDestroy() {
        inputViewActive = false
        windowVisible = false
        pendingAutoStart = false
        if (!confirmInFlight) {
            cancelActiveRecording()
        }
    }

    private fun tryStartRecording() {
        syncFromController()

        if (!DictationStartGuard.canStartNewDictation(serviceState, startPending)) {
            if (!ownsCurrentSession) {
                _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.DICTATION_IN_PROGRESS)
            }
            return
        }

        when (KeyboardMicTap.decide(engineState, host.isMicPermissionGranted())) {
            KeyboardMicTap.MICROPHONE_REFUSED -> {
                _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.MICROPHONE_MISSING)
                return
            }
            KeyboardMicTap.OPEN_MODELS -> {
                _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.MODEL_MISSING)
                return
            }
            KeyboardMicTap.RECORD -> Unit
        }

        val activeController = controller
        if (activeController == null) {
            pendingAutoStart = true
            _uiState.value = VoiceImeUiState.Starting
            return
        }

        if (activeController.isCallHoldingMicrophone()) {
            _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.CALL_HOLDS_MICROPHONE)
            return
        }

        onDictationTraceBegin()
        activeController.prewarmEngine()
        retentionSession.begin(editorEligible, personalizedLearningAllowed)
        startPending = true
        _uiState.value = VoiceImeUiState.Starting

        val started = activeController.startRecording(DictationSource.VOICE_IME)
        if (started) {
            ownsCurrentSession = true
            // Sync immediately if the controller transitioned synchronously (e.g. fakes in tests).
            val current = activeController.state.value
            if (current is DictationState.Recording && current.source == DictationSource.VOICE_IME) {
                serviceState = current
                startPending = false
                _uiState.value = VoiceImeUiState.Recording(current.elapsedMs, current.energy)
            }
        } else {
            startPending = false
            ownsCurrentSession = false
            retentionSession.reset()
            onDictationTraceEnd()
            _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.START_FAILED)
        }
    }

    private fun handleOutcome(outcome: TranscriptionOutcome, sameEditor: Boolean) {
        when (outcome) {
            is TranscriptionOutcome.Transcribed -> {
                if (!sameEditor) return
                val committed = host.commitText(outcome.text)
                host.onTextCommitted(committed)
                returnToPreviousIme()
            }
            TranscriptionOutcome.NoWordsDetected -> {
                if (sameEditor) {
                    _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.NO_WORDS_DETECTED)
                }
            }
            TranscriptionOutcome.Failed -> {
                if (sameEditor) {
                    _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.TRANSCRIPTION_FAILED)
                }
            }
        }
    }

    private fun reconcileWithoutAutoStart() {
        when (val state = serviceState) {
            is DictationState.Recording -> {
                if (state.source == DictationSource.VOICE_IME) {
                    ownsCurrentSession = true
                    startPending = false
                    _uiState.value = VoiceImeUiState.Recording(state.elapsedMs, state.energy)
                } else {
                    _uiState.value = VoiceImeUiState.Message(VoiceImeMessageReason.DICTATION_IN_PROGRESS)
                }
            }
            DictationState.Transcribing -> {
                _uiState.value = if (ownsCurrentSession || confirmInFlight) {
                    VoiceImeUiState.Transcribing
                } else {
                    VoiceImeUiState.Message(VoiceImeMessageReason.DICTATION_IN_PROGRESS)
                }
            }
            DictationState.Idle -> Unit
        }
    }

    private fun syncFromController() {
        controller?.let { bound ->
            serviceState = bound.state.value
            engineState = bound.engineState.value
        }
    }

    private fun cancelActiveRecording() {
        pendingAutoStart = false
        if (ownsCurrentSession || startPending) {
            startPending = false
            ownsCurrentSession = false
            retentionSession.reset()
            controller?.cancelRecording()
        }
    }

    private fun returnToPreviousIme() {
        if (!host.switchToPreviousInputMethod()) {
            host.requestHideSelf()
        }
    }
}
