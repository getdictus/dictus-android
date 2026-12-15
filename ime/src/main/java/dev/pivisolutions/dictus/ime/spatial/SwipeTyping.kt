package dev.pivisolutions.dictus.ime.spatial

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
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
 * It exists for the keyboard only while swipe typing is on (`SwipeTypingSettings.swipeTyping`,
 * debuggable builds for now): off, [LocalSwipeTyping] is null and the letter keys run as they did.
 *
 * WHY the letter key's own gesture feeds it rather than a handler over the whole grid: the key that
 * receives the touch-down already follows its finger off the key until lift (`KeyButton`), so the
 * swipe needs no second owner of the pointer and nothing changes for any other key. The stroke
 * lives in that gesture; this class keeps only the letter keys and the decoders. Main thread only.
 */
class SwipeTyping internal constructor(
    private val openModel: (language: String) -> TypingModel,
    private val background: Executor? = null,
    main: Executor? = null,
    /** German's capitals table for its model (`spatial/de.capitals`); null without one. */
    private val openCapitals: (model: TypingModel) -> GermanCapitals? = { null },
) {
    /** The letter keys a swipe is read against, registered by the keys while they are composed. */
    val keys = KeyTouches()

    /** The keyboard's language now ("fr", "en"); set by the service. */
    internal var language: () -> String = { "" }

    /** Whether the focused field takes swipes: one with suggestions (not a password, an address, a URL). */
    internal var allowsSwipes: () -> Boolean = { false }

    /** The text before the cursor, for the word before the swipe. */
    internal var contextBefore: () -> String? = { null }

    /**
     * The lexicon of the user's own words: the one-word phrases of the text replacements the
     * keyboard reads (#424). Read when a swipe starts, never while swipe typing is off.
     */
    internal var lexicon: () -> SwipeLexicon = { SwipeLexicon.EMPTY }

    /** A touch became a swipe: the bar makes room for its preview (iOS `swipeTypingDidBegin`). */
    internal var onSwipeBegan: () -> Unit = {}

    /**
     * What the path reads as so far, best first, lowercase as the model spells it, with the shift
     * as the touch went down (iOS `swipeTypingPreview`). Main thread, only while that swipe is down.
     */
    internal var onPreview: (readings: List<String>, shifted: Boolean, capsLock: Boolean) -> Unit = { _, _, _ -> }

    /**
     * A swipe ended without typing a word (a tap that slid, a path read as nothing, a cancelled
     * touch): the bar comes back (iOS `restoreBarAfterDroppedSwipe`).
     */
    internal var onDropped: () -> Unit = {}

    private val decoders = HashMap<String, SwipeDecoder?>()

    /** The own words each language's decoder reads now, to rebuild its extra words only when they change. */
    private val ownWordsRead = HashMap<String, List<String>>()

    // The preview decodes off the main thread and posts back to it. Created on the first preview,
    // so a keyboard with swipe typing off never touches either.
    private val previewExecutor by lazy { background ?: Dispatchers.Default.asExecutor() }
    private val mainExecutor by lazy {
        main ?: Handler(Looper.getMainLooper()).let { handler -> Executor { handler.post(it) } }
    }

    /** The swipe under way, if any. Main thread, like everything here but the preview's decode. */
    private var active: Stroke? = null

    /**
     * The language of the last swipe, for [written]: another language can activate while the
     * finger is down, and the word still goes in as the language that decoded it.
     */
    private var writtenLanguage: String? = null

    /** Bumped by every swipe's start and end, so a preview of an older one is dropped. */
    private var generation = 0
    private var previewInFlight = false
    private var lastPreviewAt = 0L

    /**
     * A letter touch's points so far, in window pixels, and when each came (ms of uptime). Once it
     * is a swipe, its points also go to [trail] (iOS `moved`), when the trail is on.
     */
    class Stroke internal constructor(
        internal val letter: String,
        internal val grid: KeyGrid,
        internal val decoder: SwipeDecoder,
        private val trail: SwipeTrail?,
        /** The language whose [decoder] reads it: its word is written in that language. */
        internal val language: String = "",
        /** The swipe typing it belongs to, for the preview; null in tests of the stroke alone. */
        private val owner: SwipeTyping? = null,
        internal val shifted: Boolean = false,
        internal val capsLock: Boolean = false,
    ) {
        internal val points = ArrayList<KeyPoint>()
        internal val times = ArrayList<Long>()

        /** The word before the swipe, read once when it starts: the text does not change under a finger. */
        internal var previousWord: String? = null

        /** Whether some point went far enough from the first for the touch to be a swipe. */
        var isSwipe = false
            private set

        internal fun add(point: KeyPoint, time: Long) {
            points.add(point)
            times.add(time)
            if (isSwipe) {
                trail?.add(point, time)
                owner?.schedulePreview(this)
            } else if (points.size > 1 && SwipeTypingText.isSwipe(points[0], point, grid.pitchX, grid.pitchY)) {
                isSwipe = true
                trail?.begin(points, time)
                owner?.began(this)
            }
        }

        /** The finger lifted: the trail fades. */
        internal fun lift() {
            if (isSwipe) trail?.fade(times.last())
        }

        /** The touch was cancelled (the keyboard went away, the key changed): the trail goes at once, nothing goes in. */
        internal fun cancel() {
            if (!isSwipe) return
            trail?.clear()
            owner?.cancelled(this)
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
     * Whether a touch on the key typing [output] may become a swipe: a letter, in a field that takes
     * swipes, in a language with a model. Read on touch-down, before [begin], to ask for the
     * touch's real samples (#479).
     */
    internal fun maySwipe(output: String): Boolean =
        output.singleOrNull()?.isLetter() == true && allowsSwipes() && language() in SwipeTypingText.LANGUAGES

    /**
     * A touch went down on the key typing [output], at [point] (window pixels) at [time]: the stroke
     * it may become, or null when no swipe can start here (not a letter, a field without
     * suggestions, a language without a model, the letters not on screen). [trail] draws it once
     * it is a swipe; null when the trail is off. [shifted] and [capsLock] are the keyboard's at
     * touch-down, for the preview's casing.
     */
    internal fun begin(
        output: String,
        point: KeyPoint?,
        time: Long,
        trail: SwipeTrail? = null,
        shifted: Boolean = false,
        capsLock: Boolean = false,
    ): Stroke? {
        val letter = output.singleOrNull()?.takeIf(Char::isLetter) ?: return null
        if (point == null || !allowsSwipes()) return null
        val grid = keys.grid() ?: return null
        val language = language()
        val decoder = decoder(language) ?: return null
        return Stroke(letter.lowercase(), grid, decoder, trail, language, this, shifted, capsLock).also { it.add(point, time) }
    }

    /** [stroke] became a swipe (iOS `moved`, on its first sample past the reach). */
    private fun began(stroke: Stroke) {
        syncOwnWords(stroke.decoder)
        active = stroke
        writtenLanguage = stroke.language
        generation++
        lastPreviewAt = 0L
        stroke.previousWord = SwipeTypingText.previousWord(contextBefore())
        onSwipeBegan()
        schedulePreview(stroke)
    }

    /**
     * Reads the path so far off the main thread, at most every [PREVIEW_INTERVAL_MS] and one at a
     * time, and shows its best words while the swipe is still the same one (iOS `schedulePreview`).
     * The decode on lift does not wait for it: a preview that comes back after the lift is dropped.
     */
    private fun schedulePreview(stroke: Stroke) {
        if (active !== stroke || previewInFlight || stroke.points.size < 3) return
        val now = stroke.times.last()
        if (now - lastPreviewAt < PREVIEW_INTERVAL_MS) return
        previewInFlight = true
        lastPreviewAt = now
        val ticket = generation
        val points = ArrayList(stroke.points)
        val times = seconds(stroke.times)
        val previous = stroke.previousWord
        previewExecutor.execute {
            val readings = try {
                SwipeTypingText.unique(stroke.decoder.decode(points, times, stroke.grid, previous, limit = PREVIEW_READINGS).map { it.text })
            } catch (error: RuntimeException) {
                Timber.w(error, "Swipe preview failed")
                emptyList()
            }
            mainExecutor.execute {
                previewInFlight = false
                if (generation == ticket && active === stroke) onPreview(readings, stroke.shifted, stroke.capsLock)
            }
        }
    }

    /** The swipe's touch was cancelled: nothing goes in (iOS `cancelAll`). */
    private fun cancelled(stroke: Stroke) {
        if (active !== stroke) return
        active = null
        generation++
        onDropped()
    }

    /** The swipe's finger lifted: decodes it, on the main thread, so no key tapped after the lift lands before the word. */
    internal fun end(stroke: Stroke): End {
        if (active === stroke) active = null
        writtenLanguage = stroke.language
        generation++
        stroke.lift()
        val started = System.nanoTime()
        val times = seconds(stroke.times)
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
        if (end !is End.Word) onDropped()
        return end
    }

    /** [times] (ms of uptime) as seconds from the first, as the decoder reads them. */
    private fun seconds(times: List<Long>): DoubleArray {
        val first = times.first()
        return DoubleArray(times.size) { (times[it] - first) / 1000.0 }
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

    /**
     * Gives [decoder] the user's own words as they are now (iOS `syncOwnWords`,
     * SwipeTypingController.swift:152-163): the lexicon's words, the curated names and the
     * language's brands. Rebuilt only when the list changed; the words go in only where the model
     * lacks them, so a swipe of a dictionary word is ranked against the same words as before.
     *
     * Android keeps no usage count of a learned word, so the adopted learned words iOS adds here are
     * not read (#432 PR 6: an open decision).
     */
    private fun syncOwnWords(decoder: SwipeDecoder) {
        val language = decoder.model.language
        val words = SwipeOwnWords.words(emptyMap(), lexicon().lowercasedWords, SwipeBrands.names(language))
        if (ownWordsRead[language] == words) return
        ownWordsRead[language] = words
        decoder.extraWords = extraWords(language, decoder.model, words)
    }

    /**
     * What [language]'s decoder reads beside its model: English's contractions (Google Books splits
     * "don't", so the model barely has them; iOS `SwipeTypingController.init`), then [own] words.
     */
    private fun extraWords(language: String, model: TypingModel, own: List<String>) = SwipeDecoder.ExtraWords().apply {
        if (language == "en") add(SwipeExtraWords.englishContractions, { SwipeDecoder.CONTRACTION_COST }, model, contractions = true)
        SwipeOwnWords.add(own, this, model)
    }

    /**
     * [readings] as the user writes them, in the language of the last swipe, after [before] (the text
     * before the cursor): a lexicon word or a curated name in its casing, unless the swipe model knows the word (iOS
     * `ownWordsWritten`, which asks tap typing's dictionary), then in German a noun with its capital
     * (iOS `nounsCapitalised`, DictusKeyboardBridge+SwipeTyping.swift:223-230). Brands come back from
     * the decoder in their casing already.
     *
     * [wait]: whether to wait for German's table while it is still being read. The word typed on
     * lift waits; the preview, shown many times while the finger moves, does not, and goes without
     * the capital until the table is in.
     */
    internal fun written(readings: List<String>, before: String?, wait: Boolean = true): List<String> {
        val lexicon = lexicon()
        val language = writtenLanguage ?: language()
        val model = decoders[language]?.model
        val own = readings.map { reading ->
            SwipeOwnWords.written(
                reading,
                lexiconDecision = { word -> lexicon.decision(word) { model != null && model.index(it.lowercase()) >= 0 } },
                learned = { null },
            )
        }
        val capitals = if (language == "de" && model != null) germanCapitals(model, wait) else null
        return capitals?.written(own, before) ?: own
    }

    /**
     * German's table, read once, off the main thread, from the moment the German model opens (the
     * first touch on a German letter key with swipe typing on), and kept. WHY not on first use as
     * iOS does (`SpatialAutocorrect.capitals(for:)`): parsing its 48,481 lines took 540 ms on the
     * main thread of the x86_64 emulator's debug build, a frozen keyboard at the first German lift;
     * read while the finger moves, it is usually ready when it lifts.
     */
    private var capitals: FutureTask<GermanCapitals?>? = null

    private fun readCapitals(model: TypingModel) {
        if (capitals != null) return
        val task = FutureTask {
            val started = System.nanoTime()
            openCapitals(model).also {
                Timber.d("German capitals: %s in %d ms", if (it != null) "loaded" else "missing", (System.nanoTime() - started) / 1_000_000)
            }
        }
        capitals = task
        (background ?: Dispatchers.IO.asExecutor()).execute(task)
    }

    /** German's table, waiting for it if it is still being read and [wait]; null without one, or not read yet. */
    private fun germanCapitals(model: TypingModel, wait: Boolean): GermanCapitals? {
        readCapitals(model)
        val task = capitals ?: return null
        if (!task.isDone) {
            if (!wait) return null
            val started = System.nanoTime()
            val table = runCatching { task.get() }.getOrNull()
            Timber.d("German capitals: waited %d ms", (System.nanoTime() - started) / 1_000_000)
            return table
        }
        return runCatching { task.get() }.getOrNull()
    }

    /** The decoder for [language], its model opened on first use; null without a model. */
    private fun decoder(language: String): SwipeDecoder? = decoders.getOrPut(language) {
        if (language !in SwipeTypingText.LANGUAGES) return@getOrPut null
        try {
            SwipeDecoder(openModel(language)).apply {
                extraWords = extraWords(language, model, emptyList())
                Timber.d("Swipe decoder model loaded: %s", language)
                if (language == "de") readCapitals(model)
            }
        } catch (error: Exception) {
            Timber.w(error, "Swipe decoder model not loaded: %s", language)
            null
        }
    }
}

/** Hex's preview cadence: at most one decode every 70 ms while the finger moves (iOS `previewInterval`). */
internal const val PREVIEW_INTERVAL_MS = 70L

/** How many readings a preview decodes: the bar shows the first (iOS `limit: 3`). */
private const val PREVIEW_READINGS = 3

/** Null when swipe typing is off, outside the keyboard and in tests: the letter keys then never swipe. */
val LocalSwipeTyping = staticCompositionLocalOf<SwipeTyping?> { null }
