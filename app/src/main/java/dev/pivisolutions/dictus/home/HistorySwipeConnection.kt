package dev.pivisolutions.dictus.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

/** Travel that opens history on release, actual or projected (iOS HomeView `swipeUpThreshold`). */
internal const val HISTORY_SWIPE_THRESHOLD_DP = 60f

/** Shortest drag a flick may start from (iOS HomeView `DragGesture(minimumDistance: 20)`). */
internal const val HISTORY_SWIPE_MIN_DRAG_DP = 20f

/**
 * How far a release velocity carries the drag, in seconds: UIScrollView's normal deceleration
 * (0.998 per ms) coasts v × 0.998 / (1 − 0.998) / 1000 ≈ v × 0.5 s. It stands in for SwiftUI's
 * `predictedEndTranslation`, whose formula Apple does not publish.
 */
internal const val HISTORY_SWIPE_PROJECTION_S = 0.499f

/**
 * Whether a released upward swipe opens history, as iOS HomeView decides it: the travel, or
 * the travel the release velocity projects, passes [HISTORY_SWIPE_THRESHOLD_DP]. A flick
 * shorter than [HISTORY_SWIPE_MIN_DRAG_DP] never opens it.
 *
 * @param upwardDragDp Upward travel the content did not take, in dp.
 * @param upwardVelocityDpPerS Release velocity, in dp/s, positive upward.
 */
internal fun opensHistory(upwardDragDp: Float, upwardVelocityDpPerS: Float): Boolean {
    if (upwardDragDp < HISTORY_SWIPE_MIN_DRAG_DP) return false
    val projected = upwardDragDp + upwardVelocityDpPerS.coerceAtLeast(0f) * HISTORY_SWIPE_PROJECTION_S
    return upwardDragDp > HISTORY_SWIPE_THRESHOLD_DP || projected > HISTORY_SWIPE_THRESHOLD_DP
}

/**
 * Opens history on an upward swipe the content does not take: anywhere when it fits the
 * screen, past the bottom once it has scrolled there. Any downward movement starts over.
 * The decision waits for the release, so a fast flick counts as well as a long drag.
 *
 * @param density Pixels per dp.
 */
internal class HistorySwipeConnection(
    private val density: Float,
    private val onOpenHistory: () -> Unit,
) : NestedScrollConnection {
    private var upwardDrag = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.y + available.y > 0f) upwardDrag = 0f else upwardDrag -= available.y
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (opensHistory(upwardDrag / density, -available.y / density)) onOpenHistory()
        upwardDrag = 0f
        return Velocity.Zero
    }
}
