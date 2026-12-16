package dev.pivisolutions.dictus.ime.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The accent strip's tail onto the held key (#560), as iOS's overlay (KeyOverlayView.swift:145,
 * :158-211). In dp at mdpi: « e »'s strip, seven 44 dp cells and two 12 dp insets, 332 wide and
 * 48 tall, 11 dp above a key 35 wide and 40 tall, so the key's bottom at 99.
 */
class AccentStripOutlineTest {

    private fun outline(
        keyLeft: Float,
        stripLeft: Float = 0f,
        stripWidth: Float = 332f,
        keyWidth: Float = 35f,
        wide: Boolean = true,
    ) = accentStripOutline(
        stripLeft = stripLeft,
        stripWidth = stripWidth,
        stripHeight = 48f,
        keyLeft = keyLeft,
        keyWidth = keyWidth,
        keyTop = 59f,
        keyBottom = 99f,
        wide = wide,
        stripRadius = 10f,
        tailRadius = 12f,
        keyRadius = 8f,
    )

    @Test fun `a centred key's tail drops straight from the strip to the key's bottom`() {
        assertEquals(
            listOf(
                OutlineCorner(166f, 0f, 0f),
                OutlineCorner(332f, 0f, 10f),
                OutlineCorner(332f, 48f, 10f),
                OutlineCorner(183f, 48f, 12f),
                OutlineCorner(183f, 99f, 8f),
                OutlineCorner(148f, 99f, 8f),
                OutlineCorner(148f, 48f, 12f),
                OutlineCorner(0f, 48f, 10f),
                OutlineCorner(0f, 0f, 10f),
                OutlineCorner(166f, 0f, 0f),
            ),
            outline(keyLeft = 148f),
        )
    }

    // « a », the first key: the strip is pushed onto the screen and its left side runs straight
    // down the key, 3 dp in: the strip's corner there is square and the turn into the key no
    // rounder than the 3 dp beside it. The right side is as for a centred key.
    @Test fun `a key at the strip's side squares that corner`() {
        val corners = outline(keyLeft = 3f)
        assertEquals(OutlineCorner(0f, 48f, 0f), corners[7])
        assertEquals(OutlineCorner(3f, 48f, 3f), corners[6])
        assertEquals(OutlineCorner(332f, 48f, 10f), corners[2])
        assertEquals(OutlineCorner(38f, 48f, 12f), corners[3])
    }

    @Test fun `a key at the strip's right side squares that corner`() {
        val corners = outline(keyLeft = 294f)
        assertEquals(OutlineCorner(332f, 48f, 0f), corners[2])
        assertEquals(OutlineCorner(329f, 48f, 3f), corners[3])
        assertEquals(OutlineCorner(0f, 48f, 10f), corners[7])
    }

    // iOS's own radii would overlap where the key ends 10 to 22 dp from the strip's side: the
    // corner is square there.
    @Test fun `a corner too close to the key for both turns is square`() {
        val corners = outline(keyLeft = 15f)
        assertEquals(OutlineCorner(0f, 48f, 0f), corners[7])
        assertEquals(OutlineCorner(15f, 48f, 12f), corners[6])
    }

    // The screen keeps the strip 4 dp in, and a key nearer the edge than that reaches 1 dp past the
    // strip's side: the popup starts at the key, and the outline steps out along the strip's bottom
    // to the key's side, its turn no rounder than that 1 dp, then runs down the key.
    @Test fun `a key past the strip's side keeps its tail on the key's side`() {
        val corners = outline(keyLeft = 0f, stripLeft = 1f)
        assertEquals(listOf(35f, 0f), corners.filter { it.y == 99f }.map { it.x })
        assertEquals(OutlineCorner(1f, 48f, 0f), corners[7])
        assertEquals(OutlineCorner(0f, 48f, 1f), corners[6])
        assertEquals(OutlineCorner(35f, 48f, 12f), corners[3])
    }

    // Landscape « y »: one 44 dp cell, a 68 dp strip, over a 78 dp key. The popup spans the key;
    // the tail widens from the strip to both of the key's sides and covers it to its bottom.
    @Test fun `a strip narrower than its key has a tail reaching both of the key's sides`() {
        val corners = outline(keyLeft = 0f, stripLeft = 5f, stripWidth = 68f, keyWidth = 78f, wide = false)
        assertEquals(listOf(78f, 0f), corners.filter { it.y == 99f }.map { it.x })
        assertEquals(OutlineCorner(73f, 48f, 0f), corners[2])
        assertEquals(OutlineCorner(78f, 48f, 5f), corners[3])
        assertEquals(OutlineCorner(0f, 48f, 5f), corners[6])
        assertEquals(OutlineCorner(5f, 48f, 0f), corners[7])
    }

    // iOS draws an overlay narrower than two key cells as its regular bubble (KeyOverlayView.swift:145).
    @Test fun `a strip below two key cells takes the preview's shape`() {
        val strip = outline(keyLeft = 16.5f, stripWidth = 68f, wide = false)
        val preview = keyPreviewOutline(
            bubbleWidth = 68f,
            bubbleHeight = 48f,
            keyLeft = 16.5f,
            keyWidth = 35f,
            keyBottom = 99f,
            bubbleRadius = 10f,
            tailRadius = 12f,
            keyRadius = 8f,
        )
        assertEquals(preview, strip)
    }

    // Key cells are the key and its 4 dp gap: 39 dp upright, 82 dp turned on a phone.
    @Test fun `one accent is a regular bubble, two are wide upright, not turned`() {
        assertFalse("ÿ upright", isWideAccentStrip(stripWidth = 68f, keyCellWidth = 39f))
        assertTrue("ñ ń upright", isWideAccentStrip(stripWidth = 112f, keyCellWidth = 39f))
        assertFalse("ñ ń turned", isWideAccentStrip(stripWidth = 112f, keyCellWidth = 82f))
        assertTrue("seven accents turned", isWideAccentStrip(stripWidth = 332f, keyCellWidth = 82f))
    }
}
