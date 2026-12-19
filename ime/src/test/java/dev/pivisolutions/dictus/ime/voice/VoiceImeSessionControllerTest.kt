package dev.pivisolutions.dictus.ime.voice

import dev.pivisolutions.dictus.core.service.DictationController
import dev.pivisolutions.dictus.core.service.DictationSource
import dev.pivisolutions.dictus.core.service.DictationState
import dev.pivisolutions.dictus.core.service.SttEngineState
import dev.pivisolutions.dictus.core.service.TranscriptionOutcome
import dev.pivisolutions.dictus.core.service.TranscriptionRetention
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceImeSessionControllerTest {

    private class RecordingFakeController(
        initialState: DictationState = DictationState.Idle,
        initialEngineState: SttEngineState = SttEngineState.Ready("tiny"),
        var startSucceeds: Boolean = true,
        var syncStateOnStart: Boolean = true,
        var callHoldsMic: Boolean = false,
    ) : DictationController {
        override val state = MutableStateFlow(initialState)
        override val engineState = MutableStateFlow(initialEngineState)

        val startedSources = mutableListOf<DictationSource>()
        var prewarmCalls = 0
        var cancelCalls = 0
        var confirmCalls = 0
        val confirmRetentions = mutableListOf<TranscriptionRetention>()
        var nextOutcome: TranscriptionOutcome = TranscriptionOutcome.Text("hello world")
        var pendingConfirm: CompletableDeferred<TranscriptionOutcome>? = null

        override fun prewarmEngine() {
            prewarmCalls++
        }

        override fun startRecording(source: DictationSource): Boolean {
            startedSources += source
            if (!startSucceeds) return false
            if (syncStateOnStart) {
                state.value = DictationState.Recording(source)
            }
            return true
        }

        override fun stopRecording(): FloatArray {
            state.value = DictationState.Idle
            return FloatArray(0)
        }

        override fun cancelRecording() {
            cancelCalls++
            state.value = DictationState.Idle
        }

        override suspend fun confirmAndTranscribe(retention: TranscriptionRetention): TranscriptionOutcome {
            confirmCalls++
            confirmRetentions += retention
            state.value = DictationState.Transcribing
            val outcome = pendingConfirm?.await() ?: nextOutcome
            state.value = DictationState.Idle
            return outcome
        }

        override fun isCallHoldingMicrophone(): Boolean = callHoldsMic
    }

    private class FakeVoiceImeHost(
        var micGranted: Boolean = true,
        var switchSucceeds: Boolean = true,
        var commitSucceeds: Boolean = true,
    ) : VoiceImeHost {
        val events = mutableListOf<String>()
        val committedTexts = mutableListOf<String>()
        var switchCalls = 0
        var hideSelfCalls = 0
        var lastTextCommittedCallback: Boolean? = null

        override fun isMicPermissionGranted(): Boolean = micGranted

        override fun commitText(text: String): Boolean {
            events += "commit:$text"
            committedTexts += text
            return commitSucceeds
        }

        override fun onTextCommitted(committed: Boolean) {
            lastTextCommittedCallback = committed
        }

        override fun switchToPreviousInputMethod(): Boolean {
            events += "switchToPrevious"
            switchCalls++
            return switchSucceeds
        }

        override fun requestHideSelf() {
            events += "requestHideSelf"
            hideSelfCalls++
        }
    }

    private fun TestScope.createSession(
        host: FakeVoiceImeHost = FakeVoiceImeHost(),
        controller: RecordingFakeController? = RecordingFakeController(),
    ): Triple<VoiceImeSessionController, FakeVoiceImeHost, RecordingFakeController?> {
        val session = VoiceImeSessionController(host = host, scope = this)
        if (controller != null) {
            session.onControllerBound(controller)
        }
        return Triple(session, host, controller)
    }

    @Test
    fun `auto-starts recording when idle and not restarting`() = runTest {
        val (session, _, controller) = createSession()

        session.onStartInputView(restarting = false)

        assertEquals(listOf(DictationSource.VOICE_IME), controller!!.startedSources)
        assertTrue(session.uiState.value is VoiceImeUiState.Recording)
    }

    @Test
    fun `auto-starts once service binds when onStartInputView arrives before binding`() = runTest {
        val host = FakeVoiceImeHost()
        val controller = RecordingFakeController()
        val session = VoiceImeSessionController(host = host, scope = this)

        session.onStartInputView(restarting = false)
        assertEquals(VoiceImeUiState.Starting, session.uiState.value)
        assertTrue(controller.startedSources.isEmpty())

        session.onControllerBound(controller)

        assertEquals(listOf(DictationSource.VOICE_IME), controller.startedSources)
        assertTrue(session.uiState.value is VoiceImeUiState.Recording)
    }

    @Test
    fun `waits for onWindowShown before starting microphone FGS when window is not yet visible`() = runTest {
        val (session, _, controller) = createSession()

        session.onStartInputView(restarting = false, windowVisible = false)
        assertEquals(VoiceImeUiState.Starting, session.uiState.value)
        assertTrue(controller!!.startedSources.isEmpty())

        session.onWindowShown()
        assertEquals(listOf(DictationSource.VOICE_IME), controller.startedSources)
        assertTrue(session.uiState.value is VoiceImeUiState.Recording)
    }

    @Test
    fun `onWindowHidden before onWindowShown cancels pending auto-start`() = runTest {
        val (session, _, controller) = createSession()

        session.onStartInputView(restarting = false, windowVisible = false)
        session.onWindowHidden()
        session.onWindowShown()

        assertTrue(controller!!.startedSources.isEmpty())
    }

    @Test
    fun `does not auto-start when restarting is true`() = runTest {
        val (session, _, controller) = createSession()

        session.onStartInputView(restarting = true)

        assertTrue(controller!!.startedSources.isEmpty())
    }

    @Test
    fun `does not auto-start when already recording or transcribing`() = runTest {
        val controller = RecordingFakeController(initialState = DictationState.Recording(DictationSource.APP))
        val (session, host, _) = createSession(controller = controller)

        session.onStartInputView(restarting = false)

        assertTrue(controller.startedSources.isEmpty())
        assertEquals(
            VoiceImeUiState.Message(VoiceImeMessageReason.DICTATION_IN_PROGRESS),
            session.uiState.value,
        )

        // Repeated state updates must never trigger a start loop.
        session.onServiceStateChanged(DictationState.Transcribing)
        session.onServiceStateChanged(DictationState.Idle)
        assertTrue(controller.startedSources.isEmpty())

        // Back button returns to caller keyboard without cancelling the foreign recording.
        session.onBackToKeyboard()
        assertEquals(0, controller.cancelCalls)
        assertEquals(1, host.switchCalls)
    }

    @Test
    fun `does not start a second capture when already recording own session`() = runTest {
        val (session, _, controller) = createSession()

        session.onStartInputView(restarting = false)
        session.onStartInputView(restarting = false)

        assertEquals(1, controller!!.startedSources.size)
    }

    @Test
    fun `blocks without looping when microphone permission is missing and back returns`() = runTest {
        val host = FakeVoiceImeHost(micGranted = false)
        val controller = RecordingFakeController()
        val (session, _, _) = createSession(host = host, controller = controller)

        session.onStartInputView(restarting = false)

        assertTrue(controller.startedSources.isEmpty())
        assertEquals(
            VoiceImeUiState.Message(VoiceImeMessageReason.MICROPHONE_MISSING),
            session.uiState.value,
        )

        // State updates and restarts must not loop or clear the blocked state.
        session.onServiceStateChanged(DictationState.Idle)
        session.onEngineStateChanged(SttEngineState.Ready("tiny"))
        session.onStartInputView(restarting = true)
        assertTrue(controller.startedSources.isEmpty())
        assertEquals(
            VoiceImeUiState.Message(VoiceImeMessageReason.MICROPHONE_MISSING),
            session.uiState.value,
        )

        session.onBackToKeyboard()
        assertEquals(1, host.switchCalls)
        assertEquals(0, host.hideSelfCalls)
    }

    @Test
    fun `blocks without looping when model is missing and back returns`() = runTest {
        val controller = RecordingFakeController(initialEngineState = SttEngineState.ModelMissing("tiny"))
        val (session, host, _) = createSession(controller = controller)

        session.onStartInputView(restarting = false)

        assertTrue(controller.startedSources.isEmpty())
        assertEquals(
            VoiceImeUiState.Message(VoiceImeMessageReason.MODEL_MISSING),
            session.uiState.value,
        )

        session.onServiceStateChanged(DictationState.Idle)
        session.onStartInputView(restarting = true)
        assertTrue(controller.startedSources.isEmpty())

        session.onBackToKeyboard()
        assertEquals(1, host.switchCalls)
    }

    @Test
    fun `cold-start race where prewarm discovers ModelMissing cancels recording and shows setup`() = runTest {
        val controller = RecordingFakeController(initialEngineState = SttEngineState.Cold)
        val (session, _, _) = createSession(controller = controller)

        session.onStartInputView(restarting = false)
        assertTrue(session.uiState.value is VoiceImeUiState.Recording)

        session.onEngineStateChanged(SttEngineState.ModelMissing("tiny"))

        assertEquals(1, controller.cancelCalls)
        assertEquals(
            VoiceImeUiState.Message(VoiceImeMessageReason.MODEL_MISSING),
            session.uiState.value,
        )
    }

    @Test
    fun `blocks when phone call holds microphone`() = runTest {
        val controller = RecordingFakeController(callHoldsMic = true)
        val (session, host, _) = createSession(controller = controller)

        session.onStartInputView(restarting = false)

        assertTrue(controller.startedSources.isEmpty())
        assertEquals(
            VoiceImeUiState.Message(VoiceImeMessageReason.CALL_HOLDS_MICROPHONE),
            session.uiState.value,
        )
        session.onBackToKeyboard()
        assertEquals(1, host.switchCalls)
    }

    @Test
    fun `confirm transcribes, commits text, and switches back to previous IME in order`() = runTest(StandardTestDispatcher()) {
        val controller = RecordingFakeController().apply {
            nextOutcome = TranscriptionOutcome.Text("Bonjour FlorisBoard")
        }
        val (session, host, _) = createSession(controller = controller)
        session.onEditorPolicyUpdated(editorEligible = true, personalizedLearningAllowed = true)

        session.onStartInputView(restarting = false)
        session.onConfirm()
        assertEquals(VoiceImeUiState.Transcribing, session.uiState.value)

        advanceUntilIdle()

        assertEquals(listOf("Bonjour FlorisBoard"), host.committedTexts)
        assertEquals(true, host.lastTextCommittedCallback)
        assertEquals(listOf("commit:Bonjour FlorisBoard", "switchToPrevious"), host.events)
        assertEquals(listOf(TranscriptionRetention.PERSIST_HISTORY), controller.confirmRetentions)
    }

    @Test
    fun `confirm handles Partial outcome by committing partial text and returning`() = runTest(StandardTestDispatcher()) {
        val controller = RecordingFakeController().apply {
            nextOutcome = TranscriptionOutcome.Partial("Partial words")
        }
        val (session, host, _) = createSession(controller = controller)

        session.onStartInputView(restarting = false)
        session.onConfirm()
        advanceUntilIdle()

        assertEquals(listOf("Partial words"), host.committedTexts)
        assertEquals(listOf("commit:Partial words", "switchToPrevious"), host.events)
    }

    @Test
    fun `double confirm while transcribing only invokes confirmAndTranscribe once`() = runTest(StandardTestDispatcher()) {
        val deferred = CompletableDeferred<TranscriptionOutcome>()
        val controller = RecordingFakeController().apply { pendingConfirm = deferred }
        val (session, host, _) = createSession(controller = controller)

        session.onStartInputView(restarting = false)
        session.onConfirm()
        session.onConfirm()
        deferred.complete(TranscriptionOutcome.Text("Once"))
        advanceUntilIdle()

        assertEquals(1, controller.confirmCalls)
        assertEquals(listOf("Once"), host.committedTexts)
    }

    @Test
    fun `cancel discards recording and switches back to previous IME`() = runTest {
        val (session, host, controller) = createSession()

        session.onStartInputView(restarting = false)
        session.onCancel()

        assertEquals(1, controller!!.cancelCalls)
        assertEquals(1, host.switchCalls)
        assertEquals(0, host.hideSelfCalls)
        assertTrue(host.committedTexts.isEmpty())
    }

    @Test
    fun `falls back to requestHideSelf when switchToPreviousInputMethod returns false`() = runTest(StandardTestDispatcher()) {
        val host = FakeVoiceImeHost(switchSucceeds = false)
        val controller = RecordingFakeController().apply {
            nextOutcome = TranscriptionOutcome.Text("Fallback")
        }
        val (session, _, _) = createSession(host = host, controller = controller)

        // Confirm fallback
        session.onStartInputView(restarting = false)
        session.onConfirm()
        advanceUntilIdle()
        assertEquals(listOf("commit:Fallback", "switchToPrevious", "requestHideSelf"), host.events)

        // Cancel fallback
        host.events.clear()
        session.onStartInputView(restarting = false)
        session.onCancel()
        assertEquals(listOf("switchToPrevious", "requestHideSelf"), host.events)
    }

    @Test
    fun `NoWordsDetected shows message without trapping the user and allows retry or back`() = runTest(StandardTestDispatcher()) {
        val controller = RecordingFakeController().apply {
            nextOutcome = TranscriptionOutcome.NoWordsDetected
        }
        val (session, host, _) = createSession(controller = controller)

        session.onStartInputView(restarting = false)
        session.onConfirm()
        advanceUntilIdle()

        assertTrue(host.committedTexts.isEmpty())
        assertEquals(0, host.switchCalls)
        assertEquals(
            VoiceImeUiState.Message(VoiceImeMessageReason.NO_WORDS_DETECTED),
            session.uiState.value,
        )

        // Retry starts a fresh recording.
        session.onRetry()
        assertEquals(2, controller.startedSources.size)
        assertTrue(session.uiState.value is VoiceImeUiState.Recording)

        // Back exits cleanly.
        session.onBackToKeyboard()
        assertEquals(1, controller.cancelCalls)
        assertEquals(1, host.switchCalls)
    }

    @Test
    fun `Failed outcome shows error without trapping the user and back exits cleanly`() = runTest(StandardTestDispatcher()) {
        val controller = RecordingFakeController().apply {
            nextOutcome = TranscriptionOutcome.Failed
        }
        val (session, host, _) = createSession(controller = controller)

        session.onStartInputView(restarting = false)
        session.onConfirm()
        advanceUntilIdle()

        assertTrue(host.committedTexts.isEmpty())
        assertEquals(
            VoiceImeUiState.Message(VoiceImeMessageReason.TRANSCRIPTION_FAILED),
            session.uiState.value,
        )

        session.onBackToKeyboard()
        assertEquals(1, host.switchCalls)
    }

    @Test
    fun `silence auto-stop and interruption confirm only VOICE_IME recordings`() = runTest(StandardTestDispatcher()) {
        val controller = RecordingFakeController().apply {
            nextOutcome = TranscriptionOutcome.Text("Auto stopped")
        }
        val (session, host, _) = createSession(controller = controller)

        session.onStartInputView(restarting = false)
        // Foreign source events are ignored.
        session.onSilenceStop(DictationSource.KEYBOARD)
        session.onRecordingInterruption(DictationSource.APP)
        assertEquals(0, controller.confirmCalls)

        // VOICE_IME silence stop confirms, commits, and returns.
        session.onSilenceStop(DictationSource.VOICE_IME)
        advanceUntilIdle()
        assertEquals(1, controller.confirmCalls)
        assertEquals(listOf("Auto stopped"), host.committedTexts)
        assertEquals(1, host.switchCalls)
    }

    @Test
    fun `onFinishInputView cancels active recording and prevents late pending auto-start`() = runTest {
        // Case 1: dismissed before service binds -> binding must not start recording in background.
        val host1 = FakeVoiceImeHost()
        val controller1 = RecordingFakeController()
        val session1 = VoiceImeSessionController(host = host1, scope = this)
        session1.onStartInputView(restarting = false)
        session1.onFinishInputView()
        session1.onControllerBound(controller1)
        assertTrue(controller1.startedSources.isEmpty())

        // Case 2: dismissed while recording -> cancels capture so mic is released.
        val (session2, _, controller2) = createSession()
        session2.onStartInputView(restarting = false)
        session2.onFinishInputView()
        assertEquals(1, controller2!!.cancelCalls)
    }

    @Test
    fun `onDestroy cancels active recording`() = runTest {
        val (session, _, controller) = createSession()

        session.onStartInputView(restarting = false)
        session.onDestroy()

        assertEquals(1, controller!!.cancelCalls)
    }

    @Test
    fun `private editor forces EPHEMERAL retention`() = runTest(StandardTestDispatcher()) {
        val controller = RecordingFakeController()
        val (session, _, _) = createSession(controller = controller)
        session.onEditorPolicyUpdated(editorEligible = false, personalizedLearningAllowed = false)

        session.onStartInputView(restarting = false)
        session.onConfirm()
        advanceUntilIdle()

        assertEquals(listOf(TranscriptionRetention.EPHEMERAL), controller.confirmRetentions)
    }

    @Test
    fun `confirm does not commit or switch keyboards when focus moved to another editor during transcription`() = runTest(StandardTestDispatcher()) {
        val deferred = CompletableDeferred<TranscriptionOutcome>()
        val controller = RecordingFakeController().apply { pendingConfirm = deferred }
        val (session, host, _) = createSession(controller = controller)

        // Editor A starts and confirms dictation.
        session.onStartInput(restarting = false)
        session.onStartInputView(restarting = false)
        session.onConfirm()

        // User switches focus to Editor B while transcription is in flight.
        session.onFinishInputView()
        session.onFinishInput()
        session.onStartInput(restarting = false)
        session.onStartInputView(restarting = false)

        // Editor A's transcription finishes.
        deferred.complete(TranscriptionOutcome.Text("From editor A"))
        advanceUntilIdle()

        assertTrue(host.committedTexts.isEmpty())
        assertEquals(0, host.switchCalls)
        assertEquals(0, host.hideSelfCalls)
    }

    @Test
    fun `confirm still commits and switches back when same editor restarts during transcription`() = runTest(StandardTestDispatcher()) {
        val deferred = CompletableDeferred<TranscriptionOutcome>()
        val controller = RecordingFakeController().apply { pendingConfirm = deferred }
        val (session, host, _) = createSession(controller = controller)

        session.onStartInput(restarting = false)
        session.onStartInputView(restarting = false)
        session.onConfirm()

        // Same editor restarts (restarting = true) while transcribing.
        session.onStartInput(restarting = true)
        session.onStartInputView(restarting = true)

        deferred.complete(TranscriptionOutcome.Text("Same editor"))
        advanceUntilIdle()

        assertEquals(listOf("Same editor"), host.committedTexts)
        assertEquals(listOf("commit:Same editor", "switchToPrevious"), host.events)
    }
}
