package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.suggestion.AccentCollapseCandidateSelector
import dev.pivisolutions.dictus.ime.suggestion.ContractionExpander
import dev.pivisolutions.dictus.ime.suggestion.NativeTrieHandle
import java.util.Locale
import kotlin.math.ln

/**
 * One language's dictionary, as the bilingual check questions it (#433).
 *
 * Port of iOS `LanguageEvidenceSource` (dictus-ios #1010,
 * `DictusCore/Sources/DictusCore/LanguageDetection/LanguageEvidenceSource.swift:10-29`): the keep
 * rules read [logFrequency], the language vote ([WordLanguageVote]) all five. Production: the
 * keyboard's trie ([TrieLanguageEvidence]). Tests: a table.
 */
interface LanguageEvidenceSource {
    val language: SupportedLanguage

    /**
     * The word's log-frequency in nats below the language's most frequent word (0 for that word,
     * negative for every other), or null when the dictionary does not have it. See
     * [TrieFrequencyScale] for why the stored frequency cannot be used as is.
     */
    fun logFrequency(word: String): Double?

    /** The dictionary word reached by adding accents (`tres` → `très`), if any. */
    fun accentExpansion(word: String): String?

    /** The contraction reached by inserting an apostrophe (`cest` → `c'est`), if any. */
    fun contractionExpansion(word: String): String?

    /** The dictionary's own correction of [word], if any. */
    fun correction(word: String): String?

    /** How strongly the n-grams expect [word] after [previous], from 0 to 1. */
    fun bigram(word: String, previous: String): Double
}

/**
 * Turns the trie's stored frequency into nats below the language's most frequent word.
 *
 * Port of iOS `TrieFrequencyScale` (dictus-ios #1010). WHY the stored value does not compare across
 * languages: the asset builders store `65535 · ln(1 + count) / ln(1 + topCount)`, normalised by each
 * corpus's own top count, so a word of the same rank reads higher in the language whose corpus is
 * bigger. Measured on iOS (#1007): compared raw, `projet` and `client` vote English. Nats below the
 * top word put both languages on one scale.
 */
class TrieFrequencyScale(topCount: Long) {
    private val logOfTopCount = ln(1.0 + topCount)

    fun logFrequency(stored: Int): Double = (stored / 65535.0 - 1) * logOfTopCount
}

/**
 * A language's answers read off the trie the engine already has open: no second copy. iOS
 * `DictusKeyboard/TextPrediction/TrieLanguageEvidence.swift:11-36`, on the Android engine's own
 * readers: the accent restoration ([AccentCollapseCandidateSelector]), the contraction expansion
 * ([ContractionExpander]) and the trie scorer's first correction.
 */
class TrieLanguageEvidence(
    override val language: SupportedLanguage,
    private val trie: NativeTrieHandle,
) : LanguageEvidenceSource {
    private val maxFrequency = trie.maxFrequency()
    private val scale = TrieFrequencyScale(maxFrequency)

    override fun logFrequency(word: String): Double? =
        if (trie.wordExists(word)) scale.logFrequency(trie.frequency(word)) else null

    override fun accentExpansion(word: String): String? =
        AccentCollapseCandidateSelector.select(word, language.profile, inputKnown = false, maxFrequency) {
            if (trie.wordExists(it)) AccentCollapseCandidateSelector.WordFrequency(trie.frequency(it)) else null
        }?.word

    override fun contractionExpansion(word: String): String? =
        ContractionExpander.expand(word, language.profile, accentedForm = ::accentExpansion) { trie.wordExists(it) }

    /**
     * The trie scorer's first reading of [word], as iOS's `trie.spellCheck(word)?.correction`
     * (`TrieLanguageEvidence.swift:32`; `AOSPTrieBridge.mm:90-98`: the first of five, none when it is
     * the word itself). Not [dev.pivisolutions.dictus.ime.suggestion.CorrectionRanking]'s pick, which
     * favours the commoner word: French then read `its` as `ils` and `Its` voted English by only
     * −1.8 nats, so after `It's raining franchement` the window stayed French and wrote `ils` (#471's
     * bench). The scorer reads `lits`, and the vote is iOS's.
     */
    override fun correction(word: String): String? =
        trie.correctionCandidates(word, CORRECTION_DISTANCE, CORRECTIONS).firstOrNull()?.word?.takeIf { it != word }

    override fun bigram(word: String, previous: String): Double = trie.bigramScore(previous, word) / 65535.0

    private companion object {
        const val CORRECTION_DISTANCE = 2f
        const val CORRECTIONS = 5
    }
}

/**
 * The lowercased word after its last apostrophe: the part the trie stores (`c'est` → `est`). A
 * trailing apostrophe is ignored (`l'` → `l`). iOS `WordLanguageVote.lastSegment`.
 */
internal fun lastSegment(word: String): String =
    word.lowercase(Locale.ROOT).replace('’', '\'').split('\'').lastOrNull { it.isNotEmpty() } ?: ""
