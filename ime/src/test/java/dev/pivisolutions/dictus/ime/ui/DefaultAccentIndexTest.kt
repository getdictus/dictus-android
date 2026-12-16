package dev.pivisolutions.dictus.ime.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The default accent hit test centres the strip in whole px, as it is drawn (#554): a 32 px key
 * at x = 2 under a 343 px strip (11 cells of 29 px inside 12 px insets) clamped to x = 4 draws
 * its first cell from x = 16 to 45.
 */
class DefaultAccentIndexTest {
    // keyPopupLeftPx(2, 32, 343, 360, 4) = 4, so the shift from the centred left (2 - 155) is 157.
    private fun indexAt(x: Float) = defaultAccentIndex(
        pointerX = x, touchLeftPx = 2, keyWidthPx = 32, stripWidthPx = 343, shiftPx = 157, insetPx = 12, cellWidthPx = 29,
    )

    @Test fun `a finger just left of the first cell's right edge picks the first cell`() {
        assertEquals(0, indexAt(44.75f))
    }

    @Test fun `the second cell starts at the first one's right edge`() {
        assertEquals(1, indexAt(45f))
    }
}
