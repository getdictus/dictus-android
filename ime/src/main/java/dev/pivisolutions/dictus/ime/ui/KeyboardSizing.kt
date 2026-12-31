package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.ui.LargeScreen

/**
 * The keyboard's height, from the screen it is on (#127).
 *
 * Everything is in dp, so the density is already applied: a 1080 px wide screen at 440 dpi and a
 * 720 px one at 294 dpi are both 393 dp wide and get the same keyboard.
 *
 * Rule, in order:
 * 1. A row is 13.5 % of the screen's narrow side: wider keys can be taller. A 393 dp phone gets
 *    53 dp rows, near iOS's 216 pt grid for four rows (KeyboardHeightProvider.swift,
 *    getdictus/dictus-ios develop).
 * 2. The keyboard (toolbar + rows) takes at most 40 % of the height in portrait and 50 % in
 *    landscape, as AOSP LatinIME caps its keyboard at 46 % without its suggestion strip
 *    (`config_max_keyboard_height`).
 * 3. A row is never under 40 dp (36 dp keys) nor over 64 dp. On a phone in landscape the floor
 *    wins: 216 dp, about 55 % of a 393 dp tall screen, close to iOS's 227 pt of 390 pt.
 *
 * The number row (#135), when the user asked for it, adds a fifth row of the same height: the
 * keyboard grows by one row and no key shrinks, as iOS asks its height provider for five rows
 * (KeyboardViewController.swift:979-999, getdictus/dictus-ios develop d526f3bf). Landscape never
 * draws it, as iOS (`drawsDigitRow`, KeyboardLayouts.swift:72-75): there the rows sit on the 40 dp
 * floor and a fifth would leave the app too little. The rule above is computed for four rows in
 * every case, so with the row off nothing changes.
 *
 * Tablets and open foldables (#365, [LargeScreen]): from a smallest width of 600 dp, a row is at
 * most [LargeScreen.KEYBOARD_MAX_ROW_HEIGHT_DP] instead of [MAX_ROW_HEIGHT_DP], and the toolbar and
 * keys are at most [LargeScreen.KEYBOARD_MAX_WIDTH_DP] wide, centred ([maxWidthDp]): keys capped at
 * a 60 dp column instead of 67 to 128 dp. Phones stay under 600 dp in both orientations and keep
 * the rule above to the bit.
 *
 * The toolbar stays 52 dp, as iOS. The navigation bar is not part of this height: the surface
 * adds its inset below the keys. The system font size scales the labels, not the keys, and only
 * up to [MAX_LABEL_FONT_SCALE] so a label never overflows its key.
 */
