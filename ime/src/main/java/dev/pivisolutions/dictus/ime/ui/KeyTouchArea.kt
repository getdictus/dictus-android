package dev.pivisolutions.dictus.ime.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

/** Between two drawn keys of a row where no [KeyPlane] applies ([KeyboardSizing.keyGap]). */
internal val KEY_GAP = 4.dp

/** Between the screen edge and a row's first and last drawn key, likewise ([KeyboardSizing.sideInset]). */
internal val ROW_EDGE_PADDING = 2.dp

/**
 * Above and below a drawn key that sits outside the key grid, inside the height it is given
 * ([KeyButton]): the emoji search's mini keyboard. Its keys have no touch area past their drawing,
 * so a larger margin would take touch away from them; the grid's keys take their row's [KeyCell].
 */
internal val KEY_VERTICAL_MARGIN = 2.dp

/**
 * How far, in px, a key's touch area reaches past its drawn key on each side (#400).
 *
 * The touch areas of a page tile the key grid, as iOS's touch targets do
 * (`KeyPlaneGeometry.layout`, getdictus/dictus-ios develop): the gap between two keys and between
 * two rows is split at its middle, and a row's first and last key reach the screen edge. A tap
 * anywhere on the grid then types the key nearest to it instead of nothing. The bottom row
 * reaches down to the grid's bottom edge, where the navigation bar starts (#401), as iOS's last
 * row runs to the bottom of its grid; the bar's own buttons stay the system's. The top row reaches
 * the grid's top, so the gap above it (#557) types its keys, and a key's margin (#552) never shrinks
 * what it answers to.
 */
data class KeyTouchArea(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    companion object {
        /** Only the drawn key: the emoji picker's keys and the tests that build a key alone. */
        val NONE = KeyTouchArea(0, 0, 0, 0)
    }
}

/**
 * The touch area of the key at [keyIndex] of [keyCount] in a row laid out in [cell]: [sideInset]
 * from the grid's sides, [keyGap] between keys. A right-to-left [layoutDirection] mirrors the row:
 * its first key is at the right, so the start and end sides swap (#576).
 *
 * Computed on each padding and spacing rounded to px, the way the layout rounds them, so two
 * neighbours' halves add up to the gap exactly: one px less leaves a dead line, one more lets two
 * keys share it.
 */
internal fun keyTouchArea(
    density: Density,
    keyIndex: Int,
    keyCount: Int,
    cell: KeyCell,
    sideInset: Dp,
    keyGap: Dp,
    layoutDirection: LayoutDirection,
): KeyTouchArea =
    with(density) {
        val gap = keyGap.roundToPx()
        val edge = sideInset.roundToPx()
        val start = if (keyIndex == 0) edge else gap / 2
        val end = if (keyIndex == keyCount - 1) edge else gap - gap / 2
        val isRtl = layoutDirection == LayoutDirection.Rtl
        KeyTouchArea(
            left = if (isRtl) end else start,
            top = cell.topPx,
            right = if (isRtl) start else end,
            bottom = cell.bottomPx,
        )
    }

/**
 * Runs [gesture] on the drawn key grown by [area], and lays out and draws everything after this
 * modifier exactly where it was: the parent's layout and the key's drawing do not move.
 */
internal fun Modifier.touchArea(area: KeyTouchArea, gesture: Modifier): Modifier {
    val horizontal = area.left + area.right
    val vertical = area.top + area.bottom
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.offset(horizontal, vertical))
        layout(placeable.width - horizontal, placeable.height - vertical) {
            placeable.place(-area.left, -area.top)
        }
    }
        .then(gesture)
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.offset(-horizontal, -vertical))
            layout(placeable.width + horizontal, placeable.height + vertical) {
                placeable.place(area.left, area.top)
            }
        }
}
