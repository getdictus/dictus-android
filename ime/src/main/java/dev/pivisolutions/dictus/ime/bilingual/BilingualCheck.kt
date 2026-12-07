package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.suggestion.CorrectionProposal
import java.text.Normalizer
import java.util.Locale

/**
 * The bilingual check (#433): the active language corrects the word, and the other language of the
 * pair is asked when that correction may be wrong.
 *
 * Port of iOS `BilingualCheck` (dictus-ios #1020, #1086, #1116,
 * `DictusCore/Sources/DictusCore/LanguageDetection/BilingualCheck.swift`). The partner fallback, the
 * tie-break by the words before, the guard against a dictionary that takes any letters for a word,
 * and the rule that a word the other language knows stays as typed, with its two-letter exception,
 * come from Hex's `cautiousReplacement` (github.com/anomalyco/hex, branch `dev`,
 * `ios/HEXShared/FullKeyboard/AutocorrectEngine.swift`, MIT, Copyright (c) 2026 Christopher Langton).
 *
 * | Typed, French active | French alone | Rule | Written |
 * |---|---|---|---|
 * | `call` | `camp` | English `call` likelier than French `camp` ([BilingualKeepRule]) | `call` |
 * | `the` | `thé` | accents only; English `the` far likelier than French `thé` | `the` |
 * | `telephone` | `téléphone` | accents only; English `telephone` rarer than French `téléphone` | `téléphone` |
 * | `afraid`, after `I'm` | `aurais` | an English word after English words (Hex) | `afraid` |
 * | `teh` | nothing | English alone fixes it (Hex's fallback) | `the` |
 * | `wprk` | `porc` | both fix it; the words before are English (Hex's lean) | `work` |
 * | `tonight`, after `je sors` | `to light` | a split of a word English has (iOS #1071) | `tonight` |
 * | `its`, starting a sentence | `Ils` | an English word with no words before (Hex, iOS #1077) | `Its` |
 *
 * WHY two keep rules (iOS #1020): Hex keeps every word the other language knows, which lost the
 * accents of French words English knows bare (`reserve`, `cinema`, `telephone`) and kept typos that
 * are words of the other language (`boue` for `hour`). So the frequencies always decide, and Hex's
 * rule is added where the words before are in the other language, and at a sentence's start.
 */
object BilingualCheck {

    /**
     * How many nats likelier the other language must find the typed word than the active language
     * finds a correction that only puts accents back, for the word to stay. WHY a margin for accents
     * only: the accent rules decide from the previous word too (`avons reserve` is `réservé`),
     * which the frequencies alone do not see. `the`, 6 nats above French `thé`, stays.
     */
    const val ACCENT_MARGIN = 2.0

    /** Which rule decided, for the debug log and the tests. */
    enum class Rule {
        /** No working partner: the active language decides alone. */
        ALONE,

        /** The active language's proposal stands. */
        ACTIVE,

        /** The typed word stays: the other language likes it at least as much ([BilingualKeepRule]). */
        KEPT_FOR_OTHER,

        /** The typed word stays: a word of the other language, after words of the other language (Hex). */
        KEPT_OTHER_WORD,

        /** The typed word stays: the active language would split a word the other language has (iOS #1071). */
        KEPT_UNSPLIT,

        /**
         * The typed word stays: it starts its sentence, so no words before tell the languages apart,
         * and it is more the other language's than the active one's (iOS #1077: `Its` became `Ils`).
         */
        KEPT_AT_SENTENCE_START,

        /** Only the other language fixes the word. */
        OTHER_FIXES,

        /** Both fix it differently; the words before lean the other language. */
        OTHER_BY_LEAN,
        ;

        /** The rule leaves the word as typed. */
        val keeps: Boolean
            get() = this == KEPT_FOR_OTHER || this == KEPT_OTHER_WORD || this == KEPT_UNSPLIT ||
                this == KEPT_AT_SENTENCE_START
    }

    data class Decision(val proposal: CorrectionProposal?, val rule: Rule)