internal data class KeyboardSizing(
    val rowHeightDp: Float,
    val labelFontScale: Float,
    /** Whether the letter pages carry the number row (#135): asked for, and in portrait. */
    val drawsNumberRow: Boolean = false,
    /** The toolbar and keys at most this wide, centred; null on a phone: the whole width (#365). */
    val maxWidthDp: Int? = null,
    val isLandscape: Boolean = false,
    /**
     * Above and below a drawn key, inside its row (#552), on a page without a [plane]: two rows'
     * keys are twice this apart. It only draws the key smaller: the row keeps its height and the
     * key's touch area its whole row ([keyTouchArea]). The letter page's value; [forPage] gives
     * another page's.
     */
    val keyVerticalMarginDp: Float = keyVerticalMarginDp(if (drawsNumberRow) KEY_ROWS + 1 else KEY_ROWS, isLandscape),
    /**
     * Where a phone's four-row pages draw their keys (#557); null for the even grid: a large
     * screen, and through [forPage] the letters under the number row.
     */
    val plane: KeyPlane? = null,
) {
    /** The key grid's rows: four, five with the number row. */
    val keyRows: Int get() = if (drawsNumberRow) KEY_ROWS + 1 else KEY_ROWS

    /**
     * The key grid, and the emoji picker in its place: [keyRows] rows plus the grid's 2 + 2 dp.
     * The same on every page and in every state (#139), as iOS. A page with fewer rows than
     * [keyRows] (123 and #+= with the number row) sits at the grid's bottom with a [plane], and
     * stretches its rows to fill the grid without one ([pageRowHeightDp]).
     */
    val keyAreaHeightDp: Float get() = rowHeightDp * keyRows + KEY_AREA_PADDING_DP

    /**
     * The row height of a page of [pageRows] rows, as iOS divides the grid by the current page's
     * row count (`KeyboardView.sizeForItemAt`, KeyboardView.swift:1548): the even grid's rows, and
     * the popups' measure on every page. [rowHeightDp] itself whenever the page has [keyRows] rows,
     * so the letters, and every page with the row off, keep their height to the bit.
     */
    fun pageRowHeightDp(pageRows: Int): Float =
        if (pageRows == keyRows) rowHeightDp else rowHeightDp * keyRows / pageRows

    /**
     * The sizing of a page of [pageRows] rows: its row height ([pageRowHeightDp]), key margin
     * ([keyVerticalMarginDp]) and [plane]. This same object when all are the letter page's.
     */
    fun forPage(pageRows: Int): KeyboardSizing {
        val row = pageRowHeightDp(pageRows)
        val margin = keyVerticalMarginDp(pageRows, isLandscape)
        val pagePlane = plane.takeIf { pageRows == KeyPlane.ROWS }
        return if (row == rowHeightDp && margin == keyVerticalMarginDp && pagePlane == plane) {
            this
        } else {
            copy(rowHeightDp = row, keyVerticalMarginDp = margin, plane = pagePlane)
        }
    }

    /**
     * The rows of a page of [pageRows] rows, from the top: their touch cells tile the key grid,
     * its own 2 + 2 dp included, as iOS's. The even grid's rows round to px one by one, so the px
     * they are over or under the grid go above the first row, where a [plane] puts its own rest.
     */
    fun rowCells(pageRows: Int, density: Density): List<KeyCell> {
        val page = forPage(pageRows)
        page.plane?.let { return it.rowCells(keyAreaHeightDp, density) }
        return with(density) {
            val even = KeyCell.even(page.rowHeight.roundToPx(), page.keyVerticalMargin.roundToPx())
            val gridEdge = (KEY_AREA_PADDING_DP / 2).dp.roundToPx()
            val top = keyAreaHeight.roundToPx() - pageRows * even.heightPx - gridEdge
            List(pageRows) { row ->
                val above = if (row == 0) top else 0
                val below = if (row == pageRows - 1) gridEdge else 0
                even.copy(
                    heightPx = even.heightPx + above + below,
                    topPx = even.topPx + above,
                    bottomPx = even.bottomPx + below,
                )
            }
        }
    }

    val keyVerticalMargin: Dp get() = keyVerticalMarginDp.dp

    /** Between two drawn keys of a row. */
    val keyGap: Dp get() = plane?.keyGapDp?.dp ?: KEY_GAP

    /** Between the grid's side and a row's first and last drawn key. */
    val sideInset: Dp get() = plane?.sideInsetDp?.dp ?: ROW_EDGE_PADDING

    /** Toolbar plus key area, the same in every state (#139). */
    val totalHeightDp: Float get() = TOOLBAR_HEIGHT_DP + keyAreaHeightDp

    val rowHeight: Dp get() = rowHeightDp.dp
    val keyAreaHeight: Dp get() = keyAreaHeightDp.dp
    val totalHeight: Dp get() = totalHeightDp.dp
}

internal const val MIN_ROW_HEIGHT_DP = 40f
internal const val MAX_ROW_HEIGHT_DP = 64f
internal const val MAX_LABEL_FONT_SCALE = 1.3f

private const val KEY_ROWS = 4

