package dev.pivisolutions.dictus.ime.input

import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Next-word predictions in a Compose text field (#460). Such a field reports its whole text with
 * `partialEndOffset` at the text length rather than -1, so it has no exact snapshot, and applies a
 * batch edit only when it ends (#193). After `bonjout` + Space → `Bonjour `, the bar showed the
 * undo chip and two empty slots: no prediction was ever asked for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextWordPredictionComposeFieldTest {

    @Test
    fun `a Compose field gets predictions after Space`() {
        val field = ComposeField("Bonjour ")
        val requested = mutableListOf<List<String>>()

        val token = readyCoordinator().afterSpace(AutocorrectSpaceResult.CORRECTED, field.editor()) {
            requested += it
            1L
        }

        assertNotNull(token)
        assertEquals(listOf(listOf("Bonjour")), requested)
    }

    @Test
    fun `a tapped prediction lands through the deferred batch and chains`() {
        val field = ComposeField("Bonjour ")
        val coordinator = readyCoordinator()
        val token = coordinator.request(field.editor()) { 1L }!!
        assertNotNull(coordinator.publish(field.editor(), 1L, "Bonjour", listOf("à", "de")))
        val requested = mutableListOf<List<String>>()

        val result = coordinator.selectAndChain(field.editor(), token, "à") {
            requested += it
            2L
        }

        assertEquals(NextWordPredictionInsertResult.APPLIED, result)
        assertEquals("Bonjour à ", field.text)
        assertEquals(listOf(listOf("Bonjour", "à")), requested)
    }

    @Test
    fun `text changed before the tap is not written`() {
        val field = ComposeField("Bonjour ")
        val coordinator = readyCoordinator()
        val token = coordinator.request(field.editor()) { 1L }!!
        coordinator.publish(field.editor(), 1L, "Bonjour", listOf("à"))
        field.text = "Bonsoir "

        val result = coordinator.selectAndChain(field.editor(), token, "à") { error("must not chain") }

        assertEquals(NextWordPredictionInsertResult.REJECTED_UNCHANGED, result)
        assertEquals("Bonsoir ", field.text)
    }

    @Test
    fun `a commit the batch loses is not reported as applied`() {
        val field = ComposeField("Bonjour ", dropsCommit = true)
        val coordinator = readyCoordinator()
        val token = coordinator.request(field.editor()) { 1L }!!
        coordinator.publish(field.editor(), 1L, "Bonjour", listOf("à"))

        val result = coordinator.selectAndChain(field.editor(), token, "à") { error("must not chain") }

        assertEquals(NextWordPredictionInsertResult.INDETERMINATE, result)
        assertEquals("Bonjour ", field.text)
    }

    private fun readyCoordinator() = NextWordPredictionCoordinator().apply {
        startSession(eligible = true)
        configure(suggestionsEnabled = true, languageIdentity = "fr:azerty", hasNgram = true)
    }

    /**
     * A Compose-like field, caret at the end: its extracted text is the whole text with
     * `partialEndOffset` set, and its commits wait for the outermost `endBatchEdit`.
     * [dropsCommit] loses the commit when the batch ends.
     */
    private class ComposeField(var text: String, private val dropsCommit: Boolean = false) {
        private var depth = 0
        private val pending = mutableListOf<(String) -> String>()

        fun editor() = InputConnectionAutocorrectEditor(connection())

        private fun connection(): InputConnection = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java),
        ) { _, method, args ->
            when (method.name) {
                "beginBatchEdit" -> {
                    depth++
                    true
                }
                "endBatchEdit" -> {
                    if (depth > 0 && --depth == 0) {
                        pending.forEach { text = it(text) }
                        pending.clear()
                    }
                    true
                }
                "getExtractedText" -> ExtractedText().apply {
                    this.text = this@ComposeField.text
                    startOffset = 0
                    partialStartOffset = -1
                    partialEndOffset = this@ComposeField.text.length
                    selectionStart = this@ComposeField.text.length
                    selectionEnd = this@ComposeField.text.length
                }
                "getTextBeforeCursor" -> text.takeLast(args!![0] as Int)
                "getTextAfterCursor" -> ""
                "getSelectedText" -> null
                "commitText" -> {
                    val committed = args!![0].toString()
                    if (depth > 0) pending += { if (dropsCommit) it else it + committed } else text += committed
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
