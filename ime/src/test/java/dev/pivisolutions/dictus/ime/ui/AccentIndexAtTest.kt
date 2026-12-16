package dev.pivisolutions.dictus.ime.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [accentIndexAt] on a strip of 7 cells of 100 px from x = 50 (#311): the accent picked is the one
 * drawn under the finger, in both directions. Right to left (an Arabic or Hebrew phone), the strip
 * draws its first accent at the right end.
 */
class AccentIndexAtTest {
    private fun at(x: Float, rtl: Boolean = false) = accentIndexAt(x, left = 50f, width = 700f, count = 7, rtl = rtl)

    @Test
    fun `left to right, each cell reads its index from the left`() {
        assertEquals((0..6).toList(), (0..6).map { at(100f + it * 100f) })
    }

    @Test
    fun `right to left, each cell reads its index from the right`() {
        assertEquals((6 downTo 0).toList(), (0..6).map { at(100f + it * 100f, rtl = true) })
    }

    @Test
    fun `up to one cell past an end keeps the accent drawn at that end`() {
        assertEquals(listOf(0, 0, 6, 6), listOf(at(49f), at(-49f), at(751f), at(849f)))
        assertEquals(listOf(6, 6, 0, 0), listOf(at(49f, rtl = true), at(-49f, rtl = true), at(751f, rtl = true), at(849f, rtl = true)))
    }

    @Test
    fun `further out, or before the strip is laid out, no accent`() {
        assertNull(at(-51f))
        assertNull(at(851f, rtl = true))
        assertNull(accentIndexAt(100f, left = 50f, width = 0f, count = 7))
    }
}
