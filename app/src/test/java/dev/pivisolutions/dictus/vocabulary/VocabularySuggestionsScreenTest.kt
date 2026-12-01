package dev.pivisolutions.dictus.vocabulary

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.core.vocabulary.VocabularySuggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** « Suggestions from History » (#211): two sections, one numbering, Add and Ignore. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class VocabularySuggestionsScreenTest {

    @get:Rule val composeRule = createComposeRule()

    private val hermes = VocabularySuggestion("learned:hermes", "Hermes", listOf("airmes", "her mes"), 3, 2, 10L, false)
    private val zorgblat = VocabularySuggestion("zorgblat", null, listOf("zorgblat", "zorgblatt"), 4, 3, 5L, false)

    private val added = mutableListOf<VocabularySuggestion>()
    private val ignored = mutableListOf<VocabularySuggestion>()

    private fun show(suggestions: List<VocabularySuggestion>?) {
        composeRule.setContent {
            DictusTheme {
                VocabularySuggestionsScreen(suggestions, onBack = {}, onAdd = { added += it }, onIgnore = { ignored += it })
            }
        }
    }

    @Test
    fun `a spinner until the first run`() {
        show(null)
        composeRule.onNodeWithTag("vocabulary_suggestions_loading").assertIsDisplayed()
    }

    @Test
    fun `a sentence when there is nothing to suggest`() {
        show(emptyList())
        composeRule.onNodeWithText("No suggestions for now", substring = true).assertIsDisplayed()
    }

    @Test
    fun `learned words come first, unknown words after, numbered across both`() {
        show(listOf(hermes, zorgblat))
        val learnedHeader = composeRule.onNodeWithText("Words you typed that Dictus writes differently").assertIsDisplayed()
        composeRule.onNode(hasTestTag("vocabulary_suggestion_1") and hasAnyDescendant(hasText("Hermes"))).assertExists()
        composeRule.onNodeWithText("Written as: airmes, her mes").assertExists()
        val unknownHeader = composeRule.onNodeWithText("Not in the dictionary, seen in several dictations").assertExists()
        composeRule.onNode(hasTestTag("vocabulary_suggestion_2") and hasAnyDescendant(hasText("zorgblat"))).assertExists()
        composeRule.onNodeWithText("Also written: zorgblatt").assertExists()
        composeRule.onNodeWithText("In 3 dictations").assertExists()
        assertTrue(learnedHeader.getBoundsInRoot().top < unknownHeader.getBoundsInRoot().top)
    }

    @Test
    fun `Add and Ignore act on their own row`() {
        show(listOf(hermes, zorgblat))
        composeRule.onNodeWithTag("vocabulary_suggestion_1_add").performClick()
        composeRule.onNodeWithTag("vocabulary_suggestion_2_ignore").performScrollTo().performClick()
        assertEquals(listOf(hermes), added)
        assertEquals(listOf(zorgblat), ignored)
    }
}
