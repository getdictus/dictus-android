package dev.pivisolutions.dictus.ime.input

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `rows far into a long text are read once a gesture`() {
        val text = (1..400).joinToString("\n") { "row %03d".format(it) }
        val start = text.indexOf("row 200") + 4
        val editor = Editor(text, cursor = start)
        editor.trackpad.moveByRows(editor.connection, -1, metrics) // first move: a full read
        val extractions = editor.extractions
        repeat(3) { editor.trackpad.moveByRows(editor.connection, -1, metrics) }
        assertEquals(text.indexOf("row 196") + 4, editor.cursor)
        assertEquals("later moves reuse the text read", extractions, editor.extractions)
        assertEquals(0, editor.boundedReads)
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
        val editor = Editor("abcdef ghijkl mnopqr", cursor = 9, extractedFrom = 100, whole = false)
        editor.trackpad.moveByRows(editor.connection, -1, metrics)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_UP), editor.keyCodes)
    }

    @Test
    fun `the last row of a partial extraction is not taken for the document's end`() {
        // The extraction stops at "mnopqr" and does not say it is the whole text.
        val editor = Editor(threeLines + "\nstuvwx", cursor = 16, extractedLength = threeLines.length, whole = false)
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_DOWN), editor.keyCodes)
    }

    @Test
    fun `a cut extraction's last row is not taken for a short row`() {
        // The extraction stops at "abcdef\nab" but the line goes on: "abcdefgh".
        val editor = Editor("abcdef\nabcdefgh", cursor = 5, extractedLength = 9, whole = false)
        editor.trackpad.moveByRows(editor.connection, 1, metrics)
        assertEquals(0, editor.selections)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_DOWN), editor.keyCodes)
    }

    @Test
    fun `a single-line field ignores vertical drags, also after a horizontal step`() {
        // A URL wider than a row: laid out it would wrap into several rows.
        val url = "https://example.com/a/very/long/path"
        val editor = Editor(url, cursor = 5, flags = ExtractedText.FLAG_SINGLE_LINE)
        var before = 0
        assertTrue(editor.trackpad.moveByRows(editor.connection, 1, metrics) { before++ })
        assertTrue(editor.trackpad.moveBy(editor.connection, 1))
        assertEquals(6, editor.cursor)
        assertTrue(editor.trackpad.moveByRows(editor.connection, 1, metrics) { before++ })
        assertEquals(6, editor.cursor)
        assertEquals(1, editor.selections)
        assertEquals(emptyList<Int>(), editor.keyCodes)
        assertEquals(0, before)
    }

    @Test
    fun `a multi-line editor flagged single-line, as Compose flags text with no line break, still moves`() {
        // One soft-wrapped paragraph: "aaaa bbbb " then "cccc dddd".
        val editor = Editor("aaaa bbbb cccc dddd", cursor = 2, flags = ExtractedText.FLAG_SINGLE_LINE)
        editor.trackpad.moveByRows(editor.connection, 1, metrics, editorMultiLine = true)
        assertEquals(12, editor.cursor)
    }

    @Test
    fun `steps in a long soft-wrapped paragraph read and lay it out once`() {
        val paragraph = "lorem ipsum ".repeat(250) // 3,000 units, no line break
        var measured = 0
        val counting = TrackpadTextMetrics(wrapWidth = 100f, width = { measured++; 10f })
        val editor = Editor(paragraph, cursor = 1500)
        repeat(10) { editor.trackpad.moveByRows(editor.connection, -1, counting) }
        assertEquals(1, editor.extractions)
        assertTrue("one layout, $measured characters measured", measured <= paragraph.length)
        assertEquals(emptyList<Int>(), editor.keyCodes)
        assertEquals(10, editor.selections)
    }

    @Test
    fun `a paragraph over the layout budget gets dpad without being laid out`() {
        val paragraph = "lorem ipsum ".repeat(500) // 6,000 units, no line break
        var measured = 0
        val counting = TrackpadTextMetrics(wrapWidth = 100f, width = { measured++; 10f })
        val editor = Editor(paragraph, cursor = 3000)
        editor.trackpad.moveByRows(editor.connection, -1, counting)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_UP), editor.keyCodes)
        assertEquals(0, measured)
    }

    @Test
    fun `a capped context read is not taken for the document's end`() {
        // The editor answers at most 4 characters around the cursor: after a horizontal step the
        // text after it reads "cdef", short of the request, yet "ghijkl" follows.
        val editor = Editor("abcdef\nghijkl", cursor = 1, readCap = 4)
        editor.trackpad.moveBy(editor.connection, 1)
        assertEquals(2, editor.cursor)
        assertTrue(editor.trackpad.moveByRows(editor.connection, 1, metrics))
        assertEquals(9, editor.cursor)
    }

    @Test
    fun `a source row on a partial extraction's cut line is not guessed`() {
        // "abcdefghij\nabcd efghijkl" read only through "abcd efgh", the caret after "g": in the
        // whole text "efghijkl" wraps onto its own row, which the cut text cannot show.
        val text = "abcdefghij\nabcd efghijkl"
        val editor = Editor(text, cursor = 18, extractedLength = 20, whole = false)
        editor.trackpad.moveByRows(editor.connection, -1, metrics)
        assertEquals(0, editor.selections)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_UP), editor.keyCodes)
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
    fun `only the field's own multi-line flag makes an editor multi-line`() {
        val text = EditorInfo.TYPE_CLASS_TEXT
        assertTrue(editorAllowsMultipleLines(text or EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE))
        assertFalse(editorAllowsMultipleLines(text or EditorInfo.TYPE_TEXT_FLAG_IME_MULTI_LINE))
        assertFalse(editorAllowsMultipleLines(text))
    }

    @Test
    fun `a paragraph of exactly the budget ending in CRLF is laid out`() {
        val paragraph = "a".repeat(TrackpadRowText.MAX_PARAGRAPH_UTF16)
        val editor = Editor("$paragraph\r\nbc", cursor = paragraph.length + 3)
        editor.trackpad.moveByRows(editor.connection, -1, metrics)
        assertEquals(emptyList<Int>(), editor.keyCodes)
        assertEquals(1, editor.selections)
    }

    @Test
    fun `a trailing CR leaves an empty last row, as CRLF and LF do`() {
        for (lineBreak in listOf("\r", "\n", "\r\n")) {
            val text = "abc$lineBreak"
            val editor = Editor(text, cursor = 1)
            editor.trackpad.moveByRows(editor.connection, 1, metrics)
            assertEquals(lineBreak, text.length, editor.cursor)
        }
    }

    @Test
    fun `lines broken by CRLF move by rows and land before the CR`() {
        val text = "abcdef\r\nab\r\nabcdef"
        val editor = Editor(text, cursor = text.length)
        editor.trackpad.moveByRows(editor.connection, -1, metrics)
        assertEquals(10, editor.cursor) // the end of "ab", before its CR
        editor.trackpad.moveByRows(editor.connection, -1, metrics)
        assertEquals(6, editor.cursor)
    }

    @Test
    fun `a word carried past a space still wraps when the next character does not fit`() {
        // Rows 80 wide: "a bbbbbb" fills one, a 30-wide W would overflow the carried "bbbbbb".
        val layout = TrackpadTextLayout("a bbbbbbW", wrapWidth = 80f) { if (it == "W") 30f else 10f }
        assertEquals(listOf(0 to 2, 2 to 8, 8 to 9), layout.rows.map { it.start to it.end })
        assertTrue(layout.rows.all { it.width <= 80f })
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
     * [extractedFrom] / [extractedLength]: the extraction is a partial one; [whole] false: it
     * does not say it holds the whole text. [readCap]: the most `getTextBefore/AfterCursor` return.
     */
    private class Editor(
        val text: String,
        var cursor: Int,
        private val extracts: Boolean = true,
        private val extractedFrom: Int = 0,
        private val extractedLength: Int = text.length,
        private val whole: Boolean = true,
        private val flags: Int = 0,
        private val readCap: Int = Int.MAX_VALUE,
    ) {
        val trackpad = TrackpadCursor()
        var selections = 0
        var extractions = 0
        var boundedReads = 0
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
                        partialStartOffset = if (whole) -1 else 0
                        partialEndOffset = if (whole) -1 else 0
                        flags = this@Editor.flags
                        selectionStart = cursor
                        selectionEnd = cursor
                    }
                }
                "getTextBeforeCursor" -> if (!extracts) {
                    null
                } else {
                    boundedReads++
                    text.substring((cursor - minOf(args!![0] as Int, readCap)).coerceAtLeast(0), cursor)
                }
                "getTextAfterCursor" -> if (!extracts) {
                    null
                } else {
                    boundedReads++
                    text.substring(cursor, (cursor + minOf(args!![0] as Int, readCap)).coerceAtMost(text.length))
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
