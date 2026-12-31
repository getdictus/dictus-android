package dev.pivisolutions.dictus.home

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.core.DataStore
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.premium.ProFeature
import dev.pivisolutions.dictus.core.premium.ProFeatureSwitches
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioFormat
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteFailure
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteState
import dev.pivisolutions.dictus.voicenotes.VoiceNoteChunk
import dev.pivisolutions.dictus.voicenotes.VoiceNoteEngine
import dev.pivisolutions.dictus.voicenotes.VoiceNoteProcessor
import dev.pivisolutions.dictus.voicenotes.VoiceNoteProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home's card of the voice notes that failed (#598), on the real queue and the real Pro switches. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class FailedVoiceNotesCardTest {
    @get:Rule val composeRule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val queue by lazy { VoiceNoteQueueStore(folder.root) }
    private var transcribing = false
    private var runsStarted = 0

    private fun failedNote(durationSeconds: Int? = 65): VoiceNote {
        val incoming = queue.incomingFile().apply { writeText("ogg") }
        val note = queue.admit(
            listOf(incoming to VoiceNote(receivedAt = System.currentTimeMillis(), audioFileName = null, format = SharedAudioFormat.OGG, durationSeconds = durationSeconds)),
        ).single()
        queue.mutate { it.fail(note.id, VoiceNoteFailure.TRANSCRIPTION_FAILED) }
        return note
    }

    private fun show(vararg preferences: Preferences.Pair<*>) {
        val switches = ProFeatureSwitches(FakeDataStore(mutablePreferencesOf(*preferences)), debugBuild = true)
        val processor = VoiceNoteProcessor(
            queue,
            engine = object : VoiceNoteEngine {
                override suspend fun awaitNoDictation() = Unit
                override suspend fun transcribeChunk(samples: FloatArray): VoiceNoteChunk? = null
            },
            // The note stays waiting: what the button did is read from the queue.
            mayTranscribe = { transcribing = true; false },
            decode = { FloatArray(0) },
            saveToHistory = { _, _, _, _ -> null },
            keyboard = KeyboardVoiceNoteStore(folder.newFolder()),
            progress = object : VoiceNoteProgress { override fun show() = Unit; override fun hide() = Unit },
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        val viewModel = FailedVoiceNotesViewModel(
            queue, processor, switches.isAvailable(ProFeature.VOICE_NOTES), startRun = { runsStarted++ }, io = Dispatchers.Unconfined,
        )
        composeRule.setContent { DictusTheme { FailedVoiceNotesCard(viewModel) } }
        composeRule.waitForIdle()
    }

    private val pro = PreferenceKeys.PRO_PAID to true

    @Test
    fun `nothing is drawn without a failed note`() {
        show(pro)
        composeRule.onNodeWithTag("home_failed_voice_notes").assertDoesNotExist()
    }

    @Test
    fun `a failed note shows its length, and Try again puts it back to waiting`() {
        val note = failedNote()
        show(pro)
        composeRule.onNodeWithText("Voice note not transcribed").assertExists()
        composeRule.onNodeWithText("1m 05s", substring = true).assertExists()
        composeRule.onNodeWithText("Kept on this device for 7 days, then deleted. If it fails again, try another model.").assertExists()

        composeRule.onNodeWithText("Try again").performClick()
        composeRule.waitForIdle()

        assertEquals(VoiceNoteState.Waiting, queue.queue.value.note(note.id)!!.state)
        assertEquals("the run was not asked for", true, transcribing)
        assertEquals("nothing keeps the process alive", 1, runsStarted)
        composeRule.onNodeWithTag("home_failed_voice_notes").assertDoesNotExist()
    }

    @Test
    fun `Delete asks first, Cancel keeps the note, Delete takes it and its audio`() {
        val note = failedNote(durationSeconds = null)
        val audio = queue.audioFile(queue.queue.value.note(note.id)!!)!!
        show(pro)

        composeRule.onNodeWithContentDescription("Delete").performClick()
        composeRule.onNodeWithText("Delete this recording?").assertExists()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(true, audio.exists())

        composeRule.onNodeWithContentDescription("Delete").performClick()
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.waitForIdle()
        assertNull(queue.queue.value.note(note.id))
        assertEquals(false, audio.exists())
        composeRule.onNodeWithTag("home_failed_voice_notes").assertDoesNotExist()
    }

    @Test
    fun `without Pro the note can only be deleted`() {
        failedNote()
        show()
        assertOnlyDelete()
    }

    @Test
    fun `with the voice notes switched off the note can only be deleted`() {
        failedNote()
        show(pro, PreferenceKeys.PRO_VOICE_NOTES_ENABLED to false)
        assertOnlyDelete()
    }

    private fun assertOnlyDelete() {
        composeRule.onNodeWithText("Voice note not transcribed").assertExists()
        composeRule.onAllNodesWithText("Try again").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Delete").assertExists()
    }

    private class FakeDataStore(preferences: Preferences) : DataStore<Preferences> {
        private val state = MutableStateFlow(preferences)
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }
}
