package dev.pivisolutions.dictus.ime.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bilingual repair across the space (#433, iOS #1020 `contractionAcrossSpace`): `its raining`
 * → `it's raining`, written before the word is decided, in one verified replacement, undone as
 * one, never learned.
 */
class AutocorrectAcrossSpaceTest {
    private val learned = mutableListOf<String>()
    private val coordinator = AutocorrectInputCoordinator(learned::add).apply {
        repairAcrossSpace = { word -> ("its $word" to "it's $word").takeIf { word == "raining" } }
    }
    private var requestId = 0L

    /** Types [word] after what [editor] holds and presses Space, the engine proposing [correction]. */
    private fun typeAndSpace(editor: DocumentEditor, word: String, correction: String? = null): AutocorrectSpaceResult {
        editor.text += word
        coordinator.suggestionRequested(++requestId, word)
        coordinator.suggestionPublished(
            AutocorrectSuggestionSnapshot(requestId, word, isKnownWord = correction == null, knownInputDominance = false,
                primaryCorrection = correction, isLearnedWord = false),
        )
        return coordinator.onSpace(editor) { editor.text += " " }
    }

    @Test
    fun `the word that shows the contraction writes both words`() {
        val editor = DocumentEditor("")
        coordinator.startSession()
        assertEquals(AutocorrectSpaceResult.PLAIN_SPACE, typeAndSpace(editor, "its"))
        assertFalse(coordinator.lastSpaceRepairedAcrossSpace)
        assertEquals(AutocorrectSpaceResult.CORRECTED, typeAndSpace(editor, "raining"))
        assertEquals("it's raining ", editor.text)
        assertTrue(coordinator.lastSpaceRepairedAcrossSpace)
        assertEquals("its raining", coordinator.undoOffer?.original)
    }

    /** iOS repairs before deciding the word: the word's own correction is not written then. */
    @Test
    fun `the repair comes before the word's own correction`() {
        val editor = DocumentEditor("its ")
        coordinator.startSession()
        assertEquals(AutocorrectSpaceResult.CORRECTED, typeAndSpace(editor, "raining", correction = "training"))
        assertEquals("it's raining ", editor.text)
    }

    @Test
    fun `the undo chip puts both words back and learns neither`() {
        val editor = DocumentEditor("its ")
        coordinator.startSession()
        typeAndSpace(editor, "raining")
        assertEquals(AutocorrectUndoResult.RESTORED, coordinator.onUndoTapped(editor))
        assertEquals("its raining ", editor.text)
        assertTrue(learned.isEmpty())
    }

    @Test
    fun `no repair leaves the word to the usual decision`() {
        val editor = DocumentEditor("its ")
        coordinator.startSession()
        assertEquals(AutocorrectSpaceResult.CORRECTED, typeAndSpace(editor, "tial", correction = "tail"))
        assertEquals("its tail ", editor.text)
        assertFalse(coordinator.lastSpaceRepairedAcrossSpace)
    }

    /** A whole-document editor whose caret is always at the end of [text]. */
    private class DocumentEditor(var text: String) : AutocorrectEditor {
        override fun snapshot() = AutocorrectEditorSnapshot(
            text = text,
            startOffset = 0,
            selectionStart = text.length,
            selectionEnd = text.length,
            textStartsAtDocumentStart = true,
            textEndsAtDocumentEnd = true,
        )

        override fun beginBatchEdit() = true
        override fun endBatchEdit() = true

        override fun attemptVerifiedReplacement(request: AutocorrectReplacement): AutocorrectReplacementOutcome {
            if (snapshot() != request.expectedSnapshot) return AutocorrectReplacementOutcome.RejectedUnchanged
            text = text.replaceRange(request.absoluteStart, request.absoluteEnd, request.replacement)
            return AutocorrectReplacementOutcome.Applied
        }
    }
}
