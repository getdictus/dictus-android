package dev.pivisolutions.dictus.ime.ui

import dev.pivisolutions.dictus.core.ui.LargeScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The height rule of #127, on screen sizes in dp (what the device reports once its density is
 * applied). Profiles: small phone 360x640, Pixel 4 393x830, large phone 412x915, foldable inner
 * 673x841, tablet 800x1280, each also turned to landscape.
 */
class KeyboardSizingTest {

    private fun sizing(width: Float, height: Float, fontScale: Float = 1f) =
        keyboardSizing(screenWidthDp = width, screenHeightDp = height, fontScale = fontScale)

    @Test fun `the keyboard is the toolbar plus four rows and the grid padding`() {
        val s = sizing(393f, 830f)

        assertEquals(s.rowHeightDp * 4 + 4f, s.keyAreaHeightDp, 0.01f)
        assertEquals(52f + s.keyAreaHeightDp, s.totalHeightDp, 0.01f)
    }

    @Test fun `rows grow with the screen's narrow side`() {
        val small = sizing(360f, 640f).rowHeightDp
        val pixel4 = sizing(393f, 830f).rowHeightDp
        val large = sizing(412f, 915f).rowHeightDp

        assertTrue("small $small < pixel4 $pixel4", small < pixel4)
        assertTrue("pixel4 $pixel4 < large $large", pixel4 < large)
    }

    // #365: a tablet's narrow side asked for 64 dp rows (108 dp on 800 dp); it gets a large phone's.
    @Test fun `a large screen caps its rows at a large phone's`() {
        for ((w, h) in listOf(673f to 841f, 841f to 673f, 800f to 1280f, 1280f to 800f)) {
            val s = sizing(w, h)
            assertEquals("$w x $h", LargeScreen.KEYBOARD_MAX_ROW_HEIGHT_DP, s.rowHeightDp, 0.01f)
            assertEquals("$w x $h", 272f, s.totalHeightDp, 0.01f)
        }
    }

    @Test fun `a large screen caps the keyboard's width at 600 dp`() {
        for ((w, h) in listOf(673f to 841f, 841f to 673f, 800f to 1280f, 1280f to 800f)) {
            assertEquals("$w x $h", 600, sizing(w, h).maxWidthDp)
        }
    }

    // The smallest width decides, as Android's sw600dp: a phone turned to landscape stays a phone.
    @Test fun `a phone keeps the whole width and its rows in both orientations`() {
        for ((w, h) in listOf(360f to 640f, 393f to 830f, 412f to 915f, 392f to 916f, 336f to 841f)) {
            for ((sw, sh) in listOf(w to h, h to w)) {
                val s = keyboardSizing(sw, sh, fontScale = 1f, smallestScreenWidthDp = w.toInt())
                assertNull("$sw x $sh", s.maxWidthDp)
                assertTrue("$sw x $sh row ${s.rowHeightDp}", s.rowHeightDp <= MAX_ROW_HEIGHT_DP)
            }
        }
        // The values develop gives: 53 dp rows on the Pixel 4, the 40 dp floor turned.
        assertEquals(53f, keyboardSizing(393f, 830f, 1f, smallestScreenWidthDp = 393).rowHeightDp, 0.5f)
        assertEquals(MIN_ROW_HEIGHT_DP, keyboardSizing(830f, 393f, 1f, smallestScreenWidthDp = 393).rowHeightDp, 0.01f)
    }

    @Test fun `the threshold is a smallest width of 600 dp`() {
        // A 599 dp wide portrait screen: 64 dp rows (13.5 % asks 80), the whole width.
        val below = keyboardSizing(599f, 960f, 1f, smallestScreenWidthDp = 599)
        assertNull(below.maxWidthDp)
        assertEquals(MAX_ROW_HEIGHT_DP, below.rowHeightDp, 0.01f)

        val at = keyboardSizing(600f, 960f, 1f, smallestScreenWidthDp = 600)
        assertEquals(600, at.maxWidthDp)
        assertEquals(LargeScreen.KEYBOARD_MAX_ROW_HEIGHT_DP, at.rowHeightDp, 0.01f)
    }

    @Test fun `a phone in portrait keeps its rows near iOS's 54 per row`() {
        assertEquals(53f, sizing(393f, 830f).rowHeightDp, 0.5f)
        assertEquals(48.6f, sizing(360f, 640f).rowHeightDp, 0.5f)
    }

    @Test fun `portrait never takes more than 40 percent of the screen`() {
        // A short, wide screen: the width alone would ask for tall rows.
        val s = sizing(500f, 600f)

        assertTrue("total ${s.totalHeightDp}", s.totalHeightDp <= 0.40f * 600f + 0.01f)
    }

    // The Pixel 4 report (#127): the old 316 dp keyboard left 77 dp of a 393 dp screen.
    @Test fun `a phone in landscape leaves the app at least 40 percent of the height`() {
        for ((w, h) in listOf(640f to 360f, 830f to 393f, 915f to 412f)) {
            val s = sizing(w, h)
            assertTrue("$w x $h: total ${s.totalHeightDp}", s.totalHeightDp <= 0.60f * h)
            assertEquals("$w x $h rows hit the floor", MIN_ROW_HEIGHT_DP, s.rowHeightDp, 0.01f)
        }
    }

