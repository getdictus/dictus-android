package dev.pivisolutions.dictus.ime.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rows the letter pages are built from, with the number row off and on (#135). */
class NumberRowLayoutTest {
    private val layouts = listOf("azerty", "qwerty", "qwertz", "unknown")

    /** Off: the very list the keyboard drew before the setting existed, for every layout. */
    @Test
    fun `with the row off the letter page is develop's, the same object`() {
        for (layout in layouts) {
            val page = KeyboardLayouts.lettersPage(layout, withNumberRow = false)
            assertSame(layout, KeyboardLayouts.lettersForLayout(layout), page)
            assertEquals(layout, 4, page.size)
        }
    }

    /** On: ten digits above the four letter rows, which are unchanged (iOS `withDigitRow`). */
    @Test
    fun `with the row on the digits sit above the unchanged letter rows`() {
        for (layout in layouts) {
            val page = KeyboardLayouts.lettersPage(layout, withNumberRow = true)
            assertEquals(layout, 5, page.size)
            assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), page[0].map { it.label })
            assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), page[0].map { it.output })
            assertEquals(KeyboardLayouts.lettersForLayout(layout), page.drop(1))
        }
    }

    /** Plain character keys, 10 units like the letter rows: they type, sound and vibrate as digits. */
    @Test
    fun `the number row is ten plain character keys of one unit`() {
        val row = KeyboardLayouts.numberRow
        assertTrue(row.all { it.type == KeyType.CHARACTER })
        assertEquals(10f, row.sumOf { it.widthMultiplier.toDouble() }.toFloat(), 0.001f)
        assertSame("the 123 page's own first row", KeyboardLayouts.numbersRows[0], row)
    }

    /** The 123 and #+= pages are not touched: they keep their four rows, digits first on 123. */
    @Test
    fun `the 123 and symbols pages keep their four rows`() {
        assertEquals(4, KeyboardLayouts.numbersRows.size)
        assertEquals(4, KeyboardLayouts.symbolsRows.size)
        assertEquals("[", KeyboardLayouts.symbolsRows[0][0].label)
    }
}
