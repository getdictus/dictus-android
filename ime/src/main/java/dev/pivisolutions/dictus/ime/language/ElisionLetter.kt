package dev.pivisolutions.dictus.ime.language

import java.util.Locale

/**
 * The prefix of an elision, read like any other typed letter (#436, port of dictus-ios #1079 and
 * #1108), always on, as on iOS:
 *
 * - **A doubled elision is never kept:** `c'c'est` → `c'est`. Each piece is valid on its own, so
 *   the corrector, which checks only what follows the last apostrophe, kept it.
 * - **The letter before the apostrophe is corrected** when it is not an elision and a key next
 *   to it is: `k'experiéce` → `l'expérience`, `que k'ai` → `que j'ai`, `f'accord` → `d'accord`.
 *   Before, the whole word went to the corrector, which left `k'experiéce` or dropped the prefix.
 * - **An acronym after an elision is kept as typed:** `L'IA` stays `L'IA`, not `L'ai`.
 *
 * Pure: the caller hands in the key distances and the dictionary's answers.
 */
data class ElisionLetter(
    /** The elision prefixes, lowercase, each ending with its apostrophe: `d'`, `qu'`. */
    val prefixes: Set<String>,
    /**
     * The one-letter elisions without their apostrophe, most frequent first (iOS
     * `fr_frequency.json`: l', d', n', s', t', then j', c', m'). The last tie-break.
     */
    val letters: List<Char>,
) {
    /** A word typed with one letter before its only apostrophe, that letter not an elision. */
    data class Misplaced(
        /** What follows the apostrophe, as typed. */
        val rest: String,
        /** The elisions to try in its place, most frequent first: `k` → `l`, `j`. */
        val letters: List<Char>,
    )

    /** One way to write the word with an elision letter, and what the n-grams say of it. */
    data class Reading(
        val letter: Char,
        /** The word as the corrector writes it with that letter: `l'expérience`. */
        val written: String,
        /** The bigram score of [written] after the previous word (`je` `l'ai`). */
        val afterPrevious: Int,
        /** The bigram score of what follows the apostrophe after the prefix (`j'` `ai`). */
        val afterPrefix: Int,
    )

    /**
     * `c'c'est` → `c'est`: the word from its last elision prefix on, when every piece before it
     * is an elision prefix too. Null for one elision or none (`aujourd'hui`, `presqu'île`), or
     * when nothing follows the last apostrophe. Keeps the typed letters.
     */
    fun withoutDoubleElision(word: String): String? {
        val apostrophes = word.indices.filter { isApostrophe(word[it]) }
        if (apostrophes.size < 2 || apostrophes.last() + 1 >= word.length) return null
        var start = 0
        for (apostrophe in apostrophes) {
            if (normalized(word.substring(start, apostrophe + 1)) !in prefixes) return null
            start = apostrophe + 1
        }
        return word.substring(apostrophes[apostrophes.size - 2] + 1)
    }

    /**
     * The elision letters [word]'s first letter may stand for: the keys next to it that are
     * elisions. Null when the word has no such prefix, or no neighbour is an elision.
     *
     * Two kinds of words are left alone, which iOS does not skip: the Android dictionary does not
     * hold them, so on the host probe of #436 they became other words. A capital after the
     * apostrophe is a name (`O'Neill` gave `L'oeil`), and `y'` and `p'` are spoken French's own
     * elisions (`y'en` gave `t'en`, `p'tite` gave `l'otite`).
     *
     * @param cost the distance between two keys of the active layout (`KeyboardProximity`).
     */
    fun misplaced(word: String, cost: (Char, Char) -> Float): Misplaced? {
        val lowered = word.lowercase(Locale.ROOT)
        if (lowered.length < 3 || !isApostrophe(lowered[1]) || !lowered[0].isLetter()) return null
        if (lowered.drop(2).any(::isApostrophe) || "${lowered[0]}'" in prefixes) return null
        if (lowered[0] in SPOKEN_ELISIONS || word[2].isUpperCase()) return null
        val typed = lowered[0]
        val candidates = letters.filter { cost(typed, it) <= NEIGHBOUR_COST }
        if (candidates.isEmpty()) return null
        return Misplaced(rest = word.substring(2), letters = candidates)
    }

    /**
     * Whether [letter] may stand for the typed one after [previousWord]: `je j'ai` is never
     * French, so after `je` the `j` is not a reading (`je k'ai` → `je l'ai`).
     */
    fun allows(letter: Char, previousWord: String?): Boolean =
        !(letter == 'j' && previousWord?.lowercase(Locale.ROOT) == "je")

    /** The readings best first: seen after the previous word, then after the prefix, then the more frequent elision. */
    fun ranked(readings: List<Reading>): List<Reading> {
        fun rank(letter: Char) = letters.indexOf(letter).let { if (it < 0) letters.size else it }
        return readings.sortedWith(
            compareByDescending<Reading> { it.afterPrevious }
                .thenByDescending { it.afterPrefix }
                .thenBy { rank(it.letter) },
        )
    }

    companion object {
        /**
         * A key at most this far from the typed one, on `KeyboardProximity`'s scale, is a
         * neighbour: 0.4 beside it, 0.5 diagonally, 0.8 two keys away.
         */
        const val NEIGHBOUR_COST = 0.5f

        private val FREQUENCY_ORDER = listOf('l', 'd', 'n', 's', 't', 'j', 'c', 'm')

        /** `y'a`, `y'en`, `p'tit`: written as typed, never read as a slip. */
        private val SPOKEN_ELISIONS = setOf('y', 'p')

        /** The rule for a language that elides, or null. */
        fun of(onset: ElisionOnset?): ElisionLetter? = onset?.let {
            ElisionLetter(it.prefixes, FREQUENCY_ORDER.filter { letter -> "$letter'" in it.prefixes })
        }

        /**
         * `L'IA`, `d'UX`, `l'ONU`: the part after the last apostrophe has two or more
         * characters, all capital letters, and the elision before it is letters. `L'ia`, `l'A`
         * and `l'O2` are not acronyms. Port of iOS `ProperNounGuard.isAcronymAfterElision`.
         */
        fun isAcronymAfterElision(word: String): Boolean {
            val apostrophe = word.indexOfLast(::isApostrophe)
            if (apostrophe <= 0) return false
            val head = word.substring(0, apostrophe)
            val tail = word.substring(apostrophe + 1)
            return head.all(Char::isLetter) && tail.length >= 2 &&
                tail.all { it.isLetter() && it.isUpperCase() }
        }

        private fun isApostrophe(char: Char) = char == '\'' || char == '’'

        private fun normalized(text: String) = text.lowercase(Locale.ROOT).replace('’', '\'')
    }
}
