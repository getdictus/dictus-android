package dev.pivisolutions.dictus.core.vocabulary

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * When a spelling in History is the engine's attempt at a word the user typed. Port of iOS
 * `SpellingSimilarity` (#211, iOS #512), without the step 2 `spanScore`.
 *
 * WHY two measures and not one: the engine's mistakes are acoustic. `airmes` for `hermes` is two
 * substitutions in six letters, which no edit-distance threshold tight enough to keep `maison` and
 * `raison` apart will accept. What they share is how they sound, so the main measure is a
 * phonetic key in which French and English spellings of one sound meet. The edit distance stays
 * for what sound does not explain: a dropped or doubled letter in a long word (`whisperkitt`).
 *
 * The key is hand-written rather than Soundex or Phonex: each of those is built for one language,
 * and Soundex keeps the first letter, which is exactly what `airmes` / `hermes` changes.
 */
object SpellingSimilarity {

    private val COMBINING_MARKS = Regex("\\p{M}+")

    /** Case and diacritics folded, so `Parakít`, `parakit` and `PARAKIT` compare equal. */
    fun fold(word: String): String =
        Normalizer.normalize(word, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .lowercase(Locale.ROOT)

    /** The folded letters and digits only: `Whisper-Kit`, `whisper kit` and `whisperkit` are one skeleton. */
    fun skeleton(text: String): String = buildString {
        fold(text).codePoints().forEach { if (Character.isLetterOrDigit(it)) appendCodePoint(it) }
    }

    /** Multi-letter spellings first, longest first, so `eau` is read before `au`. */
    private val graphemes = listOf(
        "eau" to "o", "ou" to "u", "oo" to "u", "au" to "o",
        "ai" to "e", "ei" to "e", "ay" to "e", "ey" to "e",
        "ee" to "i", "ea" to "i",
        "ph" to "f", "qu" to "k", "ck" to "k", "sh" to "x", "ch" to "x",
        "th" to "t", "gn" to "n", "ce" to "se", "ci" to "si",
    )

    private val letters = mapOf(
        'c' to "k", 'q' to "k", 'y' to "i", 'z' to "s", 'w' to "v", 'x' to "ks", 'h' to "",
    )

    /** How a word sounds, approximately, in French or English: vowels kept, silent `h` and final `e` dropped, doubles collapsed. */
    fun phoneticKey(text: String): String {
        var key = skeleton(text)
        for ((spelling, sound) in graphemes) key = key.replace(spelling, sound)
        key = buildString { for (c in key) append(letters[c] ?: c.toString()) }
        val collapsed = StringBuilder()
        for (c in key) if (collapsed.lastOrNull() != c) collapsed.append(c)
        if (collapsed.length > 3 && collapsed.endsWith("e")) collapsed.setLength(collapsed.length - 1)
        return collapsed.toString()
    }

    /** Edits allowed between two skeletons: a quarter of the shorter, at least one. */
    fun allowedEdits(lhs: String, rhs: String): Int = max(1, min(length(lhs), length(rhs)) / 4)

    /**
     * Whether [candidate], a single word the engine wrote, is a spelling of [learned]: equal
     * skeletons, equal phonetic keys, or an edit distance within [allowedEdits]. The caller has
     * already dropped dictionary words. A score, lower is closer, or null when not a pair.
     */
    fun pairScore(candidate: String, learned: String): Int? {
        val lhs = skeleton(candidate)
        val rhs = skeleton(learned)
        if (length(lhs) < 3 || length(rhs) < 3) return null
        if (lhs == rhs) return 0
        val lhsKey = phoneticKey(candidate)
        if (lhsKey == phoneticKey(learned) && length(lhsKey) >= 3) return 1
        val allowed = allowedEdits(lhs, rhs)
        if (abs(length(lhs) - length(rhs)) > allowed) return null
        val distance = editDistance(lhs, rhs, allowed)
        return if (distance <= allowed) 1 + distance else null
    }

    /**
     * Whether [span], several words the engine wrote, is [learned] heard as more than one word
     * (`her mes`, `whisper kit`). Equal skeletons or keys only, never an edit distance: every word
     * of a span may be an ordinary word, and two of them joined land near far too many things.
     * Five letters at least: two short words joined (`de la`) spell too many things.
     */
    fun spanMatches(span: String, learned: String): Boolean {
        val lhs = skeleton(span)
        val rhs = skeleton(learned)
        if (length(lhs) < 5 || length(rhs) < 5) return false
        return lhs == rhs || phoneticKey(span) == phoneticKey(learned)
    }

    /**
     * Whether two folded spellings are one unknown word misheard twice: the grouping of the
     * History-only suggestions. One edit up to six characters, two from seven.
     */
    internal fun areNearSpellings(lhs: String, rhs: String): Boolean {
        val allowed = if (min(length(lhs), length(rhs)) >= 7) 2 else 1
        if (abs(length(lhs) - length(rhs)) > allowed) return false
        return editDistance(lhs, rhs, allowed) <= allowed
    }

    /** Levenshtein distance on code points, giving up past [limit] (the answer is then `limit + 1`). */
    internal fun editDistance(lhs: String, rhs: String, limit: Int): Int {
        val left = lhs.codePoints().toArray()
        val right = rhs.codePoints().toArray()
        if (left.isEmpty()) return right.size
        if (right.isEmpty()) return left.size
        var previous = IntArray(right.size + 1) { it }
        var current = IntArray(right.size + 1)
        for (i in left.indices) {
            current[0] = i + 1
            var rowMinimum = current[0]
            for (j in right.indices) {
                val substitution = previous[j] + if (left[i] == right[j]) 0 else 1
                current[j + 1] = minOf(previous[j + 1] + 1, current[j] + 1, substitution)
                rowMinimum = min(rowMinimum, current[j + 1])
            }
            if (rowMinimum > limit) return limit + 1
            val swap = previous
            previous = current
            current = swap
        }
        return previous[right.size]
    }

    /** Characters as a reader counts them, for text already composed or folded. */
    internal fun length(text: String): Int = text.codePointCount(0, text.length)
}
