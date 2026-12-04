package dev.pivisolutions.dictus.ime.spatial

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * The light trail behind a swiping finger (#432, second part): the last [TAIL_MS] of its path,
 * which shortens behind the finger and fades when it lifts. After iOS `SwipeTrailView`
 * (getdictus/dictus-ios develop 48acfa2c, DictusKeyboard/Views/SwipeTrailView.swift, #948), itself
 * Hex's (MIT, Copyright (c) 2026 Christopher Langton).
 *
 * It keeps the path, in window pixels, and when each point came (ms of uptime); the key area
 * draws it (`KeyboardView`). Main thread only.
 */
class SwipeTrail {
    enum class Phase {
        /** Nothing drawn. */
        HIDDEN,
        /** A finger is swiping: the tail shortens every frame. */
        DRAWING,
        /** The finger lifted: the path stays as it was and fades out over [FADE_MS]. */
        FADING,
    }

    private class Point(val point: KeyPoint, val at: Long)

    private val points = ArrayList<Point>()
    private var fadeStart = 0L

    var phase by mutableStateOf(Phase.HIDDEN)
        private set

    /** Bumped on every change, so the drawing that reads it runs again. */
    var version by mutableIntStateOf(0)
        private set

    /** A swipe started: the trail shows its points so far, all as of [now]. */
    internal fun begin(start: List<KeyPoint>, now: Long) {
        points.clear()
        start.mapTo(points) { Point(it, now) }
        phase = Phase.DRAWING
        version++
    }

    /**
     * A point where the finger already was adds nothing: the lift repeats the last move, and after
     * a pause it would leave the fade a dot instead of the last stretch (iOS gets no lift point).
     */
    internal fun add(point: KeyPoint, now: Long) {
        if (phase != Phase.DRAWING || points.lastOrNull()?.point == point) return
        points.add(Point(point, now))
        version++
    }

    /** The finger lifted: the path as of [now] fades out. */
    internal fun fade(now: Long) {
        if (phase != Phase.DRAWING) return
        trim(now)
        if (points.size < 2) {
            clear()
            return
        }
        phase = Phase.FADING
        fadeStart = now
        version++
    }

    /** The touch was cancelled: the trail goes at once. */
    internal fun clear() {
        if (phase == Phase.HIDDEN) return
        points.clear()
        phase = Phase.HIDDEN
        version++
    }

    /** A frame at [now]: the tail shortens, or the fade goes on, and ends in [clear]. */
    fun tick(now: Long) {
        when (phase) {
            Phase.HIDDEN -> return
            Phase.DRAWING -> trim(now)
            Phase.FADING -> if (now - fadeStart >= FADE_MS) return clear()
        }
        version++
    }

    /** The points to join at [now]; empty when there is no line to draw (fewer than two). */
    internal fun path(now: Long): List<KeyPoint> {
        if (phase == Phase.DRAWING) trim(now)
        return if (points.size >= 2) points.map { it.point } else emptyList()
    }

    /** The trail's opacity at [now], 1 while the finger is down, down to 0 over the fade. */
    fun alpha(now: Long): Float = when (phase) {
        Phase.HIDDEN -> 0f
        Phase.DRAWING -> 1f
        Phase.FADING -> (1f - (now - fadeStart).toFloat() / FADE_MS).coerceIn(0f, 1f)
    }

    /**
     * Points older than the tail drop off behind the finger, down to its last stretch. The newest
     * point older than the tail stays, so the line still reaches back to [TAIL_MS] (iOS `redraw`).
     */
    private fun trim(now: Long) {
        val old = points.indexOfLast { it.at < now - TAIL_MS }
        val drop = minOf(old, points.size - 2)
        if (drop > 0) points.subList(0, drop).clear()
    }

    companion object {
        /** How much of the path shows behind the finger, iOS `tail` (0.45 s). */
        const val TAIL_MS = 450L
        /** iOS `fade`'s opacity animation (0.2 s). */
        const val FADE_MS = 200L
        /** iOS `width` (6 pt). */
        val WIDTH = 6.dp
    }
}

/** Null when the trail is off (its switch, or swipe typing's), outside the keyboard and in tests. */
val LocalSwipeTrail = staticCompositionLocalOf<SwipeTrail?> { null }
