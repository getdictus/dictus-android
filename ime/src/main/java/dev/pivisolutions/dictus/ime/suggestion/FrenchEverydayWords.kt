package dev.pivisolutions.dictus.ime.suggestion

import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import java.text.Normalizer
import java.util.Locale

/**
 * Everyday French the keyboard's list lacks (#435, port of iOS `FrenchEverydayWords`,
 * getdictus/dictus-ios#1078, #1118). « Je kiffe » became « Je livre » on the iPhone: `kiffe` is in
 * neither `fr_spellcheck.dict` nor the iOS list, so the trie took the nearest frequent word,
 * three keys away (cost 1.26).
 *
 * Two rules, both behind the debug switch `PreferenceKeys.DEBUG_FRENCH_EVERYDAY_WORDS`:
 * - **Slang the list lacks is kept** ([slang]), as an app name is ([CuratedNames]).
 * - **A far-fetched correction is only offered.** An unknown word of [MINIMUM_LENGTH] letters or
 *   more is not replaced on Space by a trie candidate costing [MAXIMUM_COST] or more: the
 *   candidate goes to the bar and the typed word stays. Hex replaces a word only with a guess one
 *   edit away (github.com/anomalyco/hex, `dev` at 974092ef, MIT,
 *   `ios/HEXShared/FullKeyboard/Autocorrect/AutocorrectEngine.swift:1128-1144`), while the Dictus
 *   trie reaches several edits away.
 */
object FrenchEverydayWords {
    /** Fewest letters an unknown word needs before a dear correction is refused. */
    const val MINIMUM_LENGTH = 5

    /**
     * The trie cost from which a correction of an unknown word of [MINIMUM_LENGTH] letters or
     * more is only offered. iOS's, set on the #954 bench's French runs: every typo they fix costs
     * less, and `kiffe` → `livre` costs 1.26.
     */
    const val MAXIMUM_COST = 1.2

    /**
     * Slang the French list lacks, lowercase. The same 31 words as iOS (its PR says 32).
     *
     * Source: HermitDave FrequencyWords, 2018 French list (`content/2018/fr/fr_full.txt`,
     * OpenSubtitles 2018, github.com/hermitdave/FrequencyWords at 525f9b56), CC BY-SA 4.0
     * (https://creativecommons.org/licenses/by-sa/4.0/). Selection: every form of `kiffer` the
     * list counts, and the other words' forms counted 20 times or more (count in the comment).
     * This list is shared under the same licence; see `trie/src/main/assets/NGRAM_NOTICE.txt`.
     */
    val slang: Set<String> = setOf(
        // kiffer
        "kiffe", "kiffes", "kiffer", "kiff", "kiffent", "kiffé", "kiffais", "kiffait",
        "kiffant", "kiffez", "kifferais", "kiffaient", "kifferai", "kiffera", "kifferaient",
        "kifferait", "kiffée", "kiffante", "kiffons",
        "chelou", "chelous", // 359, 49
        "relou", "relous", // 199, 27
        "wesh", // 86
        "galérer", "galéré", "galérait", "galèrent", // 100, 124, 20, 20
        "teuf", "teufs", // 491, 33
        "fringues", // 3506
    )

    /**
     * Whether [word] is kept as typed: the switch on, French, and a word of [slang] (its part
     * after an apostrophe, `j'kiffe` reading `kiffe`).
     */
    fun keeps(word: String, language: SupportedLanguage?, switchOn: Boolean): Boolean =
        switchOn && language == SupportedLanguage.FRENCH && afterApostrophe(word) in slang

    /**
     * Whether the trie may replace the unknown [word] by a candidate costing [cost]: always with
     * the switch off or outside French, otherwise only when the word (after any apostrophe) is
     * shorter than [MINIMUM_LENGTH] or the cost below [MAXIMUM_COST].
     */
    fun allowsReplacement(word: String, cost: Double, language: SupportedLanguage?, switchOn: Boolean): Boolean {
        if (!switchOn || language != SupportedLanguage.FRENCH) return true
        return afterApostrophe(word).length < MINIMUM_LENGTH || cost < MAXIMUM_COST
    }

    /**
     * [decision] with a replacement the rule refuses turned into a suggestion: the typed word
     * stays, its candidates are offered. [candidates] are those the decision ranked.
     */
    fun applied(
        decision: CorrectionRanking.Decision,
        candidates: List<CorrectionCandidate>,
        word: String,
        language: SupportedLanguage?,
        switchOn: Boolean,
    ): CorrectionRanking.Decision {
        val replacement = decision.replacement ?: return decision
        val cost = candidates.firstOrNull { it.word == replacement }?.cost ?: return decision
        if (allowsReplacement(word, cost, language, switchOn)) return decision
        return CorrectionRanking.Decision(replacement = null, ranked = decision.ranked)
    }

    /** Lowercase NFC, so a decomposed accent (`kiffe` + U+0301) reads as the listed `kiffé`. */
    private fun afterApostrophe(word: String): String {
        val lowered = Normalizer.normalize(word, Normalizer.Form.NFC).lowercase(Locale.ROOT).replace('’', '\'')
        return lowered.substringAfterLast('\'')
    }
}
