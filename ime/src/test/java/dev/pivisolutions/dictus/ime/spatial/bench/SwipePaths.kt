// Ported from iOS `tools/swipe-bench/Sources/swipe-bench/SwipePaths.swift` (getdictus/dictus-ios
// develop 48acfa2c, #948), itself ported from Hex (anomalyco/hex@b3a95517b7039e53591d640b5b461c2a62e35348,
// android/benchmark/typing/swipe_paths.py: SplitMix64, the noise presets, swipe_timed and
// key_sequence) (#432).
//
// MIT License
//
// Copyright (c) 2026 Christopher Langton
//
// Permission is hereby granted, free of charge, to any person obtaining a copy
// of this software and associated documentation files (the "Software"), to deal
// in the Software without restriction, including without limitation the rights
// to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
// copies of the Software, and to permit persons to whom the Software is
// furnished to do so, subject to the following conditions:
//
// The above copyright notice and this permission notice shall be included in all
// copies or substantial portions of the Software.
//
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
// IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
// FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
// AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
// LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
// OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
// SOFTWARE.
//
// The random numbers are drawn in Hex's and iOS's order, so the same seed on the same key centres
// gives the same path. The key centres are Dictus's iOS letter page (`LetterPage`), as iOS's bench.
package dev.pivisolutions.dictus.ime.spatial.bench

import java.text.Normalizer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** SplitMix64 with 64-bit wrapping arithmetic, as Swift's `&+`/`&*` (iOS `SplitMix64`). */
internal class SplitMix64(seed: Long) {
    private var state = seed + GOLDEN

    fun next(): Long {
        state += GOLDEN
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    fun unit(): Double = (next() ushr 11).toDouble() / (1L shl 53).toDouble()

    fun uniform(a: Double, b: Double): Double = a + (b - a) * unit()

    fun gaussian(): Double {
        val u1 = max(unit(), 1e-12)
        val u2 = unit()
        return sqrt(-2 * ln(u1)) * cos(2 * PI * u2)
    }

    private companion object {
        const val GOLDEN = -0x61c8864680b583ebL // 0x9E3779B97F4A7C15
    }
}

/** A finger's habits, in key pitches (Hex's and iOS's `Noise`). */
internal data class Noise(
    /** Spread of a sentence's sloppiness factor (log-normal), which scales everything below. */
    val sloppiness: Double = 0.25,
    /** The whole swipe's shift off the keys. */
    val offset: Double = 0.08,
    /** Spread around a middle key, the first and the last. */
    val via: Double = 0.22,
    val start: Double = 0.18,
    val end: Double = 0.22,
    /** How far a corner is rounded. */
    val cut: Double = 0.5,
    /** Overshoot (positive) or stop short (negative) at the end, drawn in this range. */
    val overshoot: Pair<Double, Double> = -0.1 to 0.35,
    /** A slow wobble across the path. */
    val tremor: Double = 0.025,
    /** Touches per second. */
    val rate: Double = 120.0,
    val speed: Pair<Double, Double> = 0.6 to 1.5,
    /** Speed kept through a straight-on key, and the chance of one stop on the way. */
    val flow: Double = 0.0,
    val hesitate: Double = 0.0,
) {
    companion object {
        val typical = Noise()
        val sloppy = Noise(
            offset = 0.15, via = 0.36, start = 0.3, end = 0.42, cut = 0.8,
            overshoot = -0.25 to 0.7, tremor = 0.055, speed = 0.45 to 1.2,
        )
        val neat = Noise(
            offset = 0.04, via = 0.12, start = 0.1, end = 0.12, cut = 0.3,
            overshoot = -0.05 to 0.15, tremor = 0.01,
        )

        /** Hex's "none": through the keys' centres, corners unrounded, at an even speed. */
        val clean = Noise(
            sloppiness = 0.0, offset = 0.0, via = 0.0, start = 0.0, end = 0.0, cut = 0.0,
            overshoot = 0.0 to 0.0, tremor = 0.0, speed = 1.0 to 1.0,
        )

        fun named(name: String): Noise? = when (name) {
            "clean", "none" -> clean
            "neat" -> neat
            "typical" -> typical
            "sloppy" -> sloppy
            else -> null
        }
    }
}

internal object SwipePaths {
    /** Letters with neither a key nor a base letter's key, swiped as these keys. */
    private val spelled = mapOf('ß' to "s", 'œ' to "oe", 'æ' to "ae")

    /**
     * The keys a word's swipe goes through (an accented letter on its base letter's key unless it
     * has its own), repeats run together; null for a letter with no key.
     */
    fun keySequence(word: String, centres: Map<Char, Pair<Double, Double>>): List<Char>? {
        val out = ArrayList<Char>()
        for (ch in word) {
            if (ch == '\'') continue
            val base = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD).firstOrNull()
            val keys = when {
                ch in centres -> ch.toString()
                base != null && base in centres -> base.toString()
                else -> spelled[ch] ?: return null
            }
            for (k in keys) {
                if (k !in centres) return null
                if (out.lastOrNull() != k) out.add(k)
            }
        }
        return out
    }