    /**
     * Decides [word].
     *
     * - [before]: the document before the cursor, for the lean.
     * - [active]: the language correcting the word.
     * - [other]: the other language of the pair, or null when it has no working dictionary ([isWorking]).
     * - [own]: the active language's proposal. Its argument says whether the other language knows the
     *   word as typed.
     * - [theirs]: the other language's proposal, asked only when the active language does not know the
     *   word and either has no fix or the words before lean the other language: it costs a second
     *   correction.
     */
    fun decide(
        word: String,
        before: String,
        active: LanguageEvidenceSource,
        other: LanguageEvidenceSource?,
        own: (otherKnowsWord: Boolean) -> CorrectionProposal?,
        theirs: () -> CorrectionProposal?,
    ): Decision {
        if (other == null) return Decision(own(false), Rule.ALONE)
        val otherKnows = knows(word, other)
        val ownProposal = own(otherKnows)
        val activeKnows = knows(word, active)
        // One-letter words stay the active language's, as in Hex: "a" is a word in both.
        val mayAskOther = !activeKnows && word.length >= 2

        val fix = (ownProposal as? CorrectionProposal.Autocorrect)?.correction
        if (fix == null) {
            // The active language keeps the word. Its partner may still fix a typo the active
            // language cannot ("teh" with French active), but never a word it has, nor one the
            // active language offered and found too unsure to write: French offers `déclare` for
            // `decalee` (meant `décalée`), English would write `declare`.
            val theirProposal = if (mayAskOther && !otherKnows) theirs() else null
            val theirFix = theirProposal?.correction()
            if (theirFix == null || offers(ownProposal, theirFix) || isNameGuess(theirFix, word)) {
                return Decision(ownProposal, Rule.ACTIVE)
            }
            return Decision(theirProposal, Rule.OTHER_FIXES)
        }
        // iOS #1071: a word the other language has is never split by the active one. The keep
        // rules below cannot see a split (no dictionary has `fra cement`). Hex does not split it
        // either: `cautiousReplacement` asks its own guesses, where its splits come from, for a
        // word the partner knows only when that word has two letters or is a sure fix.
        if (otherKnows && isSplit(fix, word)) return Decision(null, Rule.KEPT_UNSPLIT)
        val lean = LanguageLean.lean(before, word, active, other)
        // Hex's exception: a two-letter word is mostly an abbreviation or a slip in the other
        // dictionary, so the active language fixes it once the words before are in that language
        // ("fine for le" -> "fine for me").
        if (otherKnows && word.length >= 2 && !(word.length == 2 && lean < 0)) {
            val accentsOnly = accentless(fix) == accentless(word)
            if (frequencyKeeps(word, fix, active, other, accentsOnly)) return Decision(null, Rule.KEPT_FOR_OTHER)
            if (!accentsOnly && lean > 0 && prefersOther(word, active, other)) {
                return Decision(null, Rule.KEPT_OTHER_WORD)
            }
            // iOS #1077: at a sentence's start nothing before says which language the word is in,
            // so the frequencies above favour whichever language has the commoner neighbour (French
            // `ils` over English `its`). Hex keeps a word its partner knows wherever the lean is not
            // the active language's (`AutocorrectEngine.swift:893-913`, dev `974092ef`); the rule
            // here is that, at a sentence's start only. Three letters at least (`Ul` for `Il` is a
            // slip), and never a fix that keeps the typed letters, accents or an apostrophe put
            // back: `telephone` is `téléphone`, `cest` is `c'est` (Hex's sure fixes, `isSureFix`).
            if (!sameLetters(fix, word) && word.length >= 3 && LanguageLean.startsSentence(word, before) &&
                prefersOther(word, active, other)
            ) {
                return Decision(null, Rule.KEPT_AT_SENTENCE_START)
            }
        }
        // The lean first: it reads tries only, the partner's correction is a second engine.
        if (!mayAskOther || lean <= 0) return Decision(ownProposal, Rule.ACTIVE)
        val theirProposal = theirs()
        val theirFix = theirProposal?.correction()
        if (theirFix == null || theirFix.equals(fix, ignoreCase = true) || isNameGuess(theirFix, word)) {
            return Decision(ownProposal, Rule.ACTIVE)
        }
        return Decision(theirProposal, Rule.OTHER_BY_LEAN)
    }

