package dev.pivisolutions.dictus.ui.models

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.min

/** Rest positions of a downloaded model card: closed, or slid left over its Delete action. */
internal enum class CardSwipe { Closed, Open }

/** Width of the Delete action behind the card, and so the open anchor's distance. */
internal val DeleteRevealWidth = 80.dp

/** A release faster than this opens or closes the card whatever the distance (#311). */
private val FlingVelocity = 125.dp

/** Past the open anchor the card moves by this fraction of the finger's travel. */
private const val OVERSHOOT_RESISTANCE = 0.2f

// After a release: a slight bounce is allowed, the finger gave the card momentum.
private val ReleaseSpring = spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)

// Tap to close and Delete: nothing threw the card, so no bounce.
private val CloseSpring = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)

/**
 * Swipe state of a model card: anchors at 0 and -[DeleteRevealWidth], opens past half the
 * width or on a release faster than [FlingVelocity].
 *
 * WHY a decay that goes nowhere: [AnchoredDraggableState.settle] coasts with the decay when it
 * can reach the anchor, which stops dead on it, and in foundation 1.7 jumps straight to an
 * anchor at 0. A decay that projects less than a pixel makes every release take [ReleaseSpring],
 * seeded with the finger's velocity.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberCardSwipeState(): AnchoredDraggableState<CardSwipe> {
    val density = LocalDensity.current
    return remember(density) {
        AnchoredDraggableState(
            initialValue = CardSwipe.Closed,
            anchors = DraggableAnchors {
                CardSwipe.Closed at 0f
                CardSwipe.Open at -with(density) { DeleteRevealWidth.toPx() }
            },
            positionalThreshold = { distance -> distance * 0.5f },
            velocityThreshold = { with(density) { FlingVelocity.toPx() } },
            snapAnimationSpec = ReleaseSpring,
            decayAnimationSpec = exponentialDecay(frictionMultiplier = 1000f),
        )
    }
}

/** Slides the card back to closed without a bounce, for a tap rather than a release. */
@OptIn(ExperimentalFoundationApi::class)
internal suspend fun AnchoredDraggableState<CardSwipe>.close() {
    anchoredDrag(CardSwipe.Closed) { anchors, target ->
        animate(requireOffset(), anchors.positionOf(target), animationSpec = CloseSpring) { value, velocity ->
            dragTo(value, velocity)
        }
    }
}

/**
 * Rubber band past the open anchor: the drag the anchors cannot take moves the card by
 * [OVERSHOOT_RESISTANCE] of it, read from [overshoot] (px, never positive). Springs back on
 * release. Dragging right past the closed anchor stays a hard stop, as nothing is there.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class CardOvershoot : OverscrollEffect {
    var overshoot by mutableFloatStateOf(0f)
        private set

    private var springBack: Job? = null

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        springBack?.cancel()
        var dx = delta.x
        // Moving back right unwinds the stretch before the card leaves the open anchor
        if (overshoot < 0f && dx > 0f) {
            val unwind = min(dx, -overshoot / OVERSHOOT_RESISTANCE)
            overshoot = min(overshoot + unwind * OVERSHOOT_RESISTANCE, 0f)
            dx -= unwind
        }
        val leftover = dx - performScroll(Offset(dx, 0f)).x
        if (leftover < 0f) overshoot += leftover * OVERSHOOT_RESISTANCE
        return delta
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        coroutineScope {
            if (overshoot != 0f) {
                springBack = launch {
                    animate(overshoot, 0f, animationSpec = ReleaseSpring) { value, _ -> overshoot = value }
                }
            }
            performFling(velocity)
        }
    }

    override val isInProgress: Boolean get() = overshoot != 0f

    override val effectModifier: Modifier get() = Modifier
}
