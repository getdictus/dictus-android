package dev.pivisolutions.dictus.ime.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The English revision of the word before at Space (#437, iOS #1114): `well see` → `we'll see`,
 * written in one verified replacement, undone as one, never learned.
 */
class AutocorrectContextRevisionTest {
    private val learned = mutableListOf<String>()
    private val coordinator = AutocorrectInputCoordinator(learned::add)
    private val anchors = mutableListOf<String?>()
    private var requestId = 0L

    /** Revises `Well see` when the anchor is `Well `, as the rule would; records the anchors it saw. */
    private fun revising(editor: DocumentEditor) {
        coordinator.revisionAnchorAfterSpace = { editor.text }
        coordinator.contextRevision = { word, anchor ->
            anchors += anchor
            ("Well $word" to "We'll $word").takeIf { word == "see" && anchor == "Well " && editor.text.endsWith("Well see") }
        }
    }

    /** Types [word] after what [editor] holds and presses Space, the engine keeping it. */
    private fun typeAndSpace(editor: DocumentEditor, word: String): AutocorrectSpaceResult {
        editor.text += word
        coordinator.suggestionRequested(++requestId, word)
        coordinator.suggestionPublished(
            AutocorrectSuggestionSnapshot(requestId, word, isKnownWord = true, knownInputDominance = false,
                primaryCorrection = null, isLearnedWord = false),
        )
        return coordinator.onSpace(editor) { editor.text += " " }
    }

    @Test
    fun `the kept word revises the one before with the anchor the last space left`() {
        val editor = DocumentEditor("")
        coordinator.startSession()
        revising(editor)

        assertEquals(AutocorrectSpaceResult.PLAIN_SPACE, typeAndSpace(editor, "Well"))
        assertEquals(AutocorrectSpaceResult.CORRECTED, typeAndSpace(editor, "see"))

        assertEquals("We'll see ", editor.text)
        assertEquals(listOf(null, "Well "), anchors)
        assertEquals("Well see", coordinator.undoOffer?.original)
    }

    @Test
    fun `the undo chip puts both words back and learns neither`() {
        val editor = DocumentEditor("")
        coordinator.startSession()
        revising(editor)
        typeAndSpace(editor, "Well")
        typeAndSpace(editor, "see")

        assertEquals(AutocorrectUndoResult.RESTORED, coordinator.onUndoTapped(editor))
        assertEquals("Well see ", editor.text)
        assertTrue(learned.isEmpty())
    }

    @Test
    fun `another input between the two words drops the anchor`() {
        val editor = DocumentEditor("")
        coordinator.startSession()
        revising(editor)
        typeAndSpace(editor, "Well")
        coordinator.onOtherInput()

        assertEquals(AutocorrectSpaceResult.PLAIN_SPACE, typeAndSpace(editor, "see"))
        assertEquals("Well see ", editor.text)
        assertEquals(listOf(null, null), anchors)
    }

    @Test
    fun `a word Space corrects is never a reason to revise the one before`() {
        val editor = DocumentEditor("Well ")
        coordinator.startSession()
        revising(editor)
        editor.text += "sse"
        coordinator.suggestionRequested(1L, "sse")
        coordinator.suggestionPublished(AutocorrectSuggestionSnapshot(1L, "sse", false, false, "see", false))

        assertEquals(AutocorrectSpaceResult.CORRECTED, coordinator.onSpace(editor) { editor.text += " " })
        assertEquals("Well see ", editor.text)
        assertTrue(anchors.isEmpty())
    }

    @Test
    fun `without the rule the anchor is never read and nothing is revised`() {
        val editor = DocumentEditor("")
        coordinator.startSession()
        typeAndSpace(editor, "Well")
        assertEquals(AutocorrectSpaceResult.PLAIN_SPACE, typeAndSpace(editor, "see"))
        assertEquals("Well see ", editor.text)
        assertNull(coordinator.undoOffer)
    }

    @Test
    fun `the editor refusing the two words leaves a plain space`() {
        val editor = DocumentEditor("", refuses = true)
        coordinator.startSession()
        revising(editor)
        typeAndSpace(editor, "Well")

        assertEquals(AutocorrectSpaceResult.PLAIN_SPACE, typeAndSpace(editor, "see"))
        assertEquals("Well see ", editor.text)
        assertNull(coordinator.undoOffer)
    }

    /** A whole-document editor whose caret is always at the end of [text]. */
    private class DocumentEditor(var text: String, private val refuses: Boolean = false) : AutocorrectEditor {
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
            if (refuses) return AutocorrectReplacementOutcome.FailedUnchanged
            if (snapshot() != request.expectedSnapshot) return AutocorrectReplacementOutcome.RejectedUnchanged
            text = text.replaceRange(request.absoluteStart, request.absoluteEnd, request.replacement)
            return AutocorrectReplacementOutcome.Applied
        }
    }
}
