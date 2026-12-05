// Ported from iOS `SwipeOwnWords` (getdictus/dictus-ios develop 48acfa2c,
// DictusCore/Sources/DictusCore/SpatialDecoder/SwipeOwnWords.swift, #1090), itself after Hex's own
// words for swipe typing (anomalyco/hex@bfa25200aef7bce802c6c87aa9914dfd83626c69: `AutocorrectEngine.ownWords`,
// `SwipeTyping.syncWords`; MIT, Copyright (c) 2026 Christopher Langton), rewritten on Dictus's
// stores; the idea and the cost are Hex's (#432).
package dev.pivisolutions.dictus.ime.spatial

import dev.pivisolutions.dictus.ime.suggestion.CuratedNames
import dev.pivisolutions.dictus.ime.suggestion.TextReplacements

/**
 * The user's own words for swipe typing: words the keyboard learned, the lexicon's words (contact
 * names and one-word text replacements), the app names [CuratedNames] spells and the language's
 * brand names ([SwipeBrands]), read beside the model's words, and written as the user writes them.
 *
 * WHY only adopted learned words (iOS ADR 0004, amended by #1090): a swipe types its reading
 * without a tap, as space applies a correction, so a learned word reaches a swipe under the rule
 * that lets one reach a correction: used at least [MINIMUM_USES] times. One refusal learns a word
 * at one use, and that word is often the typo itself.
 *
 * WHY no such rule for the lexicon: a text replacement is something the user wrote in the phone's
 * settings, never a typo the keyboard picked up.
 */
internal object SwipeOwnWords {
    /** Uses that adopt a learned word, iOS `LearnedWordCorrection.minimumUses` (#498). */
    const val MINIMUM_USES = 2

    fun isAdopted(uses: Int) = uses >= MINIMUM_USES

    /**
     * The words a swipe reads beside its model, once each and sorted, so the keyboard can tell when
     * they changed (iOS `words`, :64-74): the adopted learned words ([learnedUses], each word's usage
     * count), the lexicon's words and [CuratedNames], lowercased, then the language's [brands] in
     * their casing, only where none of the user's words is the same word. Words of one letter are
     * tapped, never swiped.
     */
    fun words(learnedUses: Map<String, Int>, lexiconWords: List<String>, brands: List<String> = emptyList()): List<String> {
        val words = HashSet<String>()
        for ((word, uses) in learnedUses) if (isAdopted(uses)) words.add(word.lowercase())
        for (word in lexiconWords) words.add(word.lowercase())
        for (name in CuratedNames.recased) words.add(name.lowercase())
        val own = HashSet(words)
        for (name in brands) if (name.lowercase() !in own) words.add(name)
        return words.filter { it.length >= 2 }.sorted()
    }

    /**
     * Adds [words] to what the decoder reads beside its model, at [SwipeDecoder.OWN_WORD_COST], less
     * the words the model has (iOS `add`, :83): the model reads those at its own cost, and a swipe of
     * a dictionary word must read as it did before.
     */
    fun add(words: List<String>, extra: SwipeDecoder.ExtraWords, model: TypingModel) {
        extra.add(words.filter { model.index(it.lowercase()) < 0 }, { SwipeDecoder.OWN_WORD_COST }, model)
    }

    /** What a learned word is to a swipe: its usage count and the form it is typed in (iOS `Learned`, :88). */
    data class Learned(val uses: Int, val casing: String?)

    /**
     * [reading] as the user writes it, before the sentence's capital and caps lock apply (iOS
     * `written`, :98-128):
     * 1. a word of the lexicon or of [CuratedNames] in its casing, by the lexicon's own decision
     *    ([lexiconDecision], the text it would replace the word with): a contact named « Pierre »
     *    leaves « pierre » alone, since the dictionary has it;
     * 2. an adopted learned word in the form the user types it in;
     * 3. else as the model spells it.
     * A reading that is not lowercase (« I'm ») is already written. A replacement that changes more
     * than the casing (a text replacement's shortcut) is not a swipe's to apply.
     */
    fun written(reading: String, lexiconDecision: (String) -> String?, learned: (String) -> Learned?): String {
        if (reading != reading.lowercase()) return reading
        lexiconDecision(reading)?.let { if (it.lowercase() == reading) return it }
        val word = learned(reading)
        if (word != null && isAdopted(word.uses) && word.casing != null && word.casing.lowercase() == reading) return word.casing
        return reading
    }
}

/**
 * The lexicon half of iOS `SupplementaryLexicon` a swipe reads (DictusCore/Sources/DictusCore/SupplementaryLexicon.swift:46-120),
 * built from the text replacements the keyboard already reads (`UserDictionaryShortcuts`, #424, read
 * only while their own switch is on): each one-word phrase is a word with its casing. Android
 * has no contact lexicon (no `READ_CONTACTS`): that half of iOS's is not here.
 */
internal class SwipeLexicon(entries: List<TextReplacements.Entry>) {
    /** Lowercased shortcut -> phrase, for entries whose shortcut differs from the phrase. */
    private val shortcuts = HashMap<String, String>()

    /** Lowercased word -> its casing, for every one-word phrase. */
    private val words = HashMap<String, String>()

    init {
        for ((shortcut, phrase) in entries) {
            if (shortcut.isEmpty() || phrase.isEmpty()) continue
            val input = shortcut.lowercase()
            if (input != phrase.lowercase()) shortcuts.putIfAbsent(input, phrase)
            // A typed word never holds whitespace, so a phrase of several words is reached only through its shortcut.
            if (phrase.none { it.isWhitespace() }) words.putIfAbsent(phrase.lowercase(), phrase)
        }
    }

    /** Every one-word phrase, lowercased: the words a swipe reads beside its model. */
    val lowercasedWords: List<String> get() = words.keys.toList()

    /**
     * The text [word] is replaced with, or null when it is kept or unknown (iOS `decision(for:isDictionaryWord:)`):
     * a shortcut's phrase; a curated name's casing; a lexicon word's casing, typed all lowercase, at
     * least [SHORTEST_RECASED_WORD] letters long, unless the dictionary knows it ([isDictionaryWord]).
     */
    fun decision(word: String, isDictionaryWord: (String) -> Boolean): String? {
        if (word.isEmpty()) return null
        shortcuts[word.lowercase()]?.let { phrase ->
            return if (word.first().isUpperCase()) phrase.replaceFirstChar { it.uppercaseChar() } else phrase
        }
        CuratedNames.decision(word)?.let { return (it as? CuratedNames.Decision.Recase)?.casing }
        val key = word.lowercase()
        val casing = words[key] ?: return null
        return casing.takeIf { word == key && casing != word && word.length >= SHORTEST_RECASED_WORD && !isDictionaryWord(word) }
    }

    companion object {
        /** The shortest lowercase word that takes a lexicon casing (iOS `shortestRecasedWord`, #1006). */
        const val SHORTEST_RECASED_WORD = 3

        val EMPTY = SwipeLexicon(emptyList())
    }
}
