package dev.pivisolutions.dictus.ime.ui

import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.ime.spatial.LocalSwipeTrail
import dev.pivisolutions.dictus.ime.spatial.SwipeTrail
import kotlinx.coroutines.flow.collectLatest

/**
 * Draws [LocalSwipeTrail] over the key area it modifies (#432), as iOS adds `SwipeTrailView` over
 * the keyboard view: a [SwipeTrail.WIDTH] line, round, white at 50 % on the dark keyboard and the
 * accent at 42 % on the light one (iOS `strokeColor`). While the trail is off this is [Modifier]
 * itself: nothing is laid out, drawn or ticked.
 *
 * WHY a frame loop while the trail shows: the tail shortens behind a finger that holds still, and
 * the fade runs with no touch at all, as iOS's display link. It stops when the trail is hidden.
 */
@Composable
internal fun swipeTrailModifier(): Modifier {
    val trail = LocalSwipeTrail.current ?: return Modifier
    val color = if (MaterialTheme.colorScheme.background == DictusColors.Background) {
        Color.White.copy(alpha = 0.5f)
    } else {
        DictusColors.Accent.copy(alpha = 0.42f)
    }
    // The trail is in window pixels, the drawing in the key area's.
    val origin = remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(trail) {
        snapshotFlow { trail.phase != SwipeTrail.Phase.HIDDEN }.collectLatest { showing ->
            if (showing) while (true) withFrameMillis { trail.tick(SystemClock.uptimeMillis()) }
        }
    }
    return Modifier
        .onGloballyPositioned { origin.value = it.positionInWindow() }
        .drawWithContent {
            drawContent()
            // Read so that every change of the trail draws again.
            trail.version
            val now = SystemClock.uptimeMillis()
            val points = trail.path(now)
            if (points.isEmpty()) return@drawWithContent
            val (left, top) = origin.value
            val path = Path().apply {
                moveTo(points[0].x.toFloat() - left, points[0].y.toFloat() - top)
                for (i in 1 until points.size) lineTo(points[i].x.toFloat() - left, points[i].y.toFloat() - top)
            }
            drawPath(
                path,
                color,
                alpha = trail.alpha(now),
                style = Stroke(width = SwipeTrail.WIDTH.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
}
