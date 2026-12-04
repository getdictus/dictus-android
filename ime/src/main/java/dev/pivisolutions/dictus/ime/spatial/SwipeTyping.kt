package dev.pivisolutions.dictus.ime.spatial

import androidx.compose.runtime.staticCompositionLocalOf
import timber.log.Timber

/**
 * Swipe typing (#432, first part): slide from a letter through the letters of a word and lift, and
 * the word goes in. After iOS `SwipeTypingController` (getdictus/dictus-ios develop 48acfa2c,
 * DictusKeyboard/TouchHandling/SwipeTypingController.swift, #948), itself after Hex's
 * `SwipeTyping` (MIT, Copyright (c) 2026 Christopher Langton).
 *
 * A touch on a letter key becomes a swipe once it travels more than [SwipeTypingText.SWIPE_REACH]
 * key units from where it went down: the key no longer types, and on lift the best reading goes in.
 * A stroke that comes back to its key without going further than a tap that slid types its key.
 * Taps, holds for accents and short slides keep working as before.
 *
 * It exists for the keyboard only while its debug switch is on (`PreferenceKeys.DEBUG_SWIPE_TYPING`,
 * debuggable builds): off, [LocalSwipeTyping] is null and the letter keys run as they did.
 *
 * WHY the letter key's own gesture feeds it rather than a handler over the whole grid: the key that
 * receives the touch-down already follows its finger off the key until lift (`KeyButton`), so the
 * swipe needs no second owner of the pointer and nothing changes for any other key. The stroke
 * lives in that gesture; this class keeps only the letter keys and the decoders. Main thread only.
 */
class SwipeTyping internal constructor(private val openModel: (language: String) -> TypingModel) {
    /** The letter keys a swipe is read against, registered by the keys while they are composed. */
    val keys = KeyTouches()

    /** The keyboard's language now ("fr", "en"); set by the service. */
    internal var language: () -> String = { "" }

    /** Whether the focused field takes swipes: one with suggestions (not a password, an address, a URL). */
    internal var allowsSwipes: () -> Boolean = { false }

    /** The text before the cursor, for the word before the swipe. */
    internal var contextBefore: () -> String? = { null }

    private val decoders = HashMap<String, SwipeDecoder?>()

    /**
     * A letter touch's points so far, in window pixels, and when each came (ms of uptime). Once it
     * is a swipe, its points also go to [trail] (iOS `moved`), when the trail is on.
     */
    class Stroke internal constructor(
        internal val letter: String,
        internal val grid: KeyGrid,
        internal val decoder: SwipeDecoder,
        private val trail: SwipeTrail?,
    ) {
        internal val points = ArrayList<KeyPoint>()
        internal val times = ArrayList<Long>()

        /** Whether some point went far enough from the first for the touch to be a swipe. */
        var isSwipe = false
            private set

        internal fun add(point: KeyPoint, time: Long) {
            points.add(point)
            times.add(time)
            if (isSwipe) {
                trail?.add(point, time)
            } else if (points.size > 1 && SwipeTypingText.isSwipe(points[0], point, grid.pitchX, grid.pitchY)) {
                isSwipe = true
                trail?.begin(points, time)
            }
        }

        /** The finger lifted: the trail fades. */
        internal fun lift() {
            if (isSwipe) trail?.fade(times.last())
        }

        /** The touch was cancelled (the keyboard went away, the key changed): the trail goes at once. */
        internal fun cancel() {
            if (isSwipe) trail?.clear()
        }
    }

    /** What a swipe's lift does. */
    sealed interface End {
        /** The word goes in: the best of [readings], lowercase as the model spells them, best first. */
        data class Word(val readings: List<String>) : End {
            val word: String get() = readings.first()
        }
        /** A tap that slid: the key goes in as a tap's would. */
        data object Tap : End
        /** It read as nothing: nothing goes in. */
        data object None : End
    }

    /**
     * A touch went down on the key typing [output], at [point] (window pixels) at [time]: the stroke
     * it may become, or null when no swipe can start here (not a letter, a field without
     * suggestions, a language without a model, the letters not on screen). [trail] draws it once
     * it is a swipe; null when the trail is off.
     */
    internal fun begin(output: String, point: KeyPoint?, time: Long, trail: SwipeTrail? = null): Stroke? {
        val letter = output.singleOrNull()?.takeIf(Char::isLetter) ?: return null
        if (point == null || !allowsSwipes()) return null
        val grid = keys.grid() ?: return null
        val decoder = decoder(language()) ?: return null
        return Stroke(letter.lowercase(), grid, decoder, trail).also { it.add(point, time) }
    }

    /** The swipe's finger lifted: decodes it, on the main thread, so no key tapped after the lift lands before the word. */
    internal fun end(stroke: Stroke): End {
        stroke.lift()
        val started = System.nanoTime()
        val first = stroke.times.first()
        val times = DoubleArray(stroke.times.size) { (stroke.times[it] - first) / 1000.0 }
        val before = contextBefore()
        val readings = SwipeTypingText.unique(
            stroke.decoder.decode(stroke.points, times, stroke.grid, SwipeTypingText.previousWord(before), limit = 8).map { it.text },
        )
        val decodeMs = (System.nanoTime() - started) / 1_000_000
        val best = readings.firstOrNull()
        val end = when {
            slidTap(stroke, best) -> End.Tap
            best == null -> End.None
            else -> End.Word(readings)
        }
        // Counts only, never the word.
        Timber.d(
            "Swipe ended: points=%d decodeMs=%d readings=%d outcome=%s",
            stroke.points.size, decodeMs, readings.size, end.javaClass.simpleName,
        )
        return end
    }

    /**
     * A swipe that came back to the key it went down on without going more than a tap that slid:
     * the decoder reads no word of one letter, so "a" dragged a little would read "as". Its key goes
     * in as a tap's would, unless the best reading starts and ends on that key ("pop").
     */
    private fun slidTap(stroke: Stroke, best: String?): Boolean {
        val last = stroke.points.lastOrNull() ?: return false
        if (!SwipeTypingText.staysNearStart(stroke.points, stroke.grid.pitchX, stroke.grid.pitchY)) return false
        if (nearestLetter(stroke.grid, last) != stroke.letter) return false
        return best == null || !SwipeTypingText.startsAndEndsWith(best, stroke.letter)
    }

    private fun nearestLetter(grid: KeyGrid, point: KeyPoint): String? =
        grid.centres.minByOrNull { (_, centre) ->
            val dx = (centre.x - point.x) / grid.pitchX
            val dy = (centre.y - point.y) / grid.pitchY
            dx * dx + dy * dy
        }?.key?.toString()

    /** The decoder for [language], its model opened on first use; null without a model. */
    private fun decoder(language: String): SwipeDecoder? = decoders.getOrPut(language) {
        if (language !in SwipeTypingText.LANGUAGES) return@getOrPut null
        try {
            SwipeDecoder(openModel(language))
        } catch (error: Exception) {
            Timber.w(error, "Swipe decoder model not loaded: %s", language)
            null
        }
    }
}

/** Null when swipe typing is off, outside the keyboard and in tests: the letter keys then never swipe. */
val LocalSwipeTyping = staticCompositionLocalOf<SwipeTyping?> { null }