/**
 * The margin above and below a drawn key on a page of [pageRows] rows of the even grid, where no
 * [KeyPlane] applies (getdictus/dictus-ios develop dcfd248):
 * - a four-row page (a large screen), half the gap between two rows of Apple's key plane
 *   (`KeyPlaneGeometry.apple`, rowPitch less keyHeight): 11 pt upright, so 5.5, and 8 pt turned,
 *   so 4;
 * - any other page (the letters under the number row, #135), the theme's margin, which iOS keeps
 *   where its key plane does not apply (`Theme.makeiPhoneMetrics`): 5.5 upright, 3.5 turned.
 */
internal fun keyVerticalMarginDp(pageRows: Int, isLandscape: Boolean): Float = when {
    !isLandscape -> 5.5f
    pageRows == KEY_ROWS -> 4f
    else -> 3.5f
}
private const val KEY_AREA_PADDING_DP = 4f
private const val TOOLBAR_HEIGHT_DP = 52f
private const val ROW_SHARE_OF_NARROW_SIDE = 0.135f
private const val MAX_SHARE_PORTRAIT = 0.40f
private const val MAX_SHARE_LANDSCAPE = 0.50f

internal fun keyboardSizing(
    screenWidthDp: Float,
    screenHeightDp: Float,
    fontScale: Float,
    numberRow: Boolean = false,
    // Configuration.smallestScreenWidthDp; tests may leave it to the screen's narrow side.
    smallestScreenWidthDp: Int = minOf(screenWidthDp, screenHeightDp).toInt(),
): KeyboardSizing {
    val isLandscape = screenWidthDp > screenHeightDp
    val isLarge = LargeScreen.isLarge(smallestScreenWidthDp)
    val maxRow = if (isLarge) LargeScreen.KEYBOARD_MAX_ROW_HEIGHT_DP else MAX_ROW_HEIGHT_DP
    val narrowSide = minOf(screenWidthDp, screenHeightDp)
    val preferredRow = ROW_SHARE_OF_NARROW_SIDE * narrowSide
    fun row(maxShare: Float, height: Float): Float {
        val cappedRow = (maxShare * height - TOOLBAR_HEIGHT_DP - KEY_AREA_PADDING_DP) / KEY_ROWS
        return minOf(preferredRow, cappedRow, maxRow).coerceAtLeast(MIN_ROW_HEIGHT_DP)
    }
    val uprightRow = row(MAX_SHARE_PORTRAIT, maxOf(screenWidthDp, screenHeightDp))
    val row = if (isLandscape) row(MAX_SHARE_LANDSCAPE, screenHeightDp) else uprightRow
    return KeyboardSizing(
        rowHeightDp = row,
        labelFontScale = minOf(fontScale, MAX_LABEL_FONT_SCALE),
        drawsNumberRow = numberRow && !isLandscape,
        maxWidthDp = LargeScreen.keyboardMaxWidthDp(smallestScreenWidthDp),
        isLandscape = isLandscape,
        // iOS has another table for the iPad: a large screen keeps the even grid.
        plane = if (isLarge) null else KeyPlane.forPhone(uprightRow * KEY_ROWS + KEY_AREA_PADDING_DP, isLandscape),
    )
}

/** Read by the keys, the emoji picker and the dictation screens; the IME root provides it. */
internal val LocalKeyboardSizing = staticCompositionLocalOf {
    // Previews and tests without a provider: the Pixel 4 in portrait.
    keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f)
}

/**
 * The sizing for the current configuration; the IME recreates its view on rotation. [numberRow]:
 * the user asked for the number row (#135); it is drawn in portrait only.
 */
@Composable
internal fun rememberKeyboardSizing(numberRow: Boolean = false): KeyboardSizing {
    val configuration = LocalConfiguration.current
    return remember(
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        configuration.smallestScreenWidthDp,
        configuration.fontScale,
        numberRow,
    ) {
        keyboardSizing(
            screenWidthDp = configuration.screenWidthDp.toFloat(),
            screenHeightDp = configuration.screenHeightDp.toFloat(),
            fontScale = configuration.fontScale,
            numberRow = numberRow,
            smallestScreenWidthDp = configuration.smallestScreenWidthDp,
        )
    }
}
