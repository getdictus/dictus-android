package dev.pivisolutions.dictus.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry

/*
 * The NavHost's default transitions (enter, exit, popEnter, popExit), picked by [screenMotion].
 *
 * Only offsets and alpha animate. Slides move opaque screens and never change their alpha, and
 * the fade-through never shows two screens at once: nothing is translucent over another screen.
 * Compose scales every duration by the system animator scale, so « Supprimer les animations »
 * turns these into an instant switch with no code here.
 */

/**
 * One spring for every screen move: critically damped (no bounce), it settles in about 250 ms.
 * A spring keeps its velocity when interrupted, so a back press mid-transition turns it around
 * smoothly. The default spring of `slideIn*` (stiffness 400) took about 450 ms with a long tail.
 */
internal val ScreenSpring: FiniteAnimationSpec<IntOffset> = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMedium,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

// Material fade-through timings: 90 ms out, then 210 ms in.
private const val FADE_OUT_MILLIS = 90
private const val FADE_IN_MILLIS = 210

private val fadeThroughIn = fadeIn(tween(FADE_IN_MILLIS, delayMillis = FADE_OUT_MILLIS, easing = LinearOutSlowInEasing))
private val fadeThroughOut = fadeOut(tween(FADE_OUT_MILLIS, easing = FastOutLinearInEasing))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.motion(popping: Boolean): ScreenMotion =
    screenMotion(initialState.destination.route, targetState.destination.route, popping)

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.screenEnter(): EnterTransition =
    when (motion(popping = false)) {
        ScreenMotion.FADE_THROUGH -> fadeThroughIn
        ScreenMotion.SHEET -> slideInVertically(ScreenSpring) { it }
        ScreenMotion.PUSH -> slideInHorizontally(ScreenSpring) { it }
    }

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.screenExit(): ExitTransition =
    when (motion(popping = false)) {
        ScreenMotion.FADE_THROUGH -> fadeThroughOut
        // The screen under a sheet stays still and opaque until the sheet covers it.
        ScreenMotion.SHEET -> ExitTransition.KeepUntilTransitionsFinished
        // A quarter of the width only: the opaque screen coming in always covers the gap.
        ScreenMotion.PUSH -> slideOutHorizontally(ScreenSpring) { -it / 4 }
    }

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.screenPopEnter(): EnterTransition =
    when (motion(popping = true)) {
        ScreenMotion.FADE_THROUGH -> fadeThroughIn
        // Uncovered in place by the sheet going down; the NavHost draws the leaving screen on top.
        ScreenMotion.SHEET -> EnterTransition.None
        ScreenMotion.PUSH -> slideInHorizontally(ScreenSpring) { -it / 4 }
    }

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.screenPopExit(): ExitTransition =
    when (motion(popping = true)) {
        ScreenMotion.FADE_THROUGH -> fadeThroughOut
        ScreenMotion.SHEET -> slideOutVertically(ScreenSpring) { it }
        ScreenMotion.PUSH -> slideOutHorizontally(ScreenSpring) { it }
    }
