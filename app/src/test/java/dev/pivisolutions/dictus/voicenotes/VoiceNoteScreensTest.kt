package dev.pivisolutions.dictus.voicenotes

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import dev.pivisolutions.dictus.history.TranscriptionSource
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The voice note's result card (#429) and the voice notes switch screen that replaced « Messages vocaux » (#428). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class VoiceNoteScreensTest {

    @get:Rule val composeRule = createComposeRule()

    @Test
    fun `a voice note opened from the history shows its text, its rounded length, and Copy puts it on the clipboard`() {
        val entry = TranscriptionHistoryEntry(
            id = 4, text = "On se retrouve à midi.", requestedLanguage = "fr", durationMillis = 2_890, modelKey = "tiny",
            provider = "WHISPER", createdAtEpochMillis = 1_700_000_000_000, source = TranscriptionSource.SHARED_FILE,
        )
        composeRule.setContent { DictusTheme { VoiceNoteResultScreen(entry, onBack = {}) } }
        composeRule.onNodeWithText("On se retrouve à midi.").assertIsDisplayed()
        composeRule.onNodeWithText("· 3s", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("voice_note_copy").performClick()
        val clipboard = ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)
        assertEquals("On se retrouve à midi.", clipboard.primaryClip!!.getItemAt(0).text.toString())
    }

    @Test
    fun `the switch screen says where a note goes, or that the feature is off, and flips the switch`() {
        val flips = mutableListOf<Boolean>()
        composeRule.setContent { DictusTheme { VoiceNoteSettingsScreen(switchOn = true, onSwitch = { flips += it }, onBack = {}) } }
        composeRule.onNodeWithText("its text appears in the Dictus keyboard", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("voice_notes_switch").performClick()
        assertEquals(listOf(false), flips)
    }

    @Test
    fun `in a window too short for it, the caption can be scrolled to`() {
        composeRule.setContent {
            DictusTheme {
                Box(Modifier.height(120.dp)) { VoiceNoteSettingsScreen(switchOn = true, onSwitch = {}, onBack = {}) }
            }
        }
        composeRule.onNodeWithText("its text appears in the Dictus keyboard", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }
}