    @Test fun `a tablet in landscape stays under half the height`() {
        val s = sizing(1280f, 800f)

        assertEquals(LargeScreen.KEYBOARD_MAX_ROW_HEIGHT_DP, s.rowHeightDp, 0.01f)
        assertTrue("total ${s.totalHeightDp}", s.totalHeightDp <= 0.50f * 800f)
    }

    @Test fun `rows never shrink below the floor, even on a tiny screen`() {
        assertEquals(MIN_ROW_HEIGHT_DP, sizing(568f, 320f).rowHeightDp, 0.01f)
        assertEquals(MIN_ROW_HEIGHT_DP, sizing(240f, 320f).rowHeightDp, 0.01f)
    }

    @Test fun `the height does not depend on the font size`() {
        assertEquals(sizing(393f, 830f).totalHeightDp, sizing(393f, 830f, fontScale = 2f).totalHeightDp, 0.01f)
    }

    @Test fun `key labels follow the font size up to 1_3 times`() {
        assertEquals(0.85f, sizing(393f, 830f, fontScale = 0.85f).labelFontScale, 0.001f)
        assertEquals(1.15f, sizing(393f, 830f, fontScale = 1.15f).labelFontScale, 0.001f)
        assertEquals(MAX_LABEL_FONT_SCALE, sizing(393f, 830f, fontScale = 2f).labelFontScale, 0.001f)
    }

    // #135: the number row, off by default.
    private val profiles = listOf(360f to 640f, 393f to 830f, 412f to 915f, 673f to 841f, 800f to 1280f)

    @Test fun `with the number row off every screen keeps develop's sizing`() {
        for ((w, h) in profiles + profiles.map { it.second to it.first }) {
            val off = keyboardSizing(screenWidthDp = w, screenHeightDp = h, fontScale = 1f, numberRow = false)
            assertEquals("$w x $h", sizing(w, h), off)
            assertEquals("$w x $h", 4, off.keyRows)
            assertEquals("$w x $h", off.rowHeightDp * 4 + 4f, off.keyAreaHeightDp, 0f)
            assertEquals("$w x $h four-row pages", off.rowHeightDp, off.pageRowHeightDp(4), 0f)
        }
    }

    @Test fun `in portrait the number row adds a row of the same height`() {
        for ((w, h) in profiles) {
            val off = sizing(w, h)
            val on = keyboardSizing(screenWidthDp = w, screenHeightDp = h, fontScale = 1f, numberRow = true)
            assertTrue("$w x $h", on.drawsNumberRow)
            assertEquals("$w x $h keys keep their height", off.rowHeightDp, on.rowHeightDp, 0f)
            assertEquals("$w x $h one more row", off.totalHeightDp + off.rowHeightDp, on.totalHeightDp, 0.01f)
            assertTrue("$w x $h keys of at least 40 dp", on.rowHeightDp >= MIN_ROW_HEIGHT_DP)
        }
        // The Pixel 4: 53 dp rows, 321 dp in all, 39 % of the screen.
        val pixel4 = keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f, numberRow = true)
        assertEquals(321f, pixel4.totalHeightDp, 0.5f)
    }

    @Test fun `in landscape the number row is never drawn`() {
        for ((h, w) in profiles) {
            val on = keyboardSizing(screenWidthDp = w, screenHeightDp = h, fontScale = 1f, numberRow = true)
            assertEquals("$w x $h", sizing(w, h), on)
        }
    }

    // iOS divides the grid by the page's own rows: 123 and #+= stretch their four into five rows' height.
    @Test fun `a four-row page under the number row stretches its rows to the grid`() {
        val on = keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f, numberRow = true)
        assertEquals(on.rowHeightDp, on.pageRowHeightDp(5), 0f)
        assertEquals(on.rowHeightDp * 5, on.pageRowHeightDp(4) * 4, 0.01f)
    }

    // #552: iOS's key margins (KeyPlaneGeometry.apple and Theme.makeiPhoneMetrics, dictus-ios
    // develop dcfd248), the same on every phone size.
    @Test fun `a key is drawn 5,5 dp in from its row upright, 4 dp turned`() {
        for ((w, h) in listOf(360f to 640f, 393f to 830f, 412f to 915f, 800f to 1280f)) {
            assertEquals("$w x $h upright", 5.5f, sizing(w, h).keyVerticalMarginDp, 0f)
            assertEquals("$w x $h turned", 4f, sizing(h, w).keyVerticalMarginDp, 0f)
        }
    }

    @Test fun `the five-row page keeps the theme's margin`() {
        val on = keyboardSizing(393f, 830f, 1f, numberRow = true)

        assertEquals("letters under the number row", 5.5f, on.keyVerticalMarginDp, 0f)
        assertEquals("123 and #+= under the number row", 5.5f, on.forPage(4).keyVerticalMarginDp, 0f)
        assertEquals("a five-row page turned", 3.5f, keyVerticalMarginDp(pageRows = 5, isLandscape = true), 0f)
        assertEquals("a four-row page turned", 4f, sizing(830f, 393f).forPage(4).keyVerticalMarginDp, 0f)
    }

    @Test fun `the margin leaves the row and the keyboard their height`() {
        for ((w, h) in listOf(393f to 830f, 830f to 393f)) {
            val s = sizing(w, h)
            assertTrue("$w x $h same object", s.forPage(4) === s)
            assertEquals("$w x $h", 52f + s.rowHeightDp * 4 + 4f, s.totalHeightDp, 0.01f)
        }
    }
}
