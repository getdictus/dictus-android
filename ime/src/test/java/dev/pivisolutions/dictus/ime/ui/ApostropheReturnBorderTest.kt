package dev.pivisolutions.dictus.ime.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The apostrophe/Return border on the French AZERTY page (#443, port of getdictus/dictus-ios#1099),
 * laid out as [KeyRow] and [keyTouchArea] lay it out on the Pixel 4 in portrait, in dp: 393 wide,
 * rows of 53 ([LocalKeyboardSizing]'s default), 4 between keys, 2 at the row ends, 2 above and below
 * each key.
 */
class ApostropheReturnBorderTest {
    private class Key(val cap: Rect, val target: Rect)

    private val width = 393f
    private val pitch = 0.135f * width

    /** Row [row] of the grid with these key widths, in key units, as [KeyRow] spaces them. */
    private fun row(row: Int, rows: Int, widths: List<Float>): List<Key> {
        val gap = 4f
        val edge = 2f
        val unit = (width - 2 * edge - gap * (widths.size - 1)) / widths.sum()
        val rowTop = 2f + row * pitch
        var left = edge
        return widths.mapIndexed { index, w ->
            val cap = Rect(left, rowTop + 2f, left + w * unit, rowTop + pitch - 2f)
            left += w * unit + gap
            val target = Rect(
                cap.left - (if (index == 0) edge else gap / 2),
                cap.top - (if (row == 0) 0f else 2f),
                cap.right + (if (index == widths.lastIndex) edge else gap / 2),
                cap.bottom + (if (row == rows - 1) 4f else 2f),
            )
            Key(cap, target)
        }
    }

    private val row3 = row(2, 4, listOf(1.5f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1.5f))
    private val row4 = row(3, 4, listOf(1.25f, 1.25f, 5.5f, 2f))
    private val apostrophe = row3[7]
    private val returnKey = row4[3]

    /** iOS's journal offset from Return's key centre: key units (key and gap) across, pitches down. */
    private fun onReturn(dx: Float, dy: Float): Offset {
        val unit = (returnKey.cap.width + 4f) / 2
        return Offset(returnKey.cap.center.x + dx * unit, returnKey.cap.center.y + dy * pitch)
    }

    /** Which key the keyboard types at [point] after [text]. */
    private fun key(point: Offset, text: String): String {
        if (apostrophe.target.contains(point)) return "apostrophe"
        if (!returnKey.target.contains(point)) return "other"
        val moved = ApostropheReturnBorder.takesApostrophe(point, apostrophe.target, returnKey.target, pitch) { text }
        return if (moved) "apostrophe" else "return"
    }

    /** Pierre's taps on iOS (build 2.1.0 (45), `TJ TAP` #69 and #74), aimed at the apostrophe after « c ». */
    private val pierreTaps = listOf(-0.97f to -0.42f, -0.70f to -0.46f)

    @Test
    fun `Pierre's taps land on Return without the rule, under the apostrophe's column`() {
        for ((dx, dy) in pierreTaps) {
            val point = onReturn(dx, dy)
            assertTrue("$dx,$dy", returnKey.target.contains(point))
            assertTrue("$dx,$dy", point.x >= apostrophe.target.left && point.x < apostrophe.target.right)
        }
    }

    @Test
    fun `Pierre's taps type the apostrophe after c`() {
        for ((dx, dy) in pierreTaps) {
            val point = onReturn(dx, dy)
            for (text in listOf("c", "C", "Oui, c")) assertEquals("$text $dx,$dy", "apostrophe", key(point, text))
        }
    }

    @Test
    fun `Pierre's taps stay Return without an elision`() {
        for ((dx, dy) in pierreTaps) {
            val point = onReturn(dx, dy)
            for (text in listOf("bonjour", "Bonjour", "", "c ", "c'", "x")) {
                assertEquals("'$text' $dx,$dy", "return", key(point, text))
            }
        }
    }

    @Test
    fun `the centre of Return and below the band stay Return`() {
        assertEquals("return", key(onReturn(0f, 0f), "c"))
        assertEquals("return", key(onReturn(-0.8f, 0f), "c"))
        val below = Offset(onReturn(-0.8f, 0f).x, returnKey.target.top + ApostropheReturnBorder.REACH * pitch + 0.5f)
        assertEquals("return", key(below, "c"))
    }

    @Test
    fun `the centre of the apostrophe stays the apostrophe`() {
        assertEquals("apostrophe", key(apostrophe.cap.center, "c"))
        assertEquals("apostrophe", key(apostrophe.cap.center, "bonjour"))
    }

    @Test
    fun `the band stops at the apostrophe's column`() {
        val underDelete = onReturn(0.3f, -0.45f)
        assertTrue(underDelete.x >= apostrophe.target.right)
        assertEquals("return", key(underDelete, "c"))
    }

    @Test
    fun `the words French elides`() {
        for (text in listOf("c", "d", "j", "l", "m", "n", "s", "t", "qu", "C", "L", "QU", "Qu", "jusqu", "lorsqu",
            "puisqu", "il dit qu", "(l", "« j", "ligne\nc")) {
            assertTrue(text, ApostropheReturnBorder.expectsApostrophe(text))
        }
        for (text in listOf("", "c ", "c'", "c\n", "bonjour", "ce", "x", "b", "le", "1", "the")) {
            assertFalse(text, ApostropheReturnBorder.expectsApostrophe(text))
        }
    }

    @Test
    fun `the text is read only in the band`() {
        var reads = 0
        ApostropheReturnBorder.takesApostrophe(onReturn(0f, 0f), apostrophe.target, returnKey.target, pitch) {
            reads++
            "c"
        }
        assertEquals(0, reads)
    }

    /**
     * The keyboard bench's 40 sentences: no word in them ends where the rule would take a Return,
     * so a Return typed after any of their words, anywhere on the key, stays Return.
     */
    @Test
    fun `no word of the bench corpus turns a Return into an apostrophe`() {
        val words = listOf("fr", "en").flatMap { lang ->
            File("../tools/keyboard-bench/corpus/$lang.txt").readLines().flatMap { it.split(' ') }.filter { it.isNotBlank() }
        }
        assertEquals(emptyList<String>(), words.filter(ApostropheReturnBorder::expectsApostrophe))
    }
}
