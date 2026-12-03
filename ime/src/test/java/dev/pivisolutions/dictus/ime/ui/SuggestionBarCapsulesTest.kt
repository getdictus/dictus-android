package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.input.AutocorrectUndoOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The capsule suggestion bar of iOS 2.1 (#434, iOS #502), behind its debug switch. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h868dp-420dpi")
class SuggestionBarCapsulesTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun `the slot Space writes gets the neutral capsule, the undo chip the blue one`() {
        val pending = boldSlot(SuggestionPresentationMode.COMPLETION, undoOffer = null, keepsTypedWord = false)
        assertEquals(listOf(CapsuleKind.NONE, CapsuleKind.PENDING, CapsuleKind.NONE), capsuleKinds(pending, null))

        val offer = AutocorrectUndoOffer("bonjout", 1)
        val afterCorrection = boldSlot(SuggestionPresentationMode.PREDICTION, offer, keepsTypedWord = false)
        assertEquals(listOf(CapsuleKind.UNDO, CapsuleKind.NONE, CapsuleKind.NONE), capsuleKinds(afterCorrection, offer))
    }

    @Test
    fun `predictions and corrections Space does not apply get no capsule`() {
        val none = listOf(CapsuleKind.NONE, CapsuleKind.NONE, CapsuleKind.NONE)
        assertEquals(none, capsuleKinds(boldSlot(SuggestionPresentationMode.PREDICTION, null, false), null))
        assertEquals(none, capsuleKinds(boldSlot(SuggestionPresentationMode.COMPLETION, null, true), null))
    }

    @Test
    fun `a divider beside a capsule is hidden, the others are drawn`() {
        val pending = listOf(CapsuleKind.NONE, CapsuleKind.PENDING, CapsuleKind.NONE)
        assertFalse(capsuleDividerShown(pending, 1))
        assertFalse(capsuleDividerShown(pending, 2))
        val undo = listOf(CapsuleKind.UNDO, CapsuleKind.NONE, CapsuleKind.NONE)
        assertFalse(capsuleDividerShown(undo, 1))
        assertTrue(capsuleDividerShown(undo, 2))
    }

    @Test
    fun `a long word shrinks to 15 of 17 before it is cut`() {
        assertEquals(15f / 17f, suggestionTextScale(available = 50, fontScale = 1f, minScale = 15f / 17f) { (100 * it).toInt() }, 0.001f)
        assertEquals(0.95f, suggestionTextScale(available = 95, fontScale = 1f, minScale = 15f / 17f) { (100 * it).toInt() }, 0.001f)
    }

    @Test
    fun `switch on, the correction sits in a capsule and the dividers beside it keep their place`() {
        setBar(capsules = true, currentWord = "bonjout", suggestions = listOf("bonjour", "bonsoir"))

        composeRule.onNodeWithTag("suggestion_capsule_1", useUnmergedTree = true).assertIsDisplayed()
        val capsule = composeRule.onNodeWithTag("suggestion_capsule_1", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val first = composeRule.onNodeWithTag("suggestion_divider_1", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithTag("suggestion_divider_2", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(first.right, capsule.left, 1f)
        assertEquals(capsule.right, second.left, 1f)
    }

    @Test
    fun `switch on, the undo chip is a capsule that still restores the typed word`() {
        var undone = false
        setBar(
            capsules = true,
            suggestions = listOf("monsieur", "tout"),
            mode = SuggestionPresentationMode.PREDICTION,
            offer = AutocorrectUndoOffer("bonjout", 1),
            onUndo = { undone = true },
        )

        composeRule.onNodeWithTag("suggestion_undo_capsule", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Undo correction, restore “bonjout”")
            .assertHasClickAction()
            .performClick()
        assertTrue(undone)
    }

    @Test
    fun `switch on, a tap on a slot sends the same word as the classic bar`() {
        val picked = mutableListOf<String>()
        var typedKept = false
        setBar(
            capsules = true,
            currentWord = "bonjout",
            suggestions = listOf("bonjour", "bonsoir"),
            onPick = { picked += it },
            onCurrent = { typedKept = true },
        )

        composeRule.onNodeWithText("bonjour").performClick()
        composeRule.onNodeWithText("bonjout").performClick()
        assertEquals(listOf("bonjour"), picked)
        assertTrue(typedKept)
    }

    @Test
    fun `the typed word is quoted beside corrections only, as iOS displayText`() {
        val completion = SuggestionPresentationMode.COMPLETION
        assertTrue(typedWordQuoted(completion, null, keepsTypedWord = false, correctsTypedWord = true))
        assertTrue(typedWordQuoted(completion, null, keepsTypedWord = true, correctsTypedWord = false))
        assertFalse(typedWordQuoted(completion, null, keepsTypedWord = false, correctsTypedWord = false))
        assertFalse(typedWordQuoted(SuggestionPresentationMode.PREDICTION, null, false, correctsTypedWord = true))
        assertFalse(typedWordQuoted(completion, AutocorrectUndoOffer("bonjout", 1), false, correctsTypedWord = true))
        assertEquals(listOf("\u201Cbonjout\u201D", "bonjour", ""), quoteTypedWord(listOf("bonjout", "bonjour", "")))
        assertEquals(listOf("", "", ""), quoteTypedWord(listOf("", "", "")))
    }

    @Test
    fun `switch on, a correction row quotes the typed word and its tap keeps it unquoted`() {
        var typedKept = false
        val picked = mutableListOf<String>()
        setBar(
            capsules = true,
            currentWord = "bonjout",
            suggestions = listOf("bonjour", "bonsoir"),
            correctsTypedWord = true,
            onPick = { picked += it },
            onCurrent = { typedKept = true },
        )

        composeRule.onNodeWithText("\u201Cbonjout\u201D").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("bonjout").assertDoesNotExist()
        assertTrue(typedKept)
        assertEquals(emptyList<String>(), picked)
    }

    @Test
    fun `switch on, a kept word with candidates is quoted too`() {
        setBar(capsules = true, currentWord = "reserve", suggestions = listOf("réserve", "réservé"), keepsTypedWord = true)

        composeRule.onNodeWithText("\u201Creserve\u201D").assertIsDisplayed()
    }

    @Test
    fun `switch on, completions of a word Space keeps are not quoted`() {
        setBar(capsules = true, currentWord = "bonj", suggestions = listOf("bonjour", "bonne"))

        composeRule.onNodeWithText("bonj").assertIsDisplayed()
        composeRule.onNodeWithText("\u201Cbonj\u201D").assertDoesNotExist()
    }

    @Test
    fun `switch off, a correction row shows the typed word without quotes, as develop`() {
        setBar(capsules = false, currentWord = "bonjout", suggestions = listOf("bonjour", "bonsoir"), correctsTypedWord = true)

        composeRule.onNodeWithText("bonjout").assertIsDisplayed()
        composeRule.onNodeWithText("\u201Cbonjout\u201D").assertDoesNotExist()
    }

    @Test
    fun `switch off, the bar draws no capsule`() {
        setBar(capsules = false, currentWord = "bonjout", suggestions = listOf("bonjour", "bonsoir"))

        composeRule.onNodeWithText("bonjour").assertIsDisplayed()
        composeRule.onNodeWithTag("suggestion_capsule_1", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun setBar(
        capsules: Boolean,
        currentWord: String = "",
        suggestions: List<String>,
        mode: SuggestionPresentationMode = SuggestionPresentationMode.COMPLETION,
        offer: AutocorrectUndoOffer? = null,
        keepsTypedWord: Boolean = false,
        correctsTypedWord: Boolean = false,
        onUndo: () -> Unit = {},
        onPick: (String) -> Unit = {},
        onCurrent: () -> Unit = {},
    ) {
        composeRule.setContent {
            DictusTheme {
                CompositionLocalProvider(LocalSuggestionCapsules provides capsules) {
                    SuggestionBar(
                        currentWord = currentWord,
                        suggestions = suggestions,
                        onSuggestionSelected = { word, _ -> onPick(word) },
                        onCurrentWordSelected = onCurrent,
                        mode = mode,
                        undoOffer = offer,
                        onUndoAutocorrect = onUndo,
                        keepsTypedWord = keepsTypedWord,
                        correctsTypedWord = correctsTypedWord,
                    )
                }
            }
        }
    }
}