    private fun length(x: Double, y: Double) = sqrt(x * x + y * y)

    class Timed(val points: List<Pair<Double, Double>>, val times: List<Double>)

    /**
     * Hex's swipeTimed: via points around each key, corners rounded with quadratic Béziers, an
     * overshoot or a trim at the end, a slow wobble, then sampled in time on a quintic
     * (minimum-jerk) profile between keys, with an optional hesitation. In key pitches and seconds.
     */
    fun swipeTimed(
        centres: List<Pair<Double, Double>>,
        noise: Noise,
        s: Double,
        rng: SplitMix64,
        onLetter: (Double, Double) -> Boolean,
    ): Timed {
        val m = centres.size
        val ox = rng.gaussian() * noise.offset * s
        val oy = rng.gaussian() * noise.offset * s
        val via = ArrayList<Pair<Double, Double>>()
        for ((j, c) in centres.withIndex()) {
            val (cx, cy) = c
            val sd = (if (j == 0) noise.start else if (j == m - 1) noise.end else noise.via) * s
            var gx = rng.gaussian() * sd
            var vx = (cx + ox) + gx
            var vy = (cy + oy) + rng.gaussian() * sd
            // A swipe starts on a letter key.
            var tries = 0
            while (j == 0 && !onLetter(vx, vy) && tries < 50) {
                gx = rng.gaussian() * sd
                vx = (cx + ox * 0.5) + gx
                vy = (cy + oy * 0.5) + rng.gaussian() * sd
                tries++
            }
            if (j == 0 && !onLetter(vx, vy)) {
                vx = cx
                vy = cy
            }
            via.add(vx to vy)
        }

        // Dense path with rounded corners; anchors are the path indices of each key's moment.
        val path = arrayListOf(via[0])
        val anchors = arrayListOf(0)
        fun lineTo(p: Pair<Double, Double>) {
            val (ax, ay) = path[path.size - 1]
            val steps = max(1, (length(p.first - ax, p.second - ay) / 0.05).toInt())
            for (k in 1..steps) {
                val t = k.toDouble() / steps
                path.add((ax + (p.first - ax) * t) to (ay + (p.second - ay) * t))
            }
        }
        if (m > 2) {
            for (j in 1 until m - 1) {
                val (ax, ay) = via[j - 1]
                val (bx, by) = via[j]
                val (cx, cy) = via[j + 1]
                val lin = length(bx - ax, by - ay)
                val lout = length(cx - bx, cy - by)
                if (lin <= 1e-6 || lout <= 1e-6) {
                    lineTo(bx to by)
                    anchors.add(path.size - 1)
                    continue
                }
                // Fingers round a corner by a few tenths of a key, however long the strokes around it.
                val d = min(0.45 * min(lin, lout), noise.cut * min(s, 1.8) * rng.uniform(0.4, 1.4) * 0.6)
                val pin = (bx - (bx - ax) * (d / lin)) to (by - (by - ay) * (d / lin))
                val pout = (bx + (cx - bx) * (d / lout)) to (by + (cy - by) * (d / lout))
                lineTo(pin)
                for (k in 1..12) {
                    val t = k.toDouble() / 12
                    val a = (1 - t) * (1 - t)
                    val b = 2 * (1 - t) * t
                    val c = t * t
                    path.add((pin.first * a + bx * b + pout.first * c) to (pin.second * a + by * b + pout.second * c))
                    if (k == 6) anchors.add(path.size - 1)
                }
            }
        }
        lineTo(via[m - 1])

        // Overshoot along the last direction, or stop short (keeping half the last stretch).
        val e = rng.uniform(noise.overshoot.first, noise.overshoot.second) * s
        if (path.size >= 2) {
            val (tx, ty) = path[max(0, path.size - 6)]
            val (lx, ly) = path[path.size - 1]
            val dx = lx - tx
            val dy = ly - ty
            val dl = length(dx, dy)
            if (dl > 1e-6) {
                if (e > 0) {
                    lineTo((lx + dx * (e / dl)) to (ly + dy * (e / dl)))
                } else {
                    var trimmed = 0.0
                    val last = anchors[anchors.size - 1]
                    val keep = last + (path.size - 1 - last) / 2
                    while (path.size - 1 > keep && trimmed < -e) {
                        val a = path[path.size - 1]
                        val b = path[path.size - 2]
                        trimmed += length(a.first - b.first, a.second - b.second)
                        path.removeAt(path.size - 1)
                    }
                }
            }
        }
        anchors.add(path.size - 1)

        // Arc lengths, and a slow wobble across the path fading in and out at its ends.
        val arc = DoubleArray(path.size)
        for (i in 1 until path.size) {
            arc[i] = arc[i - 1] + length(path[i].first - path[i - 1].first, path[i].second - path[i - 1].second)
        }
        val total = arc[arc.size - 1]
        var drawn: List<Pair<Double, Double>> = path
        if (noise.tremor > 0 && total > 0) {
            val amp = noise.tremor * s
            val l1 = rng.uniform(1.2, 3.0)
            val l2 = rng.uniform(0.5, 1.2)
            val p1 = rng.uniform(0.0, 2 * PI)
            val p2 = rng.uniform(0.0, 2 * PI)
            val wobbled = ArrayList(path)
            if (path.size > 2) {
                for (i in 1 until path.size - 1) {
                    val dx = path[i + 1].first - path[i - 1].first
                    val dy = path[i + 1].second - path[i - 1].second
                    val dl = length(dx, dy)
                    if (dl <= 1e-9) continue
                    val fade = minOf(1.0, arc[i] / 0.3, (total - arc[i]) / 0.3)
                    val w = amp * fade * (sin(2 * PI * arc[i] / l1 + p1) + 0.5 * sin(2 * PI * arc[i] / l2 + p2))
                    wobbled[i] = (path[i].first + (-dy / dl) * w) to (path[i].second + (dx / dl) * w)
                }
            }
            drawn = wobbled
        }

        // Time: each stretch between key moments takes (0.08 + 0.05 * its length) * speed.
        val speed = rng.uniform(noise.speed.first, noise.speed.second)
        val times = DoubleArray(anchors.size)
        for (k in 1 until anchors.size) {
            times[k] = times[k - 1] + (0.08 + 0.05 * (arc[anchors[k]] - arc[anchors[k - 1]])) * speed
        }
        fun position(u: Double): Pair<Double, Double> {
            var lo = 0
            var hi = arc.size - 1
            while (lo < hi - 1) {
                val mid = (lo + hi) / 2
                if (arc[mid] <= u) lo = mid else hi = mid
            }
            val span = arc[hi] - arc[lo]
            val t = if (span > 0) min(1.0, max(0.0, (u - arc[lo]) / span)) else 0.0
            return (drawn[lo].first + (drawn[hi].first - drawn[lo].first) * t) to
                (drawn[lo].second + (drawn[hi].second - drawn[lo].second) * t)
        }

        // Speed kept through each key: flow of the slower neighbouring stretch's peak, by cos²(turn/2).
        val through = DoubleArray(anchors.size)
        if (noise.flow > 0 && anchors.size == m && m > 2) {
            for (j in 1 until m - 1) {
                val ax = via[j].first - via[j - 1].first
                val ay = via[j].second - via[j - 1].second
                val bx = via[j + 1].first - via[j].first
                val by = via[j + 1].second - via[j].second
                val la = length(ax, ay)
                val lb = length(bx, by)
                if (la <= 1e-6 || lb <= 1e-6) continue
                val cosTurn = max(-1.0, min(1.0, (ax * bx + ay * by) / (la * lb)))
                val keep = noise.flow * (1 + cosTurn) / 2
                val before = (arc[anchors[j]] - arc[anchors[j - 1]]) / max(1e-9, times[j] - times[j - 1])
                val after = (arc[anchors[j + 1]] - arc[anchors[j]]) / max(1e-9, times[j + 1] - times[j])
                through[j] = keep * 1.5 * min(before, after)
            }
        }

        // A sample every 1/rate s, each stretch walked on a quintic Hermite (minimum jerk from rest).
        val out = ArrayList<Pair<Double, Double>>()
        val stamps = ArrayList<Double>()
        val end = times[times.size - 1]
        var t = 0.0
        var k = 1
        while (t < end) {
            while (k < times.size - 1 && t > times[k]) k++
            val span = max(1e-9, times[k] - times[k - 1])
            val tau = (t - times[k - 1]) / span
            val stretch = arc[anchors[k]] - arc[anchors[k - 1]]
            val t2 = tau * tau
            val t3 = t2 * tau
            val t4 = t3 * tau
            val t5 = t4 * tau
            val h5 = 10 * t3 - 15 * t4 + 6 * t5
            val h1 = tau - 6 * t3 + 8 * t4 - 3 * t5
            val h4 = -4 * t3 + 7 * t4 - 3 * t5
            val walked = stretch * h5 + through[k - 1] * span * h1 + through[k] * span * h4
            out.add(position(arc[anchors[k - 1]] + max(0.0, min(stretch, walked))))
            stamps.add(t)
            t += 1 / noise.rate
        }
        out.add(drawn[drawn.size - 1])
        stamps.add(end)
        // Sometimes the finger stops once along the way, for 0.08 to 0.25 s.
        if (noise.hesitate > 0 && rng.unit() < noise.hesitate && out.size > 8) {
            val at = (out.size * rng.uniform(0.15, 0.85)).toInt()
            val wait = rng.uniform(0.08, 0.25)
            for (i in at until stamps.size) stamps[i] += wait
        }
        return Timed(out, stamps)
    }
}
