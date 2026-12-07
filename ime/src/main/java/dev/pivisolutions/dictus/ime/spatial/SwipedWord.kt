// Ported from iOS `SwipedWord` (getdictus/dictus-ios develop 48acfa2c,
// DictusCore/Sources/DictusCore/SpatialDecoder/SwipedWord.swift, #948), itself after Hex's
// `FullKeyboardEngine.SwipedWord` and `replaceSwipedWord` (github.com/anomalyco/hex@b3a95517b7039e53591d640b5b461c2a62e35348,
// MIT, Copyright (c) 2026 Christopher Langton) (#432), with the English contractions of the same
// file (`SwipeExtraWords`, :61-86) since #432's fifth part.
package dev.pivisolutions.dictus.ime.spatial

import dev.pivisolutions.dictus.ime.language.englishLanguageProfile

/**
 * The word a swipe just typed, until anything else edits the text: Delete takes it back whole,
 * space and punctuation never autocorrect it, and the bar offers its other readings, any of which
 * takes its place.
 */
internal class SwipedWord private constructor(
    /** What the swipe put in: a space when one was needed, then the word. */
    val inserted: String,
    val word: String,
    /** Its other readings, cased as the word is, best first; at most three. */
    val alternatives: List<String>,
) {
    constructor(word: String, addedSpace: Boolean, alternatives: List<String>) : this(
        inserted = (if (addedSpace) " " else "") + word,
        word = word,
        alternatives = alternatives.filter { it != word }.take(MAX_ALTERNATIVES),
    )

    /**
     * Whether the text before the cursor still ends with what the swipe put in. Anything else (a
     * cursor moved, an editor that changed the text) leaves the record stale.
     */
    fun isBeforeCursor(before: String?): Boolean = before != null && before.endsWith(inserted)

    /**
     * The characters Delete removes to take the swipe back: the word and the space it added. Null
     * when the text no longer ends with them, so Delete deletes one character.
     */
    fun deletionCount(before: String?): Int? = if (isBeforeCursor(before)) inserted.length else null

    /** Another reading in the word's place. */
    data class Replacement(
        /** Characters to delete before the cursor: the word, not the space before it. */
        val deleteCount: Int,
        val insert: String,
        /** The record afterwards, whose readings now include the word it replaced. */
        val record: SwipedWord,
    )

    /**
     * [reading] in the word's place; null when the text no longer ends with what the swipe put in
     * (the word, and the space it added).
     */
    fun replacing(reading: String, before: String?): Replacement? {
        if (!isBeforeCursor(before) || reading == word) return null
        val record = SwipedWord(
            inserted = inserted.dropLast(word.length) + reading,
            word = reading,
            alternatives = (listOf(word) + alternatives.filter { it != reading }).take(MAX_ALTERNATIVES),
        )
        return Replacement(deleteCount = word.length, insert = reading, record = record)
    }

    private companion object {
        const val MAX_ALTERNATIVES = 3
    }
}

/** The words swipe typing reads beside the model's. */
internal object SwipeExtraWords {
    /**
     * English contractions, as you'd see them ("I'm", "don't"). Google Books splits "don't" into
     * "do n't", so the model barely counts them: they are read as extra words at
     * [SwipeDecoder.CONTRACTION_COST].
     *
     * Dictus's own list, for swipe only: the contractions English autocorrect restores (its
     * overrides, and the three it restores from context on iOS) plus the common ones autocorrect
     * leaves alone because the bare spelling is a word too ("wont", "lets", "well"). A swipe offers
     * several readings and the word before picks between them, so the ambiguity that keeps them out
     * of autocorrect does not apply. Nothing here reaches autocorrect.
     */
    val englishContractions: List<String> by lazy {
        val forms = englishLanguageProfile.overrides.values.filter { '\'' in it } + CONTEXTUAL + SWIPE_ONLY_ENGLISH
        forms.map { if (it.startsWith("i'")) "I" + it.drop(1) else it }.toSortedSet().toList()
    }

    /**
     * The contractions iOS English autocorrect restores from the word before or after (iOS
     * `englishProfile.contextualContractions`, DictusCore/Sources/DictusCore/Languages/English.swift:59-105).
     * Android restores `it's` the same way (`ContractionAcrossSpace`) but keeps no such list.
     */
    private val CONTEXTUAL = listOf("I'll", "it's", "we're")

    /** The common contractions English autocorrect leaves out (iOS bench of #1050: "won't" read as "wont" 18 times). */
    private val SWIPE_ONLY_ENGLISH = listOf(
        "won't", "let's", "we'll", "we'd", "we're", "he'd", "she'd", "he'll", "she'll",
        "i'll", "i'd", "it's", "it'd", "ain't", "where's", "how's", "who'd", "there'll",
        "mustn't", "needn't", "y'all",
    )
}
