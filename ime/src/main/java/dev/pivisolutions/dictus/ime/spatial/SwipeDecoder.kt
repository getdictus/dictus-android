// Ported from iOS `SwipeDecoder` (getdictus/dictus-ios develop 48acfa2c,
// DictusCore/Sources/DictusCore/SpatialDecoder/SwipeDecoder.swift, #948), itself ported from Hex
// (github.com/anomalyco/hex@b3a95517b7039e53591d640b5b461c2a62e35348,
// ios/HEXShared/FullKeyboard/SwipeDecoder.swift), MIT, Copyright (c) 2026 Christopher Langton
// (#432).
//
// Kept as iOS has it: the candidate filters, the location, shape and turn-and-pause costs, the
// word model's weight and every parameter, and the extra words (`ExtraWords`, English's
// contractions since #432's fifth part; the user's own words come with a later part). Left out:
// the never-suggest hook, empty on iOS too.
package dev.pivisolutions.dictus.ime.spatial

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Reads a finger's path across the letter keys as a word (swipe typing, #432).
 *
 * A shape-matching decoder after SHARK2 (Kristensson and Zhai, 2004), written for Hex:
 * 1. The path is resampled to evenly spaced points in key pitches, so a slip of half a key counts
 *    the same either way.
 * 2. Words come from the typing model's sorted word list: those starting on a key near where the
 *    finger went down are one range of it per letter. Of those, only words ending on a key near
 *    where it lifted, with every key near the path and an ideal path (the polyline through their
 *    keys' centres) about as long, are scored.
 * 3. Each is scored on where its ideal path runs against the gesture (a quick point-by-point pass,
 *    then dynamic time warping for the best few), on its shape alone, and on how near the finger
 *    went down and lifted to its first and last keys;
 * 4. the best few also on how their keys account for where the finger turned and slowed: a
 *    straight stroke runs over the letters between its ends, so only a pause on r tells "tired"
 *    from "tied";
 * 5. and weighed with the model's cost of the word after the word before.
 *
 * WHY no state: a swipe is decoded once, when the finger lifts. Everything it needs lives in that
 * call and is freed when it returns; the model stays in its read-only mapping.
 */
internal class SwipeDecoder(val model: TypingModel, val parameters: Parameters = Parameters()) {

    /** Hex's tuning, kept as iOS keeps it. Distances are in key pitches. */
    data class Parameters(
        /** Points the gesture and each word's ideal path are resampled to. */
        val samples: Int = 32,
        /** Keys this many pitches from where the finger went down (lifted) may start (end) the word. */
        val startRadius: Double = 1.6,
        val endRadius: Double = 2.1,
        val maxStartKeys: Int = 4,
        val maxEndKeys: Int = 8,
        /** Every key of a word passes at most this far from the path. */
        val nearRadius: Double = 1.5,
        /** How much shorter or longer than the gesture a word's ideal path may be. */
        val minLengthRatio: Double = 0.4,
        val maxLengthRatio: Double = 1.8,
        /** How far from its first and last keys a finger goes down and lifts: most within the first spread, [stray] within the second. */
        val startSigma: Double = 0.3,
        val endSigma: Double = 0.3,
        val startStraySigma: Double = 0.8,
        val endStraySigma: Double = 0.9,
        val stray: Double = 0.25,
        /** Nats per mean squared pitch between the paths, and between their shapes. */
        val locationWeight: Double = 30.0,
        val shapeWeight: Double = 60.0,
        /** Weight of the word model's cost, -ln P(word | word before). */
        val lmWeight: Double = 1.0,
        /** Words of the quick pass the aligned pass scores again. */
        val shortlist: Int = 80,
        /** Past this many words, only the likeliest by nearness and frequency get the quick pass. */
        val prefilter: Int = 1500,
        /** How far (a share of the samples) the aligned pass may run ahead or behind. */
        val band: Double = 0.1,
        /** The shortest path read as a swipe. */
        val minimumLength: Double = 0.6,
        /**
         * A contraction ("I'm") whose first word ("I") never follows the word before in the model's
         * pairs costs this much more: those first words follow thousands of words, so a missing pair
         * is evidence against it ("with us in", not "with us I'm").
         */
        val contractionMissingPair: Double = 3.0,
        /** The path is read for turns and pauses every this many pitches. */
        val evidenceStep: Double = 0.1,
        /** A turn: the change of direction over this much path each side, none under [turnFrom] degrees, full from [turnFull]. */
        val turnWindow: Double = 0.2,
        val turnFrom: Double = 35.0,
        val turnFull: Double = 120.0,
        /** A pause: time per pitch over this much path each side against the median, none under [dwellFrom] times it, full from [dwellFull]. */
        val dwellWindow: Double = 0.1,
        val dwellFrom: Double = 1.3,
        val dwellFull: Double = 4.0,
        /** Weaker turns and pauses are ignored; of two nearer than [evidenceSpacing] only the stronger counts; none within [evidenceGuard] of an end. */
        val evidenceFloor: Double = 0.1,
        val evidenceSpacing: Double = 0.8,
        val evidenceGuard: Double = 0.7,
        /** How far a key may lie from the turn or pause it accounts for: a spread, and the farthest. */
        val evidenceSigma: Double = 0.35,
        val evidenceReach: Double = 1.4,
        /** Nats for a full turn or pause no key accounts for, a key gone straight through with no pause, a key turned at with none. */
        val unexplainedCost: Double = 6.0,
        val straightKeyCost: Double = 2.5,
        val cornerKeyCost: Double = 2.0,
        /** A key the word turns at by less than this (degrees) is one it goes straight through. */
        val straightAngle: Double = 20.0,
    ) {
        /** -ln of a point landing [squared] (pitches²) from a key's centre, under the two spreads' mixture; 0 at the centre. */
        fun cost(squared: Double, sigma: Double, strayingSigma: Double): Double {
            val near = (1 - stray) / (sigma * sigma)
            val far = stray / (strayingSigma * strayingSigma)
            val density = near * exp(-squared / (2 * sigma * sigma)) + far * exp(-squared / (2 * strayingSigma * strayingSigma))
            return ln((near + far) / max(density, java.lang.Double.MIN_NORMAL))
        }
    }

    data class Candidate(val text: String, val cost: Double)

    /**
     * Words read beside the model's, each with its own cost (-ln P(word)): words the model lacks or
     * barely counts, such as English contractions (Google Books splits "don't" into "do n't", so its
     * "don't" is as rare as "tom"), and later the user's own words (iOS `ExtraWords`).
     */
    class ExtraWords {
        internal val codes = ArrayList<ByteArray>()
        val texts = ArrayList<String>()
        internal val costs = ArrayList<Double>()
        /** The model's index of the same word, for its pairs; -1 when it lacks it. */
        internal val modelIndex = ArrayList<Int>()
        /** A contraction's first word in the model ("i" for "I'm", "do" for "don't"); -1 for other words. */
        internal val heads = ArrayList<Int>()

        val size: Int get() = texts.size

        /**
         * [words] as you'd see them ("I'm", "don't"), each at [cost]; a word with a letter the model
         * lacks is left out, and a repeat once. With [contractions], each is weighed after the word
         * before as its first word is.
         */
        fun add(words: List<String>, cost: (String) -> Double, model: TypingModel, contractions: Boolean = false) {
            val seen = codes.mapTo(HashSet()) { it.toList() }
            for (word in words) {
                val lower = word.lowercase()
                if (word.length < 2) continue
                val encoded = model.encode(lower) ?: continue
                if (!seen.add(encoded.toList())) continue
                codes.add(encoded)
                texts.add(word)
                costs.add(cost(word))
                modelIndex.add(model.index(lower))
                heads.add(if (contractions) head(lower)?.let(model::index) ?: -1 else -1)
            }
        }

        companion object {
            /** A contraction's first word: "do" for "don't", "i" for "I'm". */
            fun head(contraction: String): String? {
                if (contraction.endsWith("n't")) return contraction.dropLast(3)
                val apostrophe = contraction.indexOf('\'')
                return if (apostrophe < 0) null else contraction.substring(0, apostrophe)
            }
        }
    }

    /** The extra words and the model's words they also have, which are read only as extra words. */
    private class Extras(val words: ExtraWords) {
        val modelIndices: Set<Int> = words.modelIndex.filterTo(HashSet()) { it >= 0 }
    }

    /**
     * Swapped whole, never changed in place: a preview decoding off the main thread while the next
     * swipe's own words come in reads the words it started with (each [decode] reads this once).
     */
    @Volatile private var extras = Extras(ExtraWords())

    /** The extra words; an [ExtraWords] is filled before it is set here, and not changed after. */
    var extraWords: ExtraWords
        get() = extras.words
        set(value) {
            extras = Extras(value)
        }

    /**
     * The likeliest words for a swipe along [path] (the touch's points, first to last, in the
     * keys' coordinates), best first; empty when it can't be read as one. [times] (each point's
     * time in seconds) show where the finger paused; without them only its turns count.
     */
    fun decode(path: List<KeyPoint>, times: DoubleArray?, keys: KeyGrid, previous: String?, limit: Int = 4): List<Candidate> {
        val p = parameters
        if (keys.pitchX <= 0 || keys.pitchY <= 0 || path.size < 2 || limit <= 0 || p.samples < 4) return emptyList()
        val grid = Letters(keys, model)
        if (grid.count !in 2..64) return emptyList()
        val gesture = Gesture.of(path, times, keys.pitchX, keys.pitchY, p) ?: return emptyList()
        if (gesture.length < p.minimumLength) return emptyList()
        val raw = gesture.raw
        val extra = extras

        // 1. The keys the word may start and end on, and how near the path passes each key.
        val near = DoubleArray(grid.count) { distanceToPolyline(grid.x[it], grid.y[it], raw.x, raw.y, raw.size) }
        val startCost = DoubleArray(grid.count) { Double.POSITIVE_INFINITY }
        val endCost = DoubleArray(grid.count) { Double.POSITIVE_INFINITY }
        val starts = nearest(grid, raw.x[0], raw.y[0], p.startRadius, p.maxStartKeys)
        for ((k, squared) in starts) startCost[k] = p.cost(squared, p.startSigma, p.startStraySigma)
        var endMask = 0L
        for ((k, squared) in nearest(grid, raw.x[raw.size - 1], raw.y[raw.size - 1], p.endRadius, p.maxEndKeys)) {
            endCost[k] = p.cost(squared, p.endSigma, p.endStraySigma)
            endMask = endMask or (1L shl k)
        }
        if (starts.isEmpty() || endMask == 0L) return emptyList()

        // 2. Words that start on a start key, end on an end key, keep near the path and are about
        // as long: their keys (repeats run together, apostrophes left out). An id is a model
        // word's index, or -1 - n for extra word n.
        val words = IntBuffer()
        val offsets = IntBuffer().apply { add(0) }
        val lengths = DoubleBuffer()
        val sequence = IntBuffer()
        // Mean squared distance of each word's keys from the path, for the prefilter.
        val nearness = DoubleBuffer()
        val scratch = IntArray(MAX_KEYS)
        val codes = ByteArray(MAX_WORD)
        fun consider(count: Int, id: Int) {
            var j = count - 1
            while (j > 0 && grid.keyOfCode[codes[j].toInt() and 255] == SKIP) j--
            if (j <= 0) return
            val endKey = grid.keyOfCode[codes[j].toInt() and 255]
            if (endKey < 0 || endMask and (1L shl endKey) == 0L) return
            var keysUsed = 0
            var last = -1
            var length = 0.0
            var squares = 0.0
            for (i in 0 until count) {
                val k = grid.keyOfCode[codes[i].toInt() and 255]
                if (k == SKIP || k == last) continue
                if (k < 0 || keysUsed >= scratch.size || near[k] > p.nearRadius) return
                if (last >= 0) length += distance(grid.x[last], grid.y[last], grid.x[k], grid.y[k])
                squares += near[k] * near[k]
                scratch[keysUsed++] = k
                last = k
            }
            if (keysUsed < 2 || !startCost[scratch[0]].isFinite()) return
            val ratio = length / gesture.length
            if (ratio < p.minLengthRatio || ratio > p.maxLengthRatio) return
            for (i in 0 until keysUsed) sequence.add(scratch[i])
            words.add(id)
            lengths.add(length)
            offsets.add(sequence.size)
            nearness.add(squares / keysUsed)
        }
        for ((s, _) in starts) {
            for (code in grid.codesOfKey[s]) {
                val range = model.child(0, model.words, 0, code)
                if (range == 0L) continue
                for (i in (range ushr 32).toInt() until range.toInt()) {
                    if (i !in extra.modelIndices) consider(model.codes(i, codes), i)
                }
            }
        }
        for (n in 0 until extra.words.size) {
            val word = extra.words.codes[n]
            if (word.size > codes.size) continue
            word.copyInto(codes)
            consider(word.size, -1 - n)
        }
        if (words.size == 0) return emptyList()

        // 3. A quick point-by-point pass over them all, then the aligned pass for the best.
        val n = p.samples
        val template = Points(n)
        val vertices = Points(MAX_KEYS)
        val rows = Rows(n)
        val evidenceRows = Rows(gesture.evidence.size + 1)
        fun spatial(c: Int, aligned: Boolean): Double {
            val from = offsets[c]
            val to = offsets[c + 1]
            for (v in from until to) {
                vertices.x[v - from] = grid.x[sequence[v]]
                vertices.y[v - from] = grid.y[sequence[v]]
            }
            resample(vertices, to - from, lengths[c], template)
            val location = if (aligned) {
                warpedDistance(gesture.points, template, max(1, (p.band * n).toInt()), rows)
            } else {
                meanSquaredDistance(gesture.points, template)
            }
            val shape = shapeDistance(gesture.shape, template)
            val evidence = if (aligned) evidenceCost(vertices, to - from, gesture, p, evidenceRows) else 0.0
            return startCost[sequence[from]] + endCost[sequence[to - 1]] +
                p.locationWeight * location + p.shapeWeight * shape + evidence
        }
        var pool = (0 until words.size).toList()
        if (pool.size > p.prefilter) {
            val rough = DoubleArray(words.size) { c ->
                startCost[sequence[offsets[c]]] + endCost[sequence[offsets[c + 1] - 1]] +
                    p.locationWeight * nearness[c] + p.lmWeight * lmCost(words[c], -1, extra.words)
            }
            pool = pool.sortedBy { rough[it] }.take(p.prefilter)
        }
        val quick = pool.map { c -> c to spatial(c, aligned = false) + p.lmWeight * lmCost(words[c], -1, extra.words) }
            .sortedBy { it.second }

        val previousWord = previous?.let { model.index(it.lowercase()) } ?: -1
        val scored = quick.take(max(limit, p.shortlist)).map { (c, _) ->
            val word = words[c]
            word to spatial(c, aligned = true) + p.lmWeight * lmCost(word, previousWord, extra.words)
        }.sortedBy { it.second }
        return scored.take(limit).map { (word, cost) ->
            Candidate(if (word >= 0) model.text(word) else extra.words.texts[-1 - word], cost)
        }
    }

    /**
     * -ln P(word | previous) with stupid backoff (0.92) to the unigram, as spatial autocorrect's;
     * an extra word's own cost when lower (iOS `lmCost`).
     */
    private fun lmCost(id: Int, previous: Int, extraWords: ExtraWords): Double {
        if (id >= 0) return model.languageCost(previous, id)
        val n = -1 - id
        var own = 0.92 + extraWords.costs[n]
        // A contraction is as much likelier after the word before as its first word is.
        val head = extraWords.heads[n]
        if (head >= 0 && previous >= 0) {
            val alone = 0.92 + model.unigramCost(head)
            own += (model.pairCost(previous, head) ?: (alone + parameters.contractionMissingPair)) - alone
        }
        val index = extraWords.modelIndex[n]
        return if (index >= 0) min(own, model.languageCost(previous, index)) else own
    }

    /** A list of points as two coordinate arrays, reused across candidates. */
    class Points(capacity: Int) {
        val x = DoubleArray(capacity)
        val y = DoubleArray(capacity)
        val size get() = x.size
    }

    /** Two rows of a dynamic programme, swapped after each row. */
    private class Rows(size: Int) {
        var previous = DoubleArray(size)
        var current = DoubleArray(size)
        fun swap() {
            val t = previous
            previous = current
            current = t
        }
    }

    /**
     * The layout's letter keys in pitches, and which key types each of the model's letters: its
     * own, else its unaccented letter's (é on e); the apostrophe has none and is skipped.
     */
    private class Letters(keys: KeyGrid, model: TypingModel) {
        val count: Int
        val x: DoubleArray
        val y: DoubleArray
        val keyOfCode = IntArray(model.alphabet + 1) { MISSING }
        val codesOfKey: Array<MutableList<Int>>

        init {
            val sorted = keys.centres.entries.sortedBy { it.key }
            count = sorted.size
            x = DoubleArray(count) { sorted[it].value.x / keys.pitchX }
            y = DoubleArray(count) { sorted[it].value.y / keys.pitchY }
            val index = HashMap<Char, Int>()
            sorted.forEachIndexed { i, entry -> index[entry.key] = i }
            codesOfKey = Array(count) { mutableListOf() }
            for (code in 1..model.alphabet) {
                if (code == model.apostrophe) {
                    keyOfCode[code] = SKIP
                    continue
                }
                val key = index[model.character(code)] ?: index[model.character(model.bases[code])] ?: continue
                if (key >= MAX_KEYS) continue
                keyOfCode[code] = key
                codesOfKey[key].add(code)
            }
        }
    }

    /** The finger's path in pitches without repeated points, resampled, its shape, and where it turned or paused. */
    private class Gesture(
        val raw: Points,
        val length: Double,
        val points: Points,
        val shape: Points,
        val evidence: List<Evidence>,
        /** Whether the path's times showed where it paused: without them a key gone straight through can't show itself. */
        val timed: Boolean,
    ) {
        companion object {
            fun of(path: List<KeyPoint>, times: DoubleArray?, pitchX: Double, pitchY: Double, p: Parameters): Gesture? {
                val stamps = if (times?.size == path.size) times else null
                val xs = ArrayList<Double>(path.size)
                val ys = ArrayList<Double>(path.size)
                val kept = ArrayList<Double>(path.size)
                var length = 0.0
                for ((i, point) in path.withIndex()) {
                    val vx = point.x / pitchX
                    val vy = point.y / pitchY
                    if (xs.isNotEmpty()) {
                        val step = distance(xs.last(), ys.last(), vx, vy)
                        if (step <= 1e-4) continue
                        length += step
                    }
                    xs.add(vx)
                    ys.add(vy)
                    // A still finger sends no points: the time it stayed goes to the next one's step.
                    if (stamps != null) kept.add(max(stamps[i], kept.lastOrNull() ?: stamps[i]))
                }
                if (xs.size < 2 || length <= 0) return null
                val raw = Points(xs.size)
                for (i in xs.indices) {
                    raw.x[i] = xs[i]
                    raw.y[i] = ys[i]
                }
                val points = Points(p.samples)
                resample(raw, raw.size, length, points)
                val duration = (kept.lastOrNull() ?: 0.0) - (kept.firstOrNull() ?: 0.0)
                val timed = duration > 0.02
                val evidence = evidence(raw, if (timed) kept.toDoubleArray() else null, length, p)
                return Gesture(raw, length, points, normalized(points), evidence, timed)
            }
        }
    }

    /** A point where the finger turned or slowed: a key it meant, most likely. [strength] is 0 to 1. */
    data class Evidence(val x: Double, val y: Double, val strength: Double)

    private class IntBuffer {
        private var data = IntArray(256)
        var size = 0
            private set
        fun add(value: Int) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = value
        }
        operator fun get(i: Int) = data[i]
    }

    private class DoubleBuffer {
        private var data = DoubleArray(256)
        private var size = 0
        fun add(value: Double) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = value
        }
        operator fun get(i: Int) = data[i]
    }

    internal companion object {
        /**
         * The cost (-ln P) of a common English contraction ("isn't", "we're"), about a word ranked
         * 1,500th: Google Books splits contractions ("do n't"), so the model's counts for them are
         * far too low (iOS `contractionCost`).
         */
        const val CONTRACTION_COST = 7.5

        /** The cost of one of the user's own words, about a word ranked 20,000th (iOS `ownWordCost`, Hex's). */
        const val OWN_WORD_COST = 11.0

        private const val SKIP = -1
        private const val MISSING = -2
        /** At most this many keys per layout and per word: a key set is one 64-bit mask. */
        private const val MAX_KEYS = 64
        /** Longer than any word of the models. */
        private const val MAX_WORD = 256

        /**
         * The path's turns and pauses, in order along it: the path is read every `evidenceStep`
         * pitches; a point scores by how sharply the path turns there and how long the finger took
         * over it against the rest of the swipe; the strongest points at least `evidenceSpacing`
         * apart, away from the ends, count.
         */
        fun evidence(raw: Points, times: DoubleArray?, length: Double, p: Parameters): List<Evidence> {
            val count = (length / p.evidenceStep).toInt() + 1
            if (count < 5) return emptyList()
            val points = Points(count)
            resample(raw, raw.size, length, points)
            val step = length / (count - 1)
            val score = DoubleArray(count)
            val k = max(1, (p.turnWindow / step).roundToInt())
            if (count > 2 * k) {
                for (i in k until count - k) {
                    val ax = points.x[i] - points.x[i - k]
                    val ay = points.y[i] - points.y[i - k]
                    val bx = points.x[i + k] - points.x[i]
                    val by = points.y[i + k] - points.y[i]
                    val angle = atan2(abs(ax * by - ay * bx), ax * bx + ay * by) * 180 / Math.PI
                    score[i] = min(1.0, max(0.0, (angle - p.turnFrom) / (p.turnFull - p.turnFrom)))
                }
            }
            val guard = kotlin.math.ceil(p.evidenceGuard / step).toInt()
            if (count <= 2 * guard + 1) return emptyList()
            if (times != null) {
                // The time at each point read, from the raw points' times along the path.
                val at = DoubleArray(count)
                var segment = 0
                var walked = 0.0
                var span = distance(raw.x[0], raw.y[0], raw.x[1], raw.y[1])
                for (i in 0 until count) {
                    val target = step * i
                    while (walked + span < target && segment < raw.size - 2) {
                        walked += span
                        segment++
                        span = distance(raw.x[segment], raw.y[segment], raw.x[segment + 1], raw.y[segment + 1])
                    }
                    val t = if (span > 0) min(1.0, max(0.0, (target - walked) / span)) else 0.0
                    at[i] = times[segment] + t * (times[min(segment + 1, raw.size - 1)] - times[segment])
                }
                val w = max(1, (p.dwellWindow / step).roundToInt())
                val perPitch = DoubleArray(count) { i ->
                    val lo = max(0, i - w)
                    val hi = min(count - 1, i + w)
                    (at[hi] - at[lo]) / (step * (hi - lo))
                }
                val middle = perPitch.copyOfRange(guard, count - guard).sorted()
                val median = middle[middle.size / 2]
                if (median > 0) {
                    val from = ln(p.dwellFrom)
                    val full = ln(p.dwellFull)
                    for (i in guard until count - guard) {
                        if (perPitch[i] <= 0) continue
                        val dwell = min(1.0, max(0.0, (ln(perPitch[i] / median) - from) / (full - from)))
                        score[i] = max(score[i], dwell)
                    }
                }
            }
            // The strongest first, each keeping its neighbours within the spacing out.
            val spacing = max(1, (p.evidenceSpacing / step).roundToInt())
            val order = (guard until count - guard).filter { score[it] >= p.evidenceFloor }
                .sortedWith(compareByDescending<Int> { score[it] }.thenBy { it })
            val taken = ArrayList<Int>()
            for (i in order) if (taken.all { abs(it - i) >= spacing }) taken.add(i)
            return taken.sorted().map { Evidence(points.x[it], points.y[it], score[it]) }
        }

        /**
         * Nats for how well a word's keys (the first [m] of [keys], in pitches) account for the
         * path's turns and pauses, in order: an edit distance where a key accounts for the turns or
         * pauses near it, a turn or pause no key accounts for costs by its strength, and a key with
         * none costs `cornerKeyCost` where the word turns, `straightKeyCost` where it goes straight
         * on (and the path's times would have shown a pause). The first and last keys cost nothing
         * without one.
         */
        private fun evidenceCost(keys: Points, m: Int, gesture: Gesture, p: Parameters, rows: Rows): Double {
            val evidence = gesture.evidence
            val n = evidence.size
            if (m < 2) return 0.0
            val reach = p.evidenceReach * p.evidenceReach
            val spread = 2 * p.evidenceSigma * p.evidenceSigma
            val straight = cos(p.straightAngle * Math.PI / 180)
            fun missing(i: Int): Double {
                if (i <= 0 || i >= m - 1) return 0.0
                val ax = keys.x[i] - keys.x[i - 1]
                val ay = keys.y[i] - keys.y[i - 1]
                val bx = keys.x[i + 1] - keys.x[i]
                val by = keys.y[i + 1] - keys.y[i]
                val la = sqrt(ax * ax + ay * ay)
                val lb = sqrt(bx * bx + by * by)
                if (la <= 1e-6 || lb <= 1e-6) return 0.0
                val goesStraight = (ax * bx + ay * by) / (la * lb) >= straight
                return if (goesStraight) (if (gesture.timed) p.straightKeyCost else 0.0) else p.cornerKeyCost
            }
            fun accounts(i: Int, j: Int): Double {
                val d = squared(keys.x[i], keys.y[i], evidence[j].x, evidence[j].y)
                return if (d <= reach) d / spread else Double.POSITIVE_INFINITY
            }
            fun unexplained(j: Int) = p.unexplainedCost * evidence[j].strength
            // Row i: keys 0..i placed; column j: the first j turns and pauses read.
            rows.previous[0] = 0.0
            for (j in 0 until n) rows.previous[j + 1] = rows.previous[j] + min(unexplained(j), accounts(0, j))
            for (i in 1 until m) {
                val skip = missing(i)
                rows.current[0] = rows.previous[0] + skip
                for (j in 0 until n) {
                    val near = accounts(i, j)
                    var best = rows.previous[j + 1] + skip
                    best = min(best, rows.previous[j] + near)
                    best = min(best, rows.current[j] + min(unexplained(j), near))
                    rows.current[j + 1] = best
                }
                rows.swap()
            }
            return rows.previous[n]
        }

        fun distance(ax: Double, ay: Double, bx: Double, by: Double) = sqrt(squared(ax, ay, bx, by))

        private fun squared(ax: Double, ay: Double, bx: Double, by: Double) = (ax - bx) * (ax - bx) + (ay - by) * (ay - by)

        /** The keys within [radius] of the point, nearest first, at most [limit], with their squared distances; the nearest two however far. */
        private fun nearest(grid: Letters, x: Double, y: Double, radius: Double, limit: Int): List<Pair<Int, Double>> {
            val sorted = (0 until grid.count).map { it to squared(grid.x[it], grid.y[it], x, y) }.sortedBy { it.second }
            val found = sorted.take(limit).filter { it.second <= radius * radius }
            return if (found.size < 2) sorted.take(min(2, limit)) else found
        }

        fun distanceToPolyline(x: Double, y: Double, lx: DoubleArray, ly: DoubleArray, count: Int): Double {
            var best = Double.POSITIVE_INFINITY
            for (i in 1 until count) {
                val dx = lx[i] - lx[i - 1]
                val dy = ly[i] - ly[i - 1]
                val span = dx * dx + dy * dy
                var t = if (span > 0) ((x - lx[i - 1]) * dx + (y - ly[i - 1]) * dy) / span else 0.0
                t = min(1.0, max(0.0, t))
                best = min(best, squared(x, y, lx[i - 1] + t * dx, ly[i - 1] + t * dy))
            }
            return sqrt(best)
        }

        /** [out]'s size of points evenly spaced along the first [count] points of [line] ([length] long), first and last included. */
        fun resample(line: Points, count: Int, length: Double, out: Points) {
            val samples = out.size
            out.x[0] = line.x[0]
            out.y[0] = line.y[0]
            out.x[samples - 1] = line.x[count - 1]
            out.y[samples - 1] = line.y[count - 1]
            if (samples <= 2) return
            val step = length / (samples - 1)
            var segment = 0
            var walked = 0.0
            val second = min(1, count - 1)
            var span = distance(line.x[0], line.y[0], line.x[second], line.y[second])
            for (i in 1 until samples - 1) {
                val target = step * i
                while (walked + span < target && segment < count - 2) {
                    walked += span
                    segment++
                    span = distance(line.x[segment], line.y[segment], line.x[segment + 1], line.y[segment + 1])
                }
                val b = min(segment + 1, count - 1)
                val t = if (span > 0) min(1.0, max(0.0, (target - walked) / span)) else 0.0
                out.x[i] = line.x[segment] + t * (line.x[b] - line.x[segment])
                out.y[i] = line.y[segment] + t * (line.y[b] - line.y[segment])
            }
        }

        /** The points moved to their centroid and scaled so their bounding box's longer side is 1. */
        private fun normalized(points: Points): Points {
            val f = frame(points)
            val out = Points(points.size)
            for (i in 0 until points.size) {
                out.x[i] = (points.x[i] - f[0]) * f[2]
                out.y[i] = (points.y[i] - f[1]) * f[2]
            }
            return out
        }

        /** Centroid x, centroid y, and the scale that brings the bounding box's longer side to 1. */
        private fun frame(points: Points): DoubleArray {
            var sx = 0.0
            var sy = 0.0
            var minX = Double.POSITIVE_INFINITY
            var maxX = Double.NEGATIVE_INFINITY
            var minY = Double.POSITIVE_INFINITY
            var maxY = Double.NEGATIVE_INFINITY
            for (i in 0 until points.size) {
                sx += points.x[i]
                sy += points.y[i]
                minX = min(minX, points.x[i])
                maxX = max(maxX, points.x[i])
                minY = min(minY, points.y[i])
                maxY = max(maxY, points.y[i])
            }
            val side = max(maxX - minX, maxY - minY)
            return doubleArrayOf(sx / points.size, sy / points.size, if (side > 1e-6) 1 / side else 1.0)
        }

        /** Mean squared distance between the gesture's normalized shape and the template's. */
        private fun shapeDistance(shape: Points, template: Points): Double {
            val f = frame(template)
            var total = 0.0
            for (i in 0 until shape.size) {
                total += squared(shape.x[i], shape.y[i], (template.x[i] - f[0]) * f[2], (template.y[i] - f[1]) * f[2])
            }
            return total / shape.size
        }

        private fun meanSquaredDistance(a: Points, b: Points): Double {
            var total = 0.0
            for (i in 0 until a.size) total += squared(a.x[i], a.y[i], b.x[i], b.y[i])
            return total / a.size
        }

        /** Dynamic time warping of two equally long point lists within a band, symmetric steps (a diagonal counts twice), as a mean squared distance. */
        private fun warpedDistance(a: Points, b: Points, band: Int, rows: Rows): Double {
            val n = a.size
            rows.previous.fill(Double.POSITIVE_INFINITY, 0, n)
            for (i in 0 until n) {
                rows.current.fill(Double.POSITIVE_INFINITY, 0, n)
                for (j in max(0, i - band)..min(n - 1, i + band)) {
                    val c = squared(a.x[i], a.y[i], b.x[j], b.y[j])
                    var best = if (i == 0 && j == 0) 2 * c else Double.POSITIVE_INFINITY
                    if (i > 0 && j > 0) best = min(best, rows.previous[j - 1] + 2 * c)
                    if (i > 0) best = min(best, rows.previous[j] + c)
                    if (j > 0) best = min(best, rows.current[j - 1] + c)
                    rows.current[j] = best
                }
                rows.swap()
            }
            return rows.previous[n - 1] / (2 * n)
        }
    }
}
