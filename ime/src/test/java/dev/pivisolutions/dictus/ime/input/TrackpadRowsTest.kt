package dev.pivisolutions.dictus.ime.input

import android.view.KeyEvent
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The space-bar trackpad up and down (#567): every character 10 px wide, rows 100 px wide, so a
 * row holds 10 characters.
 */
@RunWith(RobolectricTestRunner::class)
class TrackpadRowsTest {
    private val metrics = TrackpadTextMetrics(wrapWidth = 100f, width = { 10f })

    // Rows: "abcdef" 0..6, "ghijkl" 7..13, "mnopqr" 14..20.
    private val threeLines = "abcdef\nghijkl\nmnopqr"

    @Test
    fun `down moves to the same place in the next row`() {
        val editor = Editor(threeLines, cursor = 2)
        assertTrue(editor.trackpad.moveByRows(editor.connection, 1, metrics))
        assertEquals(9, editor.cursor)
    }

    @Test
    fun `up moves to the same place in the previous row`() {
        val editor = Editor(threeLines, cursor = 16)
        assertTrue(editor.trackpad.moveByRows(editor.connection, -1, metrics))
        assertEquals(9, editor.cursor)
    }

    @Test
    fun `up on the first row stays put without a key event`() {
        val editor = Editor(threeLines, cursor = 2)
        assertTrue(editor.trackpad.moveByRows(editor.connection, -1, metrics))
        assertEquals(2, editor.cursor)
        assertEquals(0, editor.selections)
        assertEquals(emptyList<Int>(), editor.keyCodes)
    }

    @Test
    fun `down on the last row stays put without a key event`() {
        val editor = Editor(threeLines, cursor = 16)
        assertTrue(editor.trackpad.moveByRows(editor.connection, 1, metrics))
        assertEquals(16, editor.cursor)
        assertEquals(0, editor.selections)
        assertEquals(emptyList<Int>(), editor.keyCodes)
    }

    @Test
    fun `a move of several rows stops at the first row`() {
        val editor = Editor(threeLines, cursor = 16)
        assertTrue(editor.trackpad.moveByRows(editor.connection, -5, metrics))
        assertEquals(2, editor.cursor)
    }

    @Test
    fun `a wrapped line moves between its rows`() {
        // One line wrapped after its second space: "aaaa bbbb " (0..10), then "cccc dddd".
        val editor = Editor("aaaa bbbb cccc dddd", cursor = 2)
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(12, editor.cursor)
        editor.trackpad.moveByRows(editor.connection, -1, metrics)
        assertEquals(2, editor.cursor)
    }

    @Test
    fun `the end of a wrapped row stays on that row`() {
        // From the end of "cccc dddd", up to "aaaa bbbb ": before its trailing space, not at 10,
        // which a field shows at the start of the next row.
        val editor = Editor("aaaa bbbb cccc dddd", cursor = 19)
        editor.trackpad.moveByRows(editor.connection, -1, metrics)
        assertEquals(9, editor.cursor)
    }

    @Test
    fun `a shorter row takes its end, and the next longer row the place again`() {
        // Rows: "abcdefghi" 0..9, "ab" 10..12, "abcdefghi" 13..22.
        val editor = Editor("abcdefghi\nab\nabcdefghi", cursor = 7)
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(12, editor.cursor)
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(20, editor.cursor)
    }

    @Test
    fun `three rows up then three down come back to the start`() {
        val text = (1..8).joinToString("\n") { "line $it" }
        val start = text.indexOf("line 6") + 3
        val editor = Editor(text, cursor = start)
        repeat(3) { editor.trackpad.moveByRows(editor.connection, -1, metrics) }
        assertEquals(text.indexOf("line 3") + 3, editor.cursor)
        repeat(3) { editor.trackpad.moveByRows(editor.connection, 1, metrics) }
        assertEquals(start, editor.cursor)
        assertEquals(emptyList<Int>(), editor.keyCodes)
    }

    @Test
    fun `rows far into a long text are read from the bounded window`() {
        val text = (1..400).joinToString("\n") { "row %03d".format(it) }
        val start = text.indexOf("row 200") + 4
        val editor = Editor(text, cursor = start)
        editor.trackpad.moveByRows(editor.connection, -1, metrics) // first move: a full read
        val extractions = editor.extractions
        repeat(3) { editor.trackpad.moveByRows(editor.connection, -1, metrics) }
        assertEquals(text.indexOf("row 196") + 4, editor.cursor)
        assertEquals("later moves read only around the cursor", extractions, editor.extractions)
    }

    @Test
    fun `a horizontal move still moves by characters, and resets the place kept`() {
        val editor = Editor("abcdefghi\nab\nabcdefghi", cursor = 7)
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(12, editor.cursor)
        assertTrue(editor.trackpad.moveBy(editor.connection, -1))
        assertEquals(11, editor.cursor)
        // The place is now the cursor's own (after "a"), not the one before the short row.
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(14, editor.cursor)
    }

    @Test
    fun `an editor with no extracted text gets dpad up and down`() {
        val editor = Editor(threeLines, cursor = 9, extracts = false)
        editor.trackpad.moveByRows(editor.connection, -2, metrics)
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(
            listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN),
            editor.keyCodes,
        )
    }

    @Test
    fun `a partial extraction cut mid-line gets dpad instead of guessing rows`() {
        // The editor shares text from offset 100 on, with no line break before the cursor.
        val editor = Editor("abcdef ghijkl mnopqr", cursor = 9, extractedFrom = 100)
        editor.trackpad.moveByRows(editor.connection, -1, metrics)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_UP), editor.keyCodes)
    }

    @Test
    fun `the last row of a cut extraction asks the editor before refusing to go down`() {
        // The extraction stops at "mnopqr" but the editor has more text after it.
        val editor = Editor(threeLines + "\nstuvwx", cursor = 16, extractedLength = threeLines.length)
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_DOWN), editor.keyCodes)
    }

    @Test
    fun `a cut extraction's last row is not taken for a short row`() {
        // The extraction stops at "abcdef\nab" but the line goes on: "abcdefgh".
        val editor = Editor("abcdef\nabcdefgh", cursor = 5, extractedLength = 9)
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(0, editor.selections)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_DOWN), editor.keyCodes)
    }

    @Test
    fun `a move that changes nothing does not run beforeMove`() {
        val editor = Editor(threeLines, cursor = 2)
        var before = 0
        editor.trackpad.moveByRows(editor.connection, -1, metrics) { before++ }
        assertEquals(0, before)
        editor.trackpad.moveByRows(editor.connection, 1, metrics) { before++ }
        assertEquals(1, before)
        assertEquals(9, editor.cursor)
    }

    @Test
    fun `rows lay out graphemes, not UTF-16 units`() {
        // "a👍🏽b" is 3 characters but 6 UTF-16 units; the place kept is after "a👍🏽".
        val text = "a👍🏽bcd\nefghij"
        val editor = Editor(text, cursor = 5)
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(text.indexOf('e') + 2, editor.cursor)
        editor.trackpad.moveByRows(editor.connection, -1, metrics)
        assertEquals(5, editor.cursor)
    }

    @Test
    fun `layout wraps like iOS after the last space that fits`() {
        val layout = TrackpadTextLayout("aaaa bbbb cccc dddd\nshort", wrapWidth = 100f) { 10f }
        assertEquals(listOf(0 to 10, 10 to 19, 20 to 25), layout.rows.map { it.start to it.end })
        assertEquals(listOf(true, false, false), layout.rows.map { it.wraps })
        assertEquals(1, layout.rowOf(10))
    }

    /**
     * An editor holding [text] that reports its selections to its own trackpad, as
     * `onUpdateSelection` would. [extracts] false: it declines `getExtractedText`.
     * [extractedFrom] / [extractedLength]: the extraction is a partial one.
     */
    private class Editor(
        val text: String,
        var cursor: Int,
        private val extracts: Boolean = true,
        private val extractedFrom: Int = 0,
        private val extractedLength: Int = text.length,
    ) {
        val trackpad = TrackpadCursor()
        var selections = 0
        var extractions = 0
        val keyCodes = mutableListOf<Int>()

        val connection: InputConnection = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getExtractedText" -> if (!extracts) {
                    null
                } else {
                    extractions++
                    ExtractedText().apply {
                        text = this@Editor.text.substring(0, extractedLength)
                        startOffset = extractedFrom
                        selectionStart = cursor
                        selectionEnd = cursor
                    }
                }
                "getTextBeforeCursor" -> if (!extracts) {
                    null
                } else {
                    text.substring((cursor - args!![0] as Int).coerceAtLeast(0), cursor)
                }
                "getTextAfterCursor" -> if (!extracts) {
                    null
                } else {
                    text.substring(cursor, (cursor + args!![0] as Int).coerceAtMost(text.length))
                }
                "setSelection" -> {
                    selections++
                    cursor = args!![1] as Int
                    trackpad.onSelectionChanged(cursor, cursor)
                    true
                }
                "sendKeyEvent" -> {
                    val event = args!![0] as KeyEvent
                    if (event.action == KeyEvent.ACTION_DOWN) keyCodes += event.keyCode
                    true
                }
                else -> null
            }
        } as InputConnection
    }
}
