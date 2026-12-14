package dev.pivisolutions.dictus.recording

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.service.DictationController
import dev.pivisolutions.dictus.core.service.DictationSource
import dev.pivisolutions.dictus.core.service.DictationState
import dev.pivisolutions.dictus.core.service.SttEngineState
import dev.pivisolutions.dictus.core.service.TranscriptionOutcome
import dev.pivisolutions.dictus.core.service.TranscriptionRetention
import dev.pivisolutions.dictus.core.theme.DictusTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Silence auto-stop on the app's recording screen (#485). */
@RunWith(RobolectricTestRunner::class)
class RecordingScreenSilenceStopTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `a silence stop queued with a Stop tap confirms the take once`() {
        val controller = FakeDictationController()
        composeTestRule.setContent {
            DictusTheme {
                RecordingScreen(dictationController = controller, dataStore = FakeDataStore(), onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(DictationState.Recording(DictationSource.APP), controller.state.value)
        val stopCd = ApplicationProvider.getApplicationContext<Context>().getString(R.string.recording_stop_cd)
        val stopTap = composeTestRule.onNodeWithContentDescription(stopCd)
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action!!

        // The silence stop and the tap reach the screen in the same turn of the main loop, before either
        // confirmation has run (CodeRabbit on #538).
        composeTestRule.runOnUiThread {
            controller.silence.tryEmit(DictationSource.APP)
            stopTap()
        }
        composeTestRule.waitForIdle()

        assertEquals(1, controller.confirmCount)
        controller.transcription.complete(TranscriptionOutcome.Text("Bonjour."))
        composeTestRule.waitForIdle()
    }

    private class FakeDictationController : DictationController {
        private val mutableState = MutableStateFlow<DictationState>(DictationState.Idle)
        override val state: StateFlow<DictationState> = mutableState
        override val engineState: StateFlow<SttEngineState> = MutableStateFlow(SttEngineState.Ready("tiny"))

        val silence = MutableSharedFlow<DictationSource>(extraBufferCapacity = 1)
        override val silenceStops: Flow<DictationSource> = silence

        val transcription = CompletableDeferred<TranscriptionOutcome>()
        var confirmCount = 0
            private set

        override fun prewarmEngine() = Unit

        override fun startRecording(source: DictationSource): Boolean {
            mutableState.value = DictationState.Recording(source)
            return true
        }

        override fun stopRecording(): FloatArray = FloatArray(0)

        override fun cancelRecording() {
            mutableState.value = DictationState.Idle
        }

        // As the service: Transcribing from the stop, the outcome once the transcription ends.
        override suspend fun confirmAndTranscribe(retention: TranscriptionRetention): TranscriptionOutcome {
            confirmCount++
            mutableState.value = DictationState.Transcribing
            val outcome = transcription.await()
            mutableState.value = DictationState.Idle
            return outcome
        }
    }

    private class FakeDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }
}
