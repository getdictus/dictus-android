package dev.pivisolutions.dictus.ime.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.voice.VoiceImeMessageReason
import dev.pivisolutions.dictus.ime.voice.VoiceImeUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class VoiceImeOverlayTest {
    @get:Rule val composeRule = createComposeRule()

    private var cancels = 0
    private var confirms = 0
    private var backs = 0
    private var retries = 0
    private var openMic = 0
    private var openModels = 0

    private fun render(state: VoiceImeUiState) {
        composeRule.setContent {
            DictusTheme {
                VoiceImeOverlay(
                    uiState = state,
                    onCancel = { cancels++ },
                    onConfirm = { confirms++ },
                    onBackToKeyboard = { backs++ },
                    onRetry = { retries++ },
                    onOpenDictusForMic = { openMic++ },
                    onOpenDictusForModels = { openModels++ },
                )
            }
        }
    }

    @Test
    fun `recording state reuses RecordingScreen controls with no letter keys`() {
        render(VoiceImeUiState.Recording(elapsedMs = 2_000L, energy = listOf(0.4f)))

        composeRule.onNodeWithText("a").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Cancel dictation").performClick()
        composeRule.onNodeWithContentDescription("Finish dictation").performClick()
        composeRule.onNodeWithContentDescription("Switch keyboard").performClick()

        composeRule.runOnIdle {
            assertEquals(1, cancels)
            assertEquals(1, confirms)
            assertEquals(1, backs)
        }
    }

    @Test
    fun `microphone missing shows setup notice, Open Dictus, and Back to keyboard`() {
        render(VoiceImeUiState.Message(VoiceImeMessageReason.MICROPHONE_MISSING))

        composeRule.onNodeWithText("Microphone access required").assertExists()
        composeRule.onNodeWithText("Open Dictus").performClick()
        composeRule.onNodeWithText("Back to keyboard").performClick()

        composeRule.runOnIdle {
            assertEquals(1, openMic)
            assertEquals(1, backs)
        }
    }

    @Test
    fun `model missing shows setup message, Open Dictus, and Back to keyboard`() {
        render(VoiceImeUiState.Message(VoiceImeMessageReason.MODEL_MISSING))

        composeRule.onNodeWithText("No voice model yet").assertExists()
        composeRule.onNodeWithText("Open Dictus").performClick()
        composeRule.onNodeWithText("Back to keyboard").performClick()

        composeRule.runOnIdle {
            assertEquals(1, openModels)
            assertEquals(1, backs)
        }
    }

    @Test
    fun `no words detected offers Retry and Back to keyboard`() {
        render(VoiceImeUiState.Message(VoiceImeMessageReason.NO_WORDS_DETECTED))

        composeRule.onNodeWithText("No words detected").assertExists()
        composeRule.onNodeWithText("Retry").performClick()
        composeRule.onNodeWithText("Back to keyboard").performClick()

        composeRule.runOnIdle {
            assertEquals(1, retries)
            assertEquals(1, backs)
        }
    }

    @Config(qualifiers = "fr")
    @Test
    fun `French locale shows localized failure message and Retour au clavier`() {
        render(VoiceImeUiState.Message(VoiceImeMessageReason.TRANSCRIPTION_FAILED))

        composeRule.onNodeWithText("La dictée a échoué.").assertExists()
        composeRule.onNodeWithText("Réessayer").performClick()
        composeRule.onNodeWithText("Retour au clavier").performClick()

        composeRule.runOnIdle {
            assertEquals(1, retries)
            assertEquals(1, backs)
        }
    }
}
