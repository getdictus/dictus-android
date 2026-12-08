package dev.pivisolutions.dictus.ime.input

import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import dev.pivisolutions.dictus.ime.model.FrenchAdaptiveKey
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The accent key turns `bie` into `bié` and Space then corrects it like a typed word (#463, found
 * on the emulator): no lookup ran for `bié`, so Space wrote it unchanged.
 *
 * Each key runs in the order DictusImeService uses: the accent through [afterFrenchAdaptiveText],
 * Space through autocorrect with a plain space as its fallback. The lookup stands in for the
 * engine, which offers `blé` for `bié` (seen on the emulator).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FrenchAdaptiveSuggestionRefreshTest {

    @Test
    fun `bie then the accent key then Space corrects bié`() {
        val keyboard = Keyboard("J'aime bie", corrections = mapOf("bie" to "bien", "bié" to "blé"))

        keyboard.accentKey()
        assertEquals("J'aime bié", keyboard.text)

        keyboard.space()
        assertEquals("J'aime blé ", keyboard.text)
        assertEquals(listOf("bie", "bié"), keyboard.lookups)
    }

    @Test
    fun `the apostrophe leaves the lookup to the selection update`() {
        val keyboard = Keyboard("qu", corrections = emptyMap())

        keyboard.accentKey()

        assertEquals("qu'", keyboard.text)
        assertEquals(listOf("qu"), keyboard.lookups)
    }

    @Test
    fun `a refused accent looks nothing up`() {
        val keyboard = Keyboard("bie", corrections = emptyMap())

        keyboard.accentKey(selectionCollapsed = false)

        assertEquals("bie", keyboard.text)
        assertEquals(listOf("bie"), keyboard.lookups)
    }

    /** A field with the caret at the end, the word before it already looked up. */
    private class Keyboard(initialText: String, private val corrections: Map<String, String>) {
        var text = initialText
            private set
        val lookups = mutableListOf<String>()
        private val autocorrect = AutocorrectInputCoordinator {}
        private var composingStart = -1

        init {
            autocorrect.startSession()
            lookUpWordBeforeCursor()
        }

        fun accentKey(selectionCollapsed: Boolean = true) {
            val state = readFrenchAdaptiveKeyState(connection, selectionCollapsed)
            val applied = applyFrenchAdaptiveKey(connection, state, selectionCollapsed)
            afterFrenchAdaptiveText(
                applied,
                state,
                state.label,
                autocorrect,
                spatialTyped = { _, _ -> },
                refreshSuggestions = ::lookUpWordBeforeCursor,
            )
        }

        fun space() {
            autocorrect.onSpace(InputConnectionAutocorrectEditor(connection)) {
                connection.commitText(" ", 1)
            }
        }

        /** What DictusImeService.refreshSuggestionsFromEditor asks, answered at once. */
        private fun lookUpWordBeforeCursor() {
            val word = text.split(" ").last()
            lookups += word
            val requestId = lookups.size.toLong()
            autocorrect.suggestionRequested(requestId, word)
            autocorrect.suggestionPublished(
                AutocorrectSuggestionSnapshot(
                    requestId = requestId,
                    input = word,
                    isKnownWord = false,
                    knownInputDominance = false,
                    primaryCorrection = corrections[word],
                    isLearnedWord = false,
                ),
            )
        }

        val connection: InputConnection = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java),
        ) { _, method, args ->
            when (method.name) {
                "beginBatchEdit", "endBatchEdit" -> true
                "getExtractedText" -> ExtractedText().apply {
                    text = this@Keyboard.text
                    startOffset = 0
                    partialStartOffset = -1
                    partialEndOffset = -1
                    selectionStart = this@Keyboard.text.length
                    selectionEnd = selectionStart
                }
                "getTextBeforeCursor" -> text.takeLast(args!![0] as Int)
                "getTextAfterCursor", "getSelectedText" -> ""
                "setComposingRegion" -> {
                    composingStart = args!![0] as Int
                    true
                }
                "finishComposingText" -> {
                    composingStart = -1
                    true
                }
                "deleteSurroundingText" -> {
                    text = text.dropLast(args!![0] as Int)
                    true
                }
                "commitText" -> {
                    val committed = args!![0].toString()
                    text = if (composingStart >= 0) text.substring(0, composingStart) + committed else text + committed
                    composingStart = -1
                    true
                }
                else -> when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    else -> null
                }
            }
        } as InputConnection
    }
}
