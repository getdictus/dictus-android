package dev.pivisolutions.dictus.ime.suggestion

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * The learned words as the « Mots appris » screen shows them (#564, port of iOS
 * `LearnedWordReview`, getdictus/dictus-ios#820): the doubtful ones first, each with the common
 * word it is near, then all the others, alphabetically.
 *
 * WHY the screen needs doubts at all: a learned word is immune from autocorrect, so a typo kept
 * once by mistake (« maeche ») is never corrected again. This only points at the words worth a
 * look: nothing here deletes anything.
 *
 * A word is doubtful when it is **one change** from one of the [COMMON_WORD_COUNT] most common
 * words of the keyboard's language, or **two changes** once it has [TWO_CHANGES_FROM_LENGTH]
 * letters. A change is a letter added, removed or replaced, or two neighbouring letters swapped.
 * Words are compared without case, accents or apostrophes. The word shown is the nearest, then the
 * most common. Never doubtful: a word a shipped dictionary knows, whatever its language, and a word
 * under [MINIMUM_LENGTH] letters.
 *
 * iOS has one more rule: a capital past the first letter marks a name (« XCode »). Android stores
 * learned words in lowercase only, so it cannot tell, and « xcode » is shown as near « code ».
 */
object LearnedWordReview {
    /** Fewer letters than this and a word is never doubtful. */
    private const val MINIMUM_LENGTH = 5

    /** From this many letters, a word may be two changes from a common word. */
    private const val TWO_CHANGES_FROM_LENGTH = 8

    /** How many of the keyboard language's words count as common. */
    private const val COMMON_WORD_COUNT = 5_000

    /** One learned word, and the common word it is near when it is doubtful. */
    data class Entry(val word: String, val nearWord: String?) {
        val isDoubtful: Boolean get() = nearWord != null
    }

    private class CommonWord(val folded: IntArray, val letters: Long, val word: String, val frequency: Int)

    /**
     * What the rule compares against.
     *
     * @param commonWords the keyboard language's words with their frequency; the
     *   [COMMON_WORD_COUNT] most frequent are kept.
     * @param knownWords every word a shipped dictionary has, in any language.
     */
    class Lexicon(commonWords: Map<String, Int>, knownWords: Iterable<String>) {

        /** By folded length, so a word is compared only with those a change or two can reach. */
        private val candidatesByLength: Map<Int, List<CommonWord>> = commonWords.toList()
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
            .take(COMMON_WORD_COUNT)
            .map { (word, frequency) ->
                val letters = foldedLetters(word)
                CommonWord(letters, letterMask(letters), word, frequency)
            }
            // Elisions (« l' », « qu' ») and two-letter words are no one's typo target.
            .filter { it.folded.size >= 3 }
            .groupBy { it.folded.size }

        private val known: Set<String> = knownWords.mapTo(HashSet()) { folded(it) }

        /** The common word nearest to [word], or null when the word is not doubtful. */
        fun nearestCommonWord(word: String): String? {
            val letters = foldedLetters(word)
            if (letters.size < MINIMUM_LENGTH || folded(word) in known) return null
            val allowed = if (letters.size >= TWO_CHANGES_FROM_LENGTH) 2 else 1
            val mask = letterMask(letters)
            var best: CommonWord? = null
            var bestDistance = allowed + 1
            for (length in letters.size - allowed..letters.size + allowed) {
                for (candidate in candidatesByLength[length].orEmpty()) {
                    // A change alters which letters a word holds by two at most: most candidates
                    // are dropped here, before any alignment.
                    if (java.lang.Long.bitCount(mask xor candidate.letters) > 2 * allowed) continue
                    val distance = changes(candidate.folded, letters, allowed)
                    if (distance > allowed) continue
                    val current = best
                    if (current == null || isNearer(distance, candidate, bestDistance, current)) {
                        best = candidate
                        bestDistance = distance
                    }
                }
            }
            return best?.word
        }

        /** Fewer changes, then the more common, then the word itself: never the file's order. */
        private fun isNearer(distance: Int, candidate: CommonWord, currentDistance: Int, current: CommonWord): Boolean =
            when {
                distance != currentDistance -> distance < currentDistance
                candidate.frequency != current.frequency -> candidate.frequency > current.frequency
                else -> candidate.word < current.word
            }
    }

    /** The screen's list. Without a [lexicon] nothing is doubtful and the list is alphabetical. */
    fun entries(learned: Collection<String>, lexicon: Lexicon?): List<Entry> =
        learned.map { folded(it) to Entry(it, lexicon?.nearestCommonWord(it)) }
            .sortedWith(
                compareBy<Pair<String, Entry>> { !it.second.isDoubtful }.thenBy { it.first }.thenBy { it.second.word },
            )
            .map { it.second }

    private val accents = Regex("\\p{Mn}+")

    /** Case and accents folded, apostrophes left out: « Aujourd'hui » is « aujourdhui ». */
    private fun folded(word: String): String =
        Normalizer.normalize(word.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(accents, "")
            .replace("'", "")
            .replace("’", "")

    private fun foldedLetters(word: String): IntArray = folded(word).codePoints().toArray()

    /** One bit per letter, modulo 64: two words never look further apart than they are. */
    private fun letterMask(letters: IntArray): Long = letters.fold(0L) { mask, letter -> mask or (1L shl (letter % 64)) }

    /**
     * The changes from [left] to [right], giving up past [limit] (the answer is then `limit + 1`).
     * Two neighbouring letters swapped count once (optimal string alignment).
     */
    private fun changes(left: IntArray, right: IntArray, limit: Int): Int {
        if (abs(left.size - right.size) > limit) return limit + 1
        var beforePrevious = IntArray(right.size + 1)
        var previous = IntArray(right.size + 1) { it }
        var current = IntArray(right.size + 1)
        for (i in 1..left.size) {
            current[0] = i
            var rowMinimum = i
            for (j in 1..right.size) {
                val cost = if (left[i - 1] == right[j - 1]) 0 else 1
                var value = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                if (i > 1 && j > 1 && left[i - 1] == right[j - 2] && left[i - 2] == right[j - 1]) {
                    value = minOf(value, beforePrevious[j - 2] + 1)
                }
                current[j] = value
                rowMinimum = minOf(rowMinimum, value)
            }
            if (rowMinimum > limit) return limit + 1
            val recycled = beforePrevious
            beforePrevious = previous
            previous = current
            current = recycled
        }
        return minOf(previous[right.size], limit + 1)
    }
}
