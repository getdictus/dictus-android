package dev.pivisolutions.dictus.ime.suggestion

import dev.pivisolutions.dictus.ime.language.ElisionLetter
import dev.pivisolutions.dictus.ime.language.LanguageProfile
import dev.pivisolutions.dictus.ime.language.allowsElision
import java.util.Locale

/**
 * The engine side of [ElisionLetter] (#436, port of iOS `ElisionLetterAutocorrect`): what Space
 * does with `c'c'est`, `k'experiéce` and `L'IA` when the elision-letter switch is on. Each
 * reading goes back through the engine's own check, so the word after the apostrophe gets every
 * existing rule (accents, the onset rule, the trie).
 */
internal object ElisionLetterCorrection {

    /** What the engine's check says of one word, as Space reads it. */
    data class Checked(
        /** What Space writes in its place, or null to keep it. */
        val correction: String?,
        val isKnownWord: Boolean,
        val suggestions: List<String>,
    )

    /** The engine's answers, for the active dictionary and the words before. */
    interface Lookup {
        fun wordExists(word: String): Boolean
        fun check(word: String): Checked
        fun bigramScore(previousWord: String, word: String): Int
    }

    sealed interface Decision {
        /** Kept as typed, whatever the trie reads in it: an acronym after an elision. */
        data object Keep : Decision

        /** Written in place of the typed word, [suggestions] first the one Space applies. */
        data class Correct(val correction: String, val suggestions: List<String>) : Decision
    }

    /**
     * The decision for [input], or null to leave it to the rest of the engine (always for a word
     * without an apostrophe, a language without elisions, and a word the dictionary holds whole).
     */
    fun decide(
        input: String,
        profile: LanguageProfile,
        previousWord: String?,
        cost: (Char, Char) -> Float,
        lookup: Lookup,
    ): Decision? {
        if (input.none { it == '\'' || it == '’' }) return null
        val rule = ElisionLetter.of(profile.elisionOnset) ?: return null
        if (ElisionLetter.isAcronymAfterElision(input)) return Decision.Keep
        if (lookup.wordExists(input)) return null

        rule.withoutDoubleElision(input)?.let { single ->
            val shown = single.capitalizedLike(input)
            val checked = lookup.check(shown)
            val corrected = checked.correction ?: shown
            // `d'd'vptre` keeps no reading: French never elides before a consonant.
            if (!profile.allowsElision(corrected)) return null
            return Decision.Correct(corrected, (listOf(corrected) + checked.suggestions).distinct())
        }

        val misplaced = rule.misplaced(input, cost) ?: return null
        val rest = misplaced.rest.lowercase(Locale.ROOT)
        val previous = previousWord?.lowercase(Locale.ROOT)
        val readings = misplaced.letters.filter { rule.allows(it, previous) }.mapNotNull { letter ->
            val candidate = "$letter'$rest"
            val checked = lookup.check(candidate)
            // No correction is "already right" only for a word the dictionary has.
            val written = checked.correction?.lowercase(Locale.ROOT)
                ?: candidate.takeIf { checked.isKnownWord }
                ?: return@mapNotNull null
            if (!written.startsWith("$letter'") || !profile.allowsElision(written)) return@mapNotNull null
            ElisionLetter.Reading(
                letter = letter,
                written = written,
                afterPrevious = previous?.let { lookup.bigramScore(it, written) } ?: 0,
                afterPrefix = lookup.bigramScore("$letter'", written.substring(2)),
            )
        }
        val ranked = rule.ranked(readings).map { it.written.capitalizedLike(input) }
        val best = ranked.firstOrNull() ?: return null
        return Decision.Correct(best, ranked)
    }

    /** Uppercases only the first character, as typed: `C'c'est` gives `C'est`, never `C'Est`. */
    private fun String.capitalizedLike(typed: String): String =
        if (typed.firstOrNull()?.isUpperCase() == true) replaceFirstChar { it.uppercaseChar() } else this
}
