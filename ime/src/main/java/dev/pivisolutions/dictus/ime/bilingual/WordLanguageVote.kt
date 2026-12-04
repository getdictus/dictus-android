package dev.pivisolutions.dictus.ime.bilingual

import java.util.Locale

/**
 * How much better the primary language explains a typed word than the secondary, in nats: positive
 * leans primary, negative secondary, near zero for a word both have (`table`, `train`, `on`) (#433).
 *
 * Port of iOS `WordLanguageVote` (dictus-ios #1010,
 * `DictusCore/Sources/DictusCore/LanguageDetection/WordLanguageVote.swift`), with iOS's parameters,
 * measured in iOS #1007. Rare words both languages reach vote at most [WEAK_CLIP] ([isWeak]).
 */
object WordLanguageVote {

    /** One word cannot outvote the window on its own: an English loanword in a French sentence votes at most this much. */
    private const val CLIP = 4.0

    /** A word the language reaches only by correcting it is weaker evidence than one it has. */
    private const val TYPO_PENALTY = 3.0

    /** A word the language cannot even correct. */
    private const val UNREACHABLE = -16.0

    /** Weight of the bigram score of the word after the previous one. */
    private const val BIGRAM_WEIGHT = 2.0

    /** An elision (`c'`, `j'`, `qu'`...) or a contraction the language expands. */
    private const val ELISION_BONUS = 3.0

    /** The vote of weak evidence ([isWeak]): near zero, as for any word both languages have. */
    private const val WEAK_CLIP = 1.0

    /**
     * The log-frequency from which a word is common in its language: about its 1,000 commonest
     * words on [TrieFrequencyScale] (iOS: French `demain` −4.46, English `call` −4.75).
     */
    private const val COMMON_FLOOR = -5.0

    /** iOS `WordLanguageVote.swift:35-46`. */
    fun vote(
        word: String,
        previous: String?,
        primary: LanguageEvidenceSource,
        secondary: LanguageEvidenceSource,
    ): Double {
        val inPrimary = reading(word, previous, primary)
        val inSecondary = reading(word, previous, secondary)
        val difference = inPrimary.score - inSecondary.score
        val bound = if (isWeak(difference, inPrimary, inSecondary)) WEAK_CLIP else CLIP
        return difference.coerceIn(-bound, bound)
    }

    /**
     * Whether the word says little about the language, so that it votes near zero (iOS
     * `WordLanguageVote.swift:64-72`):
     * - a word the primary has as typed, which the secondary explains better but has only as a rare
     *   word: the tries come from different corpora, so the frequencies of a rare word both have do
     *   not compare (iOS: a fresh French keyboard read `Test bug` as English);
     * - a typo both languages only reach by correcting it, into a word the leading language rarely
     *   uses (iOS: `Jaihate` voted English for `navigate` against French `lainage`).
     */
    private fun isWeak(difference: Double, primary: Reading, secondary: Reading): Boolean {
        val leading = if (difference >= 0) primary else secondary
        val secondaryFrequency = secondary.targetFrequency
        if (difference < 0 && primary.hasAsTyped && secondaryFrequency != null && secondaryFrequency < COMMON_FLOOR) {
            return true
        }
        if (!primary.corrected || !secondary.corrected || leading.elided) return false
        val frequency = leading.targetFrequency ?: return false
        return frequency < COMMON_FLOOR
    }

    /**
     * The word that ends [before], lowercase, or null when [before] ends with no word (a full stop,
     * a line break): the previous word a vote reads its bigram after. Hex's `TypingWord.previousWord`,
     * as the spatial decoder reads it, except that only spaces and tabs are skipped: a word on the
     * line before is another sentence's (`ce\n` then `soir` is no `ce soir`).
     */
    fun previousWord(before: String): String? =
        before.trimEnd { it == ' ' || it == '\t' || it == '\u00A0' }
            .takeLastWhile { it.isLetter() || it == '\'' || it == '’' }
            .lowercase(Locale.ROOT)
            .ifEmpty { null }

    /** How well [source]'s language explains the typed word, in nats. */
    internal fun evidence(word: String, previous: String?, source: LanguageEvidenceSource): Double =
        reading(word, previous, source).score

    /** One language's reading of a typed word: its score, the word it reads it as, and how. */
    private data class Reading(
        /** How well the language explains the typed word, in nats. */
        val score: Double,
        /** The log-frequency of the word it reads, or null when it reaches none. */
        val targetFrequency: Double?,
        /** Whether an elision or contraction of the language counted. */
        val elided: Boolean = false,
        /** The language has the word as typed (after an elision). */
        val hasAsTyped: Boolean = false,
        /** The language reaches the word only by correcting it. */
        val corrected: Boolean = false,
    )

    /** iOS `WordLanguageVote.swift:93-127`. */
    private fun reading(word: String, previous: String?, source: LanguageEvidenceSource): Reading {
        var typed = word.lowercase(Locale.ROOT).replace('’', '\'')
        var bonus = 0.0
        val apostrophe = typed.lastIndexOf('\'')
        if (apostrophe >= 0) {
            val elision = typed.substring(0, apostrophe + 1)
            typed = typed.substring(apostrophe + 1)
            if (elision in source.language.profile.contractionPrefixes) bonus += ELISION_BONUS
        }
        if (typed.isEmpty()) return Reading(bonus, null, elided = bonus > 0)
        val hasAsTyped = source.logFrequency(typed) != null

        var target: String? = null
        var penalty = 0.0
        if (hasAsTyped) {
            target = typed
        } else {
            val accented = source.accentExpansion(typed)
            if (accented != null) {
                target = accented
            } else {
                val contraction = source.contractionExpansion(typed)
                if (contraction != null) {
                    target = lastSegment(contraction)
                    bonus += ELISION_BONUS
                } else {
                    val correction = source.correction(typed)
                    if (correction != null) {
                        target = lastSegment(correction)
                        penalty = TYPO_PENALTY
                    }
                }
            }
        }
        val frequency = target?.takeIf(String::isNotEmpty)?.let(source::logFrequency)
            ?: return Reading(UNREACHABLE + bonus, null, elided = bonus > 0)

        var score = frequency - penalty + bonus
        val context = previous?.let(::lastSegment)
        if (!context.isNullOrEmpty()) score += BIGRAM_WEIGHT * source.bigram(target, context)
        return Reading(score, frequency, elided = bonus > 0, hasAsTyped = hasAsTyped, corrected = penalty > 0)
    }
}
