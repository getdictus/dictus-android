package dev.pivisolutions.dictus.ime.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/**
 * The three iPhone sizes Apple's key plane differs on, ported from `KeyPlaneSizeClass`
 * (getdictus/dictus-ios develop 63e2b59a, DictusCore/KeyPlaneGeometry.swift:20-33).
 */
internal enum class KeyPlaneSizeClass {
    /** The iPhone SE. */
    SMALL,

    /** iPhone 16e to 17 Pro. */
    STANDARD,

    /** Air, Plus, Pro Max. */
    LARGE;

    companion object {
        /** Apple's rows on a standard iPhone need this much: 3 x 54 + 43 + 3 pt. */
        private const val STANDARD_MIN_GRID_DP = 208f

        /** Midway between the two grids iOS has upright: 216 pt (standard) and 224 pt (Pro Max). */
        private const val LARGE_MIN_GRID_DP = 220f

        /**
         * The class of a phone whose four-row grid is [uprightGridDp] tall held upright.
         *
         * WHY the grid and not the screen's longer side, as iOS: Android phones of one width share
         * one keyboard whatever their length, and before Android 15 the reported length leaves out
         * the system bars, so one phone could change class with its Android version.
         */
        fun forGrid(uprightGridDp: Float): KeyPlaneSizeClass = when {
            uprightGridDp < STANDARD_MIN_GRID_DP -> SMALL
            uprightGridDp < LARGE_MIN_GRID_DP -> STANDARD
            else -> LARGE
        }
    }
}

/**
 * Where a phone's four rows of keys sit in the key grid (#557), ported from iOS's
 * `KeyPlaneGeometry`: laid out from the grid's bottom, what is left of its height above the first
 * row. So the outer gaps are not even: a Pixel 4 has 8 dp above its first row and 3 dp below its last.
 */
internal data class KeyPlane(
    val keyHeightDp: Float,
    /** From the top of one row's keys to the top of the next row's. */
    val rowPitchDp: Float,
    /** From the last row's keys down to the grid's bottom. */
    val bottomInsetDp: Float,
    /** From the grid's side to a row's first and last key. */
    val sideInsetDp: Float,
    /** Between two keys of a row. */
    val keyGapDp: Float,
) {
    /**
     * The rows' touch cells and the keys drawn in them, from the top, in a grid [gridDp] tall, as
     * iOS's `layout`: the border between two rows is midway between their keys, the first cell
     * reaches the grid's top and the last its bottom. The cells add up to the grid to the px, and
     * every row draws the same key height and gap.
     */
    fun rowCells(gridDp: Float, density: Density): List<KeyCell> = with(density) {
        val key = keyHeightDp.dp.roundToPx()
        val pitch = rowPitchDp.dp.roundToPx()
        val gap = pitch - key
        val below = gap / 2
        val above = gap - below
        val bottom = bottomInsetDp.dp.roundToPx()
        val last = KeyCell(above + key + bottom, above, bottom, gap)
        val middle = KeyCell(pitch, above, below, gap)
        val firstHeight = gridDp.dp.roundToPx() - (ROWS - 2) * pitch - last.heightPx
        val first = KeyCell(firstHeight, firstHeight - key - below, below, gap)
        listOf(first) + List(ROWS - 2) { middle } + last
    }

    companion object {
        /** The rows this plane describes: a page with another count keeps the even grid, as iOS. */
        const val ROWS = 4

        /** Apple's key plane, `KeyPlaneGeometry.apple` (KeyPlaneGeometry.swift:112-126), pt as dp. */
        fun apple(sizeClass: KeyPlaneSizeClass, isLandscape: Boolean): KeyPlane = when {
            !isLandscape -> when (sizeClass) {
                KeyPlaneSizeClass.SMALL -> KeyPlane(42f, 54f, 4f, sideInsetDp = 6.5f, keyGapDp = 6f)
                KeyPlaneSizeClass.STANDARD -> KeyPlane(43f, 54f, 3f, sideInsetDp = 6.5f, keyGapDp = 6f)
                KeyPlaneSizeClass.LARGE -> KeyPlane(45f, 56f, 5.5f, sideInsetDp = 6.5f, keyGapDp = 6f)
            }
            sizeClass == KeyPlaneSizeClass.SMALL -> KeyPlane(32f, 40f, 4f, sideInsetDp = 72f, keyGapDp = 6f)
            else -> KeyPlane(82f / 3, 106f / 3, 4f, sideInsetDp = 4f, keyGapDp = 6f)
        }

        /**
         * The plane of a phone whose four-row grid is [uprightGridDp] tall held upright.
         *
         * Upright, every iPhone's row pitch is a quarter of its grid (54 of 216 pt, 56 of 224), and
         * Android's grid follows the screen: the pitch stays a quarter of it, the gaps are Apple's
         * and the key takes the difference. Turned, Apple's values as they are, as on iOS.
         */
        fun forPhone(uprightGridDp: Float, isLandscape: Boolean): KeyPlane {
            val apple = apple(KeyPlaneSizeClass.forGrid(uprightGridDp), isLandscape)
            if (isLandscape) return apple
            val pitch = uprightGridDp / ROWS
            return apple.copy(rowPitchDp = pitch, keyHeightDp = pitch - (apple.rowPitchDp - apple.keyHeightDp))
        }
    }
}

/**
 * One row's touch cell and the key drawn in it, in px: the key sits [topPx] and [bottomPx] in from
 * the cell's edges. Two rows' keys are [rowGapPx] apart, which is also how far a key's popup sits
 * above it.
 */
data class KeyCell(val heightPx: Int, val topPx: Int, val bottomPx: Int, val rowGapPx: Int) {
    /** From one row's keys to the next row's. */
    val rowPitchPx: Int get() = heightPx - topPx - bottomPx + rowGapPx

    companion object {
        /** A cell with the same margin above and below its key. */
        internal fun even(heightPx: Int, marginPx: Int) = KeyCell(heightPx, marginPx, marginPx, 2 * marginPx)
    }
}