    /**
     * Whether [source]'s dictionary has [word] as typed: the word itself, or an elision of the
     * language (`j'aime`) followed by a word it has.
     */
    fun knows(word: String, source: LanguageEvidenceSource): Boolean {
        val lowered = word.lowercase(Locale.ROOT).replace('’', '\'')
        if (source.logFrequency(lowered) != null) return true
        val apostrophe = lowered.lastIndexOf('\'')
        if (apostrophe < 0) return false
        if (lowered.substring(0, apostrophe + 1) !in source.language.profile.contractionPrefixes) return false
        val rest = lowered.substring(apostrophe + 1)
        return rest.isEmpty() || source.logFrequency(rest) != null
    }

    /**
     * Whether [source] can be a partner: a dictionary that takes any letters for a word would keep
     * every typo as "a word of the other language". Hex met one and checks the same nonsense word.
     */
    fun isWorking(source: LanguageEvidenceSource): Boolean = source.logFrequency("qzxjvkq") == null

    /**
     * [BilingualKeepRule], and the same comparison for a word the active language has too but
     * rarely: English has `je`, French near the top, and the English window changed `Je` into `Be`.
     * Not for accents put back on a word the active language has bare too: its accent rules chose
     * between two of its own spellings from the previous word (`j'ai rate` is `raté`).
     */
    private fun frequencyKeeps(
        word: String,
        fix: String,
        active: LanguageEvidenceSource,
        other: LanguageEvidenceSource,
        accentsOnly: Boolean,
    ): Boolean {
        val margin = if (accentsOnly) ACCENT_MARGIN else 0.0
        if (BilingualKeepRule.keepsTyped(word, fix, active, other, margin)) return true
        if (accentsOnly) return false
        val typed = lastSegment(word)
        val inActive = active.logFrequency(typed) ?: return false
        val inOther = other.logFrequency(typed) ?: return false
        val fixInActive = active.logFrequency(lastSegment(fix)) ?: return false
        return inOther > inActive && inOther >= fixInActive
    }

    /**
     * Whether the typed word is more the other language's than the active one's: the active language
     * lacks it, or has it less often. WHY not every word the other language knows, as Hex: the
     * English trie, built from books, holds French words (`fait`, `trop`, `je`), which would freeze
     * French corrections of them.
     */
    private fun prefersOther(word: String, active: LanguageEvidenceSource, other: LanguageEvidenceSource): Boolean {
        val typed = lastSegment(word)
        val inActive = active.logFrequency(typed) ?: return true
        val inOther = other.logFrequency(typed) ?: return true
        return inOther > inActive
    }

    /**
     * Whether the other language's fix is a name it guessed: a capital the typist did not type
     * (Hex #2186: "Ziri" became the partner's "Zuri").
     */
    private fun isNameGuess(fix: String, word: String): Boolean {
        val fixFirst = fix.firstOrNull() ?: return false
        val typedFirst = word.firstOrNull() ?: return false
        return fixFirst.isUpperCase() && !typedFirst.isUpperCase()
    }

    /** Whether [fix] writes the typed [word] as several words. An elision is no split: `j'ai` has no space. */
    private fun isSplit(fix: String, word: String): Boolean = ' ' in fix && ' ' !in word

    /** Whether [fix] writes the typed [word]'s letters, only with accents or apostrophes added. */
    private fun sameLetters(fix: String, word: String): Boolean =
        accentless(fix).filterNot(::isApostrophe) == accentless(word).filterNot(::isApostrophe)

    /** Whether [proposal] offers [word] in the bar, accents and case aside. */
    private fun offers(proposal: CorrectionProposal?, word: String): Boolean {
        val words = (proposal as? CorrectionProposal.Suggest)?.words ?: return false
        val target = accentless(word)
        return words.any { accentless(it) == target }
    }

    /** [word] lowercased, without its accents. Apostrophes stay: `s'hé` is not `she`. */
    internal fun accentless(word: String): String =
        Normalizer.normalize(word.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(combiningMarks, "")

    private fun isApostrophe(c: Char) = c == '\'' || c == '’'

    private fun CorrectionProposal.correction(): String? = (this as? CorrectionProposal.Autocorrect)?.correction

    private val combiningMarks = Regex("\\p{Mn}+")
}
