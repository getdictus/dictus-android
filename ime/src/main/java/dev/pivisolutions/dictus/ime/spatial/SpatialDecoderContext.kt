// Ported from the iOS port (getdictus/dictus-ios#1126, issue #1109),
// `DictusCore/Sources/DictusCore/SpatialDecoder/SpatialDecoder+Context.swift` (#438).
//
// The word before, weighed against a closer key. Not in Hex: its decoder ranks the five spatially
// cheapest words by the word pairs and stops there, which is what this adds to.
package dev.pivisolutions.dictus.ime.spatial

import kotlin.math.abs

/** The previous word's followers read as candidates: the [CONTEXT_FOLLOWERS] likeliest. */
internal const val CONTEXT_FOLLOWERS = 32

/** A follower is read only within this many edits of what was typed, accents aside. */
internal const val CONTEXT_EDIT_DISTANCE = 2

/**
 * What a reading the word before is not seen with (no pair, or one dearer than [STRONG_PAIR_COST]
 * nats) gives up to one that is, in the ranking only: the backoff charges an unseen pair 0.92 nats
 * over the word's frequency, which let "vie", a closer key, beat "bien" after "plutôt". The margin
 * against what was typed still takes the readings' own costs.
 */
internal const val CONTEXT_MARGIN = 3.0
internal const val STRONG_PAIR_COST = 6.0

/**
 * The model's [CONTEXT_FOLLOWERS] likeliest words after [previous], within [CONTEXT_EDIT_DISTANCE]
 * edits of [literal] (accents aside), each scored as a search reading is. They let "bien" in for
 * "bié" after "j'aime" and for "bir" after "plutôt": the search cuts at five words on the taps
 * alone, before the word before is read, and a missing letter costs 7 nats.
 */
internal fun SpatialDecoder.followerReadings(
    previous: Int,
    taps: List<SpatialDecoder.Tap>,
    literal: String,
    literalWord: Int,
): List<SpatialDecoder.Reading> {
    val typed = SpatialDecoder.foldAccents(literal)
    val out = ArrayList<SpatialDecoder.Reading>()
    for (word in model.followers(previous, CONTEXT_FOLLOWERS)) {
        if (word == literalWord) continue
        val text = model.text(word)
        if (abs(text.length - typed.length) > CONTEXT_EDIT_DISTANCE ||
            editDistance(SpatialDecoder.foldAccents(text), typed, CONTEXT_EDIT_DISTANCE) > CONTEXT_EDIT_DISTANCE
        ) continue
        val cost = cost(word, taps, previous) ?: continue
        out.add(SpatialDecoder.Reading(text, cost, model.frequencyCost(word)))
    }
    return out
}

/**
 * What `decide(context = true)` ranks [reading] by after the word [previous]: its cost, plus
 * [CONTEXT_MARGIN] unless the model has the pair at [STRONG_PAIR_COST] nats or less. A split
 * reading ("a b") is seen with the word before by its first word.
 */
internal fun SpatialDecoder.contextRank(reading: SpatialDecoder.Reading, previous: Int): Double =
    contextRank(reading.text, reading.cost, previous)

/** [contextRank] for a word and its cost from [SpatialDecoder.cost]: the space bar weighs the
 * trie's correction against the decoder's with it. The cost itself when there is no word before. */
internal fun SpatialDecoder.contextRank(text: String, cost: Double, previous: Int): Double {
    if (previous < 0) return cost
    val first = text.substringBefore(' ')
    val pair = model.index(first).takeIf { it >= 0 }?.let { model.pairCost(previous, it) }
    return if (pair != null && pair <= STRONG_PAIR_COST) cost else cost + CONTEXT_MARGIN
}

/** Levenshtein distance between [a] and [b], or `limit + 1` once it is sure to exceed [limit]. */
internal fun editDistance(a: String, b: String, limit: Int): Int {
    if (a.isEmpty() || b.isEmpty()) return maxOf(a.length, b.length)
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        var rowBest = i
        for (j in 1..b.length) {
            val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(substitution, previous[j] + 1, current[j - 1] + 1)
            rowBest = minOf(rowBest, current[j])
        }
        if (rowBest > limit) return limit + 1
        val swap = previous; previous = current; current = swap
    }
    return previous[b.length]
}
