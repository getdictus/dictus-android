package dev.pivisolutions.dictus.ime.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The accent strip's tail onto the held key (#560), as iOS's wide overlay
 * (KeyOverlayView.swift:178-211): from the strip's bottom the outline runs straight down the key's
 * sides to its bottom, turning into the key by 12 dp; a strip corner the key reaches is square. In
 * dp at mdpi: « e »'s strip, seven 44 dp cells and two 12 dp insets, 332 wide and 48 tall, 11 dp
 * above a key 35 wide and 40 tall.
 */
class AccentStripOutlineTest {

    private fun outline(keyLeft: Float) = accentStripOutline(
        stripWidth = 332f,
        stripHeight = 48f,
        keyLeft = keyLeft,
        keyWidth = 35f,
        keyBottom = 99f,
        stripRadius = 10f,
        tailRadius = 12f,
        keyRadius = 8f,
    )

    @Test fun `a centred key's tail drops straight from the strip to the key's bottom`() {
        val corners = outline(keyLeft = 148f)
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
            corners,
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

    // The screen keeps the strip 4 dp in, and a key nearer the edge than that sticks out of it: the
    // tail stays in the strip's width, down its side.
    @Test fun `a key past the strip's side keeps the tail in the strip`() {
        val corners = outline(keyLeft = -1f)
        assertEquals(listOf(34f, 0f), corners.filter { it.y == 99f }.map { it.x })
        assertEquals(OutlineCorner(0f, 48f, 0f), corners[6])
    }

    // iOS's own radii would overlap where the key ends 10 to 22 dp from the strip's side (a short
    // strip over a wide landscape key): the corner is square there too.
    @Test fun `a corner too close to the key for both turns is square`() {
        val corners = outline(keyLeft = 15f)
        assertEquals(OutlineCorner(0f, 48f, 0f), corners[7])
        assertEquals(OutlineCorner(15f, 48f, 12f), corners[6])
    }
}
