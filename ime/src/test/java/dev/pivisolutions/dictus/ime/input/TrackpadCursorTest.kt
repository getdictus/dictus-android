package dev.pivisolutions.dictus.ime.input

import android.view.KeyEvent
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TrackpadCursorTest {
    @Test
    fun `motion accumulates distance and preserves remainder across direction changes`() {
        val motion = TrackpadMotionAccumulator(characterDistancePx = 8f)
        motion.start(100f)

        assertEquals(0, motion.moveTo(107f))
        assertEquals(1, motion.moveTo(109f))
        assertEquals(1, motion.moveTo(116f))
        assertEquals(-1, motion.moveTo(107f))
        assertEquals(-1, motion.moveTo(99f))
    }

    @Test
    fun `extracted text path collapses cursor selection inside its window`() {
        val calls = mutableListOf<Pair<Int, Int>>()
        val input = inputConnection(
            extractedText = extractedText(text = "hello", selectionStart = 2, selectionEnd = 2),
            setSelectionResult = true,
            selections = calls,
        )

        assertTrue(TrackpadCursor().moveBy(input, 1))
        assertEquals(listOf(3 to 3), calls)
    }

    @Test
    fun `non-zero extracted offset is converted to absolute selection`() {
        val calls = mutableListOf<Pair<Int, Int>>()
        val input = inputConnection(
            extractedText = extractedText(
                text = "window",
                selectionStart = 2,
                selectionEnd = 2,
                startOffset = 100,
            ),
            selections = calls,
        )

        assertTrue(TrackpadCursor().moveBy(input, 1))
        assertEquals(listOf(103 to 103), calls)
    }

    @Test
    fun `cursor movement never splits emoji surrogate pairs`() {
        val calls = mutableListOf<Pair<Int, Int>>()
        val input = inputConnection(
            extractedText = extractedText(text = "A😀B", selectionStart = 1, selectionEnd = 1),
            selections = calls,
        )

        assertTrue(TrackpadCursor().moveBy(input, 1))
        assertEquals(listOf(3 to 3), calls)
    }

    @Test
    fun `cursor movement treats combining sequence as one character`() {
        val text = "e\u0301x"

        assertEquals(2, cursorOffsetByGraphemes(text, start = 0, delta = 1))
        assertEquals(0, cursorOffsetByGraphemes(text, start = 2, delta = -1))
    }

    @Test
    fun `movement beyond extracted window uses key fallback`() {
        val keyEvents = mutableListOf<KeyEvent>()
        val input = inputConnection(
            extractedText = extractedText(
                text = "window",
                selectionStart = 6,
                selectionEnd = 6,
                startOffset = 100,
            ),
            keyEvents = keyEvents,
        )

        assertTrue(TrackpadCursor().moveBy(input, 1))
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, keyEvents.first().keyCode)
    }

    @Test
    fun `movement landing on extracted edge uses editor fallback`() {
        val keyEvents = mutableListOf<KeyEvent>()
        val input = inputConnection(
            extractedText = extractedText(text = "e", selectionStart = 0, selectionEnd = 0),
            keyEvents = keyEvents,
        )

        assertTrue(TrackpadCursor().moveBy(input, 1))
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, keyEvents.first().keyCode)
    }

    @Test
    fun `failed setSelection falls back to directional key events`() {
        val keyEvents = mutableListOf<KeyEvent>()
        val input = inputConnection(
            extractedText = extractedText(text = "hello", selectionStart = 3, selectionEnd = 3),
            setSelectionResult = false,
            keyEvents = keyEvents,
        )

        assertTrue(TrackpadCursor().moveBy(input, -1))
        assertEquals(
            listOf(
                KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.ACTION_UP to KeyEvent.KEYCODE_DPAD_LEFT,
            ),
            keyEvents.map { it.action to it.keyCode },
        )
    }

    @Test
    fun `missing extracted text gracefully uses key event fallback`() {
        val keyEvents = mutableListOf<KeyEvent>()
        val input = inputConnection(extractedText = null, keyEvents = keyEvents)

        assertTrue(TrackpadCursor().moveBy(input, 1))
        assertEquals(2, keyEvents.size)
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, keyEvents.first().keyCode)
    }

    @Test
    fun `zero movement is a no-op`() {
        assertFalse(TrackpadCursor().moveBy(inputConnection(extractedText = null), 0))
    }

    @Test
    fun `moves read a bounded window whatever the field length`() {
        for (length in listOf(3_000, 100_000)) {
            val trackpad = TrackpadCursor()
            val editor = FakeEditor("lorem ipsum ".repeat(length / 12), cursor = length / 2, reportTo = trackpad)

            trackpad.moveBy(editor.connection, -1) // first move: the cursor's offset is unknown
            editor.charsRead = 0
            repeat(50) { trackpad.moveBy(editor.connection, -1) }

            assertEquals(length / 2 - 51, editor.cursor)
            assertTrue(
                "length $length: ${editor.charsRead} chars read for 50 moves",
                editor.charsRead <= 50 * 2 * TrackpadCursor.WINDOW_UTF16_UNITS,
            )
        }
    }

    @Test
    fun `late echo of an earlier move keeps the bounded read`() {
        val editor = FakeEditor("abcd fghij".repeat(100), cursor = 500)
        val trackpad = TrackpadCursor()

        trackpad.moveBy(editor.connection, 1)
        trackpad.moveBy(editor.connection, 1)
        trackpad.onSelectionChanged(501, 501) // the editor reports the first move after the second
        editor.extractions = 0
        trackpad.moveBy(editor.connection, 1)

        assertEquals(503, editor.cursor)
        assertEquals(0, editor.extractions)
    }

    @Test
    fun `selection moved by someone else is read again in full`() {
        val trackpad = TrackpadCursor()
        val editor = FakeEditor("abcdefghij".repeat(100), cursor = 500, reportTo = trackpad)
        trackpad.moveBy(editor.connection, 1)

        editor.cursor = 100 // the user taps elsewhere in the field
        trackpad.onSelectionChanged(100, 100)
        editor.extractions = 0
        trackpad.moveBy(editor.connection, 1)

        assertEquals(101, editor.cursor)
        assertEquals(1, editor.extractions)
    }

    @Test
    fun `editor that never reports selections still moves with setSelection`() {
        val editor = FakeEditor("abcdefghij".repeat(100), cursor = 500)
        val trackpad = TrackpadCursor()

        repeat(100) { trackpad.moveBy(editor.connection, -1) }

        assertEquals(400, editor.cursor)
        assertEquals(0, editor.keyEvents)
    }

    @Test
    fun `window cut through a run of flags is read again in full`() {
        val trackpad = TrackpadCursor()
        val editor = FakeEditor("🇫🇷".repeat(65) + "xyz", cursor = 262, reportTo = trackpad)

        trackpad.moveBy(editor.connection, -1)
        trackpad.moveBy(editor.connection, -2)

        assertEquals(256, editor.cursor) // on a flag boundary, never between two indicators
    }

    @Test
    fun `window cut mid-text segments from its first whitespace`() {
        val trackpad = TrackpadCursor()
        val editor = FakeEditor("🇫🇷".repeat(200) + " " + "🇫🇷".repeat(20), cursor = 881, reportTo = trackpad)

        trackpad.moveBy(editor.connection, -1)
        editor.extractions = 0
        trackpad.moveBy(editor.connection, -2)

        assertEquals(869, editor.cursor) // a flag is 4 UTF-16 units
        assertEquals(0, editor.extractions)
    }

    @Test
    fun `forget drops the cursor between gestures`() {
        val editor = FakeEditor("abcdefghij".repeat(100), cursor = 500)
        val trackpad = TrackpadCursor()
        trackpad.moveBy(editor.connection, -1)

        editor.cursor = 500 // a typed letter in an editor that never reports selections
        trackpad.forget() // the next gesture arms
        trackpad.moveBy(editor.connection, 1)

        assertEquals(501, editor.cursor)
    }

    /**
     * An editor holding [text], with the bounded reads and the full extraction of a real one. It
     * reports each selection to [reportTo], as `onUpdateSelection` would; null reports nothing.
     */
    private class FakeEditor(
        val text: String,
        var cursor: Int,
        private val reportTo: TrackpadCursor? = null,
    ) {
        var charsRead = 0
        var extractions = 0
        var keyEvents = 0

        val connection: InputConnection = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getExtractedText" -> {
                    extractions++
                    charsRead += text.length
                    ExtractedText().apply {
                        text = this@FakeEditor.text
                        selectionStart = cursor
                        selectionEnd = cursor
                    }
                }
                "getTextBeforeCursor" -> text.substring((cursor - args!![0] as Int).coerceAtLeast(0), cursor)
                    .also { charsRead += it.length }
                "getTextAfterCursor" -> text.substring(cursor, (cursor + args!![0] as Int).coerceAtMost(text.length))
                    .also { charsRead += it.length }
                "setSelection" -> {
                    cursor = args!![1] as Int
                    reportTo?.onSelectionChanged(cursor, cursor)
                    true
                }
                "sendKeyEvent" -> {
                    keyEvents++
                    true
                }
                else -> null
            }
        } as InputConnection
    }

    private fun extractedText(
        text: String,
        selectionStart: Int,
        selectionEnd: Int,
        startOffset: Int = 0,
    ) =
        ExtractedText().apply {
            this.text = text
            this.selectionStart = selectionStart
            this.selectionEnd = selectionEnd
            this.startOffset = startOffset
        }

    private fun inputConnection(
        extractedText: ExtractedText?,
        setSelectionResult: Boolean = true,
        selections: MutableList<Pair<Int, Int>> = mutableListOf(),
        keyEvents: MutableList<KeyEvent> = mutableListOf(),
    ): InputConnection = Proxy.newProxyInstance(
        InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java),
    ) { _, method, args ->
        when (method.name) {
            "getExtractedText" -> extractedText
            "setSelection" -> {
                selections += (args!![0] as Int) to (args[1] as Int)
                setSelectionResult
            }
            "sendKeyEvent" -> {
                keyEvents += args!![0] as KeyEvent
                true
            }
            else -> defaultValue(method.returnType)
        }
    } as InputConnection

    private fun defaultValue(type: Class<*>): Any? = when (type) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Float::class.javaPrimitiveType -> 0f
        Double::class.javaPrimitiveType -> 0.0
        else -> null
    }
}
