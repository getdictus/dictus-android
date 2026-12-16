package dev.pivisolutions.dictus.ime.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The preview bubble's tail onto the held key (#553), as iOS's regular bubble
 * (KeyOverlayView.swift:158-177): from the bubble's bottom it narrows over 12 dp to the key's
 * width, then covers the key down to its bottom with the key's corners. In dp at mdpi: a key
 * 35 wide, its bubble 35 + 4 + 24 = 63 wide and 48 tall, 11 dp above the key, 40 tall.
 */
class KeyPreviewOutlineTest {

    private fun outline(keyLeft: Float) = keyPreviewOutline(
        bubbleWidth = 63f,
        bubbleHeight = 48f,
        keyLeft = keyLeft,
        keyWidth = 35f,
        keyBottom = 99f,
        bubbleRadius = 8f,
        tailRadius = 12f,
        keyRadius = 8f,
    )

    @Test fun `a centred key's tail covers the key to its bottom, the key's width`() {
        val corners = outline(keyLeft = 14f)
        val bottom = corners.filter { it.y == 99f }
        assertEquals(listOf(49f, 14f), bottom.map { it.x })
        assertEquals(listOf(8f, 8f), bottom.map { it.radius })
    }

    @Test fun `a centred key's tail narrows 14 dp a side over the 12 dp below the bubble`() {
        val corners = outline(keyLeft = 14f)
        assertEquals(OutlineCorner(63f, 48f, 12f), corners[2])
        assertEquals(OutlineCorner(49f, 60f, 12f), corners[3])
        assertEquals(OutlineCorner(14f, 60f, 12f), corners[6])
        assertEquals(OutlineCorner(0f, 48f, 12f), corners[7])
    }

    @Test fun `the bubble keeps its size and its 8 dp top corners`() {
        val corners = outline(keyLeft = 14f)
        assertEquals(OutlineCorner(63f, 0f, 8f), corners[1])
        assertEquals(OutlineCorner(0f, 0f, 8f), corners[8])
        assertEquals(63f, corners.maxOf { it.x })
        assertEquals(0f, corners.minOf { it.y })
    }

    // The first key, 2 dp from the screen edge: the bubble is pushed onto the screen, so the key
    // sits under its left side and the tail narrows 2 dp on the left, 26 dp on the right, as iOS.
    @Test fun `a key at the screen edge keeps its tail on the key, under the bubble's side`() {
        val corners = outline(keyLeft = 2f)
        assertEquals(listOf(37f, 2f), corners.filter { it.y == 99f }.map { it.x })
        assertEquals(OutlineCorner(2f, 60f, 12f), corners[6])
        assertEquals(OutlineCorner(37f, 60f, 12f), corners[3])
        assertEquals(OutlineCorner(0f, 48f, 12f), corners[7])
    }

    @Test fun `the key's left in the preview, centred and pushed onto the screen`() {
        // A 35 px key at 100 in a 393 px screen: the 63 px bubble starts at 86, so 14 in.
        assertEquals(14, previewKeyLeftPx(keyLeftPx = 100, keyWidthPx = 35, previewWidthPx = 63, screenWidthPx = 393))
        // The first key at 2: the bubble would start at -12, the screen keeps it at 0.
        assertEquals(2, previewKeyLeftPx(keyLeftPx = 2, keyWidthPx = 35, previewWidthPx = 63, screenWidthPx = 393))
        // The last key, 2 from the right edge: the bubble ends on the edge, the key 26 in.
        assertEquals(26, previewKeyLeftPx(keyLeftPx = 356, keyWidthPx = 35, previewWidthPx = 63, screenWidthPx = 393))
    }
}
