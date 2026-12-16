package dev.pivisolutions.dictus.history

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange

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
 * call [drag] from a `draggable`. [closeOnLift] calls [release] when the finger lifts.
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
        reset()
    }

    /** A new touch, or one that was cancelled: nothing pulled yet. */
    fun reset() {
        downwardPull = 0f
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.y + available.y < 0f) downwardPull = 0f else downwardPull += available.y
        return Offset.Zero
    }
}

/**
 * Calls [HistoryPullToClose.release] when the finger lifts, with the finger's own velocity.
 * Not `onPreFling` nor `onDragStopped`: the list's stretch overscroll absorbs a downward fling
 * at its top before `onPreFling` sees it, and `draggable` reports a cancelled touch as a stop
 * at zero velocity.
 *
 * Observes on the initial pass, before the content, and consumes nothing. A cancelled touch
 * reaches it as an up that Compose has already consumed: it ends the gesture without a decision.
 */
internal fun Modifier.closeOnLift(pull: HistoryPullToClose): Modifier = pointerInput(pull) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        pull.reset()
        val velocity = VelocityTracker().apply { addPointerInputChange(down) }
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                .firstOrNull { it.id == down.id } ?: break
            velocity.addPointerInputChange(change)
            if (!change.pressed) {
                if (change.isConsumed) pull.reset() else pull.release(velocity.calculateVelocity().y)
                break
            }
        }
    }
}
