package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.suggestion.NativeTrieHandle
import java.util.Locale
import kotlin.math.ln

/**
 * One language's dictionary, as the bilingual check questions it (#433).
 *
 * Port of iOS `LanguageEvidenceSource` (dictus-ios #1010), reduced to what the keep rules read: the
 * language vote's accent, contraction, correction and bigram answers come with the language
 * window. Production: the keyboard's trie ([TrieLanguageEvidence]). Tests: a table.
 */
interface LanguageEvidenceSource {
    val language: SupportedLanguage

    /**
     * The word's log-frequency in nats below the language's most frequent word (0 for that word,
     * negative for every other), or null when the dictionary does not have it. See
     * [TrieFrequencyScale] for why the stored frequency cannot be used as is.
     */
    fun logFrequency(word: String): Double?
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

/** A language's answers read off the trie the engine already has open: no second copy. */
class TrieLanguageEvidence(
    override val language: SupportedLanguage,
    private val trie: NativeTrieHandle,
) : LanguageEvidenceSource {
    private val scale = TrieFrequencyScale(trie.maxFrequency())

    override fun logFrequency(word: String): Double? =
        if (trie.wordExists(word)) scale.logFrequency(trie.frequency(word)) else null
}

/**
 * The lowercased word after its last apostrophe: the part the trie stores (`c'est` → `est`). A
 * trailing apostrophe is ignored (`l'` → `l`). iOS `WordLanguageVote.lastSegment`.
 */
internal fun lastSegment(word: String): String =
    word.lowercase(Locale.ROOT).replace('’', '\'').split('\'').lastOrNull { it.isNotEmpty() } ?: ""
