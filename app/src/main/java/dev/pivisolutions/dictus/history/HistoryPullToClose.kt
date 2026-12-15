package dev.pivisolutions.dictus.history

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

/** Pull that closes History on release, whatever the speed. */
internal const val HISTORY_CLOSE_DISTANCE_DP = 96f

/** Shortest pull a flick may close History from. */
internal const val HISTORY_CLOSE_FLICK_MIN_DP = 24f

/** Downward release speed that turns a short pull into a flick. */
internal const val HISTORY_CLOSE_FLICK_VELOCITY_DP_PER_S = 1000f

/**
 * Whether a released downward pull closes History: past [HISTORY_CLOSE_DISTANCE_DP], or past
 * [HISTORY_CLOSE_FLICK_MIN_DP] with a release faster than [HISTORY_CLOSE_FLICK_VELOCITY_DP_PER_S].
 *
 * @param pullDp Downward travel the content did not take, in dp.
 * @param downwardVelocityDpPerS Release velocity, in dp/s, positive downward.
 */
internal fun closesHistory(pullDp: Float, downwardVelocityDpPerS: Float): Boolean =
    pullDp > HISTORY_CLOSE_DISTANCE_DP ||
        (pullDp > HISTORY_CLOSE_FLICK_MIN_DP && downwardVelocityDpPerS > HISTORY_CLOSE_FLICK_VELOCITY_DP_PER_S)

/**
 * Closes History on a downward pull, decided on release as the iOS sheet decides its swipe
 * down: a long pull, or a short flick. A finger held past the threshold closes nothing until
 * it lifts. Any upward move starts over.
 *
 * As a [NestedScrollConnection] it counts the downward drag the list leaves once at its top,
 * and only observes: the list stays the sole consumer of the scroll. The states without a list
 * call [drag] and [release] from a `draggable`.
 *
 * @param density Pixels per dp.
 */
internal class HistoryPullToClose(
    private val density: Float,
    private val onClose: () -> Unit,
) : NestedScrollConnection {
    private var downwardPull = 0f

    /** The finger moved by [delta] px, positive downward, over content that does not scroll. */
    fun drag(delta: Float) {
        downwardPull = if (delta < 0f) 0f else downwardPull + delta
    }

    /** The finger lifted at [velocity] px/s, positive downward. */
    fun release(velocity: Float) {
        if (closesHistory(downwardPull / density, velocity / density)) onClose()
        downwardPull = 0f
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.y + available.y < 0f) downwardPull = 0f else downwardPull += available.y
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        release(available.y)
        return Velocity.Zero
    }
}
