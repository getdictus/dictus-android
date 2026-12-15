package dev.pivisolutions.dictus.feedback

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * « Envoyer un retour » keeps the focused field across a rotation, a fold or an unfold (#527).
 * [StateRestorationTester] rebuilds the screen from its saved state, as the activity's
 * recreation does; the view model survives it, as the activity-scoped one does.
 */
@RunWith(RobolectricTestRunner::class)
class FeedbackScreenFocusTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private var sawLog = false

    private fun setScreen(): StateRestorationTester {
        val viewModel = FeedbackViewModel(
            context = ApplicationProvider.getApplicationContext(),
            dataStore = PreferenceDataStoreFactory.create(produceFile = { folder.newFile("feedback.preferences_pb") }),
        )
        val tester = StateRestorationTester(composeTestRule)
        tester.setContent {
            DictusTheme {
                FeedbackScreen(viewModel = viewModel, onBack = {}, onSeeLog = { sawLog = true })
            }
        }
        return tester
    }

    private fun focus(tag: String) {
        composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        composeTestRule.onNodeWithTag(tag).assertIsFocused()
    }

    @Test
    fun `the name field keeps the focus and its text when the screen is rebuilt`() {
        val tester = setScreen()
        focus("feedback.name")
        composeTestRule.onNodeWithTag("feedback.name").performTextInput("Bonj")

        tester.emulateSavedInstanceStateRestore()

        composeTestRule.onNodeWithTag("feedback.name").assertIsFocused()
        composeTestRule.onNode(hasTestTag("feedback.name") and hasText("Bonj")).assertExists()
    }

    @Test
    fun `the focus comes back to the field that had it`() {
        val tester = setScreen()
        focus("feedback.name")
        focus("feedback.message")

        tester.emulateSavedInstanceStateRestore()

        composeTestRule.onNodeWithTag("feedback.message").assertIsFocused()
        composeTestRule.onNodeWithTag("feedback.name").assertIsNotFocused()
    }

    @Test
    fun `no field takes the focus when none had it`() {
        val tester = setScreen()

        tester.emulateSavedInstanceStateRestore()

        for (tag in listOf("feedback.name", "feedback.email", "feedback.message")) {
            composeTestRule.onNodeWithTag(tag).assertIsNotFocused()
        }
    }

    @Test
    fun `opening the log preview forgets the focused field`() {
        val tester = setScreen()
        focus("feedback.email")
        composeTestRule.onNodeWithTag("feedback.attachLog").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithTag("feedback.seeLog").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.runOnIdle { check(sawLog) }

        // Back from the preview, the screen is composed again from its saved state.
        tester.emulateSavedInstanceStateRestore()

        composeTestRule.onNodeWithTag("feedback.email").assertIsNotFocused()
    }
}
