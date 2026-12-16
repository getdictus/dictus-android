package dev.pivisolutions.dictus.navigation

import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The History entry hands the keyboard's note to its screen once (#428). [StateRestorationTester]
 * rebuilds the entry from its saved state, as a rotation recreating the activity does.
 */
@RunWith(RobolectricTestRunner::class)
class VoiceNoteRequestDeliveryTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `a rotation after the note was opened does not open it again`() {
        val opened = mutableListOf<String>()
        val tester = StateRestorationTester(composeTestRule)
        val request = VoiceNoteLaunchRequest("note-a")
        tester.setContent { DeliverVoiceNoteRequest(request) { opened += it } }
        composeTestRule.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        composeTestRule.waitForIdle()

        assertEquals(listOf("note-a"), opened)
    }

    @Test
    fun `no request opens nothing`() {
        val opened = mutableListOf<String>()
        composeTestRule.setContent { DeliverVoiceNoteRequest(VoiceNoteLaunchRequest(null)) { opened += it } }
        composeTestRule.waitForIdle()

        assertEquals(emptyList<String>(), opened)
    }
}
