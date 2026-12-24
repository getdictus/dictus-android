package dev.pivisolutions.dictus.ime.ui

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS's key plane on Android's grids (#557): the gaps of getdictus/dictus-ios develop 63e2b59a,
 * KeyPlaneGeometry.swift, in a grid whose height does not change.
 */
class KeyPlaneTest {
    /** A page in dp: above the first row, between two rows, below the last, and a drawn key's height. */
    private data class Gaps(val top: Float, val between: Float, val bottom: Float, val keyHeight: Float)

    private fun sizing(width: Float, height: Float, numberRow: Boolean = false) =
        keyboardSizing(screenWidthDp = width, screenHeightDp = height, fontScale = 1f, numberRow = numberRow)

    private fun gaps(cells: List<KeyCell>, density: Float): Gaps {
        val first = cells.first()
        return Gaps(
            top = first.topPx / density,
            between = (first.bottomPx + cells[1].topPx) / density,
            bottom = cells.last().bottomPx / density,
            keyHeight = (first.heightPx - first.topPx - first.bottomPx) / density,
        )
    }

    private fun assertGaps(expected: Gaps, sizing: KeyboardSizing, pageRows: Int = 4) {
        // Fine enough that rounding to px does not show.
        val fine = 100f
        assertClose(expected, gaps(sizing.rowCells(pageRows, Density(fine)), fine))
    }

    private fun assertClose(expected: Gaps, actual: Gaps) {
        assertEquals("top of $actual", expected.top, actual.top, 0.06f)
        assertEquals("between of $actual", expected.between, actual.between, 0.06f)
        assertEquals("bottom of $actual", expected.bottom, actual.bottom, 0.06f)
        assertEquals("key height of $actual", expected.keyHeight, actual.keyHeight, 0.06f)
    }

    // The numbers of iOS's KeyPlaneGeometryTests, on the grids of its KeyboardHeightProvider.
    @Test fun `on iOS's own grids the rows sit where iOS puts them`() {
        fun apple(sizeClass: KeyPlaneSizeClass, isLandscape: Boolean, grid: Float) =
            gaps(KeyPlane.apple(sizeClass, isLandscape).rowCells(grid, Density(100f)), 100f)

        assertClose(Gaps(8f, 12f, 4f, 42f), apple(KeyPlaneSizeClass.SMALL, false, 216f))
        assertClose(Gaps(8f, 11f, 3f, 43f), apple(KeyPlaneSizeClass.STANDARD, false, 216f))
        assertClose(Gaps(5.5f, 11f, 5.5f, 45f), apple(KeyPlaneSizeClass.LARGE, false, 224f))
        assertClose(Gaps(19f, 8f, 4f, 32f), apple(KeyPlaneSizeClass.SMALL, true, 175f))
        assertClose(Gaps(37.67f, 8f, 4f, 27.33f), apple(KeyPlaneSizeClass.STANDARD, true, 175f))
        assertClose(Gaps(37.67f, 8f, 4f, 27.33f), apple(KeyPlaneSizeClass.LARGE, true, 175f))
    }

    @Test fun `upright, each size keeps iOS's gaps and the key takes the rest`() {
        assertGaps(Gaps(top = 8f, between = 12f, bottom = 4f, keyHeight = 37.6f), sizing(360f, 640f))
        assertGaps(Gaps(top = 8f, between = 12f, bottom = 4f, keyHeight = 37.6f), sizing(360f, 800f))
        assertGaps(Gaps(top = 8f, between = 11f, bottom = 3f, keyHeight = 43.05f), sizing(393f, 830f))
        assertGaps(Gaps(top = 5.5f, between = 11f, bottom = 5.5f, keyHeight = 45.62f), sizing(412f, 915f))
    }

    @Test fun `turned, iOS's keys sit on the grid's bottom and the rest is above them`() {
        assertGaps(Gaps(top = 8f, between = 8f, bottom = 4f, keyHeight = 32f), sizing(640f, 360f))
        assertGaps(Gaps(top = 26.67f, between = 8f, bottom = 4f, keyHeight = 27.33f), sizing(830f, 393f))
        assertGaps(Gaps(top = 26.67f, between = 8f, bottom = 4f, keyHeight = 27.33f), sizing(915f, 412f))
    }

    @Test fun `the sides and the gap between keys are iOS's`() {
        for ((w, h) in listOf(360f to 640f, 393f to 830f, 412f to 915f)) {
            assertEquals("$w x $h", 6.5f, sizing(w, h).sideInset.value, 0f)
            assertEquals("$w x $h", 6f, sizing(w, h).keyGap.value, 0f)
        }
        assertEquals(72f, sizing(640f, 360f).sideInset.value, 0f)
        assertEquals(4f, sizing(830f, 393f).sideInset.value, 0f)
        assertEquals(4f, sizing(915f, 412f).sideInset.value, 0f)
    }

    // The class follows the keyboard, so the system bars Android leaves out of the screen's length
    // before Android 15 do not change it.
    @Test fun `phones of one width share a class`() {
        assertEquals(sizing(411f, 914f).plane, sizing(411f, 830f).plane)
        assertEquals(sizing(360f, 800f).plane, sizing(360f, 640f).plane)
        assertEquals(sizing(830f, 393f).plane, sizing(740f, 393f).plane)
    }

    @Test fun `the cells tile the grid to the px at every density`() {
        val screens = listOf(320f to 480f, 360f to 640f, 384f to 800f, 393f to 830f, 412f to 915f, 480f to 960f, 341f to 740f)
        for ((w, h) in screens + screens.map { it.second to it.first }) {
            for (scale in listOf(1f, 1.5f, 2f, 2.625f, 2.75f, 3.5f, 4f)) {
                val density = Density(scale)
                val s = sizing(w, h)
                val cells = s.rowCells(4, density)
                val name = "$w x $h at $scale: $cells"
                assertEquals(name, with(density) { s.keyAreaHeight.roundToPx() }, cells.sumOf { it.heightPx })
                assertEquals(name, 1, cells.map { it.heightPx - it.topPx - it.bottomPx }.distinct().size)
                for ((upper, lower) in cells.zipWithNext()) {
                    assertEquals(name, upper.rowGapPx, upper.bottomPx + lower.topPx)
                }
                assertTrue(name, cells.all { it.topPx >= 0 && it.bottomPx >= 0 && it.heightPx > it.topPx + it.bottomPx })
            }
        }
    }

    // A row's height rounds to px once per row there, and the grid once (#576 review).
    @Test fun `the even grid's cells tile the grid to the px too`() {
        val phones = listOf(320f to 480f, 360f to 640f, 384f to 800f, 393f to 830f, 412f to 915f, 480f to 960f)
        val large = listOf(673f to 841f, 800f to 1280f, 841f to 673f, 1280f to 800f)
        val sizings = phones.map { (w, h) -> sizing(w, h, numberRow = true) } +
            large.flatMap { (w, h) -> listOf(sizing(w, h), sizing(w, h, numberRow = true)) }
        for (s in sizings) {
            for (scale in listOf(1f, 1.5f, 2f, 2.625f, 2.75f, 3.5f, 4f)) {
                val density = Density(scale)
                for (pageRows in setOf(4, s.keyRows)) {
                    val cells = s.rowCells(pageRows, density)
                    val name = "$pageRows rows of $s at $scale: $cells"
                    assertEquals(name, with(density) { s.keyAreaHeight.roundToPx() }, cells.sumOf { it.heightPx })
                    assertEquals(name, 1, cells.map { it.heightPx - it.topPx - it.bottomPx }.distinct().size)
                    assertTrue(name, cells.all { it.topPx >= 0 && it.bottomPx >= 0 })
                }
            }
        }
    }

    @Test fun `with the number row the letters keep the even grid`() {
        val on = sizing(393f, 830f, numberRow = true)

        assertNull(on.forPage(5).plane)
        assertEquals(4f, on.forPage(5).keyGap.value, 0f)
        assertEquals(2f, on.forPage(5).sideInset.value, 0f)
        assertGaps(Gaps(top = 7.5f, between = 11f, bottom = 7.5f, keyHeight = on.rowHeightDp - 11f), on, pageRows = 5)
    }

    // iOS lays 123 out from the bottom of the five-row grid: its rows are where they are without
    // the number row.
    @Test fun `with the number row on, 123 sits at the grid's bottom`() {
        val off = sizing(393f, 830f)
        val on = sizing(393f, 830f, numberRow = true)

        assertGaps(Gaps(top = 8f + on.rowHeightDp, between = 11f, bottom = 3f, keyHeight = 43.05f), on, pageRows = 4)
        assertEquals(off.rowCells(4, Density(2.75f)).drop(1), on.rowCells(4, Density(2.75f)).drop(1))
    }

    @Test fun `a large screen keeps the even grid`() {
        for ((w, h) in listOf(673f to 841f, 800f to 1280f)) {
            assertNull(sizing(w, h).plane)
            assertGaps(Gaps(top = 7.5f, between = 11f, bottom = 7.5f, keyHeight = 43f), sizing(w, h))
            assertGaps(Gaps(top = 6f, between = 8f, bottom = 6f, keyHeight = 46f), sizing(h, w))
        }
    }
}
