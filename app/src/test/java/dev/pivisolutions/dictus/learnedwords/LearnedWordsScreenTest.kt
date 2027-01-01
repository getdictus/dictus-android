package dev.pivisolutions.dictus.learnedwords

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.premium.ProStatus
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.suggestion.LearnedWordReview.Entry
import dev.pivisolutions.dictus.model.ModelManager
import dev.pivisolutions.dictus.ui.settings.FakeDataStore
import dev.pivisolutions.dictus.ui.settings.SettingsScreen
import dev.pivisolutions.dictus.ui.settings.SettingsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The « Mots appris » screen (#564): its three states and its three ways to delete a word. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "fr")
class LearnedWordsScreenTest {

    @get:Rule val composeRule = createComposeRule()

    private var entries by mutableStateOf<List<Entry>?>(null)
    private val deleted = mutableListOf<String>()

    private fun show(vararg shown: Entry) {
        entries = shown.toList()
        open()
    }

    private fun open() = composeRule.setContent {
        DictusTheme {
            LearnedWordsScreen(
                entries = entries,
                onBack = {},
                onDelete = { word ->
                    deleted += word
                    entries = entries?.filterNot { it.word == word }
                },
            )
        }
    }

    private fun assertOnlyMaecheDeleted() {
        composeRule.waitForIdle()
        assertEquals(listOf("maeche"), deleted)
        composeRule.onNodeWithText("maeche").assertDoesNotExist()
        composeRule.onNodeWithText("grokbot").assertIsDisplayed()
    }

    @Test
    fun `a spinner shows before the list, never the empty state`() {
        open()
        composeRule.onNodeWithTag("learned_words_loading").assertIsDisplayed()
        composeRule.onNodeWithText("Aucun mot appris").assertDoesNotExist()
        composeRule.onNodeWithText("Modifier").assertDoesNotExist()

        entries = emptyList()
        composeRule.onNodeWithText("Aucun mot appris").assertIsDisplayed()
        composeRule.onNodeWithText("Modifier").assertDoesNotExist()
    }

    @Test
    fun `the doubtful words have their section, their near word and the note`() {
        show(Entry("maeche", "marche"), Entry("grokbot", null))
        composeRule.onNodeWithText("À vérifier").assertIsDisplayed()
        composeRule.onNodeWithText("Proche de «\u00a0marche\u00a0»", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Chacun de ces mots", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Autres mots").assertIsDisplayed()
    }

    @Test
    fun `without a doubt there is no section title`() {
        show(Entry("grokbot", null))
        composeRule.onNodeWithText("grokbot").assertIsDisplayed()
        composeRule.onNodeWithText("À vérifier").assertDoesNotExist()
        composeRule.onNodeWithText("Autres mots").assertDoesNotExist()
    }

    @Test
    fun `a swipe to the left deletes the word`() {
        show(Entry("maeche", "marche"), Entry("grokbot", null))
        composeRule.onNodeWithTag("learned_words_row_maeche").performTouchInput { swipeLeft() }
        assertOnlyMaecheDeleted()
    }

    @Test
    fun `« Modifier » shows a delete button on each row`() {
        show(Entry("maeche", "marche"), Entry("grokbot", null))
        composeRule.onNodeWithContentDescription("Supprimer «\u00a0maeche\u00a0»").assertDoesNotExist()
        composeRule.onNodeWithText("Modifier").performClick()
        composeRule.onNodeWithContentDescription("Supprimer «\u00a0grokbot\u00a0»").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Supprimer «\u00a0maeche\u00a0»").performClick()
        assertOnlyMaecheDeleted()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.onNodeWithText("Modifier").assertIsDisplayed()
    }

    @Test
    fun `TalkBack has a delete action on the row`() {
        show(Entry("maeche", "marche"), Entry("grokbot", null))
        val actions = composeRule.onNodeWithTag("learned_words_row_maeche").fetchSemanticsNode()
            .config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Supprimer"), actions.map { it.label })
        composeRule.runOnUiThread { assertTrue(actions.single().action()) }
        assertOnlyMaecheDeleted()
    }

    @Test
    fun `Settings opens it from the row above the reset`() {
        var opened = 0
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = FakeDataStore()
        val viewModel = SettingsViewModel(store, ModelManager(context), ProStatus(store, debugBuild = true))
        composeRule.setContent {
            DictusTheme { SettingsScreen(viewModel = viewModel, onNavigateToLearnedWords = { opened++ }) }
        }
        composeRule.onNodeWithText("Voir les mots appris").performScrollTo().performClick()
        assertEquals(1, opened)
        composeRule.onNodeWithText("Réinitialiser les mots appris").assertExists()
    }
}
