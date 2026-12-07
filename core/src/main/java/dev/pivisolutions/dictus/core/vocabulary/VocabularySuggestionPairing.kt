package dev.pivisolutions.dictus.core.vocabulary

import java.text.Normalizer
import java.util.Locale

/** The longest run of words a learned word can be heard as: `whisper kit`, `her mes`. */
internal const val LONGEST_SPAN = 3

/** The id prefix of a paired suggestion. Ignoring it stores the id, so the same learned word is not offered again. */
internal const val PAIRED_ID_PREFIX = "learned:"

/**
 * One suggestion per learned word the engine got wrong at least once, iOS
 * `VocabularySuggestionMiner+Pairing` (#211).
 *
 * What counts as the engine getting it wrong:
 * - **one word** that is not a dictionary word and is a spelling of the learned word
 *   ([SpellingSimilarity.pairScore]). A dictionary word never pairs: the replacement would rewrite
 *   that word everywhere it is meant;
 * - **two or three words in a row**, inside one sentence, whose letters together are the learned
 *   word or sound like it ([SpellingSimilarity.spanMatches]). `her mes` is how `hermes` gets split.
 *
 * The learned word written right does not count (the `dictus` case from the iOS device trial).
 * Those occurrences are read for one thing only, the capitalisation of the term.
 */
internal fun VocabularySuggestionMiner.pairedSuggestions(
    tokenized: List<VocabularySuggestionMiner.Tokenized>,
    learnedWords: Collection<String>,
    excluded: Set<String>,
    ignored: Set<String>,
    cache: MutableMap<String, Boolean>,
): List<VocabularySuggestion> {
    val learned = usableLearnedWords(learnedWords, ignored)
    if (learned.isEmpty()) return emptyList()
    val learnedSet = learned.toSet()
    val bySkeleton = HashMap<String, String>()
    val byKey = HashMap<String, String>()
    // Sorted input, first writer wins: two learned words sharing a key resolve the same way every run.
    for (word in learned) {
        bySkeleton.putIfAbsent(SpellingSimilarity.skeleton(word), word)
        byKey.putIfAbsent(SpellingSimilarity.phoneticKey(word), word)
    }

    val tallies = HashMap<String, PairTally>()
    val singleMatches = HashMap<String, String?>()

    for (item in tokenized) {
        val tokens = item.tokens
        val dictation = item.dictation
        for ((index, token) in tokens.withIndex()) {
            val exact = learnedWord(token.text, learnedSet)
            if (exact != null) {
                tallies.getOrPut(exact) { PairTally(exact) }.recordExact(token.text, token.isSentenceInitial)
                continue
            }

            val word = candidateWord(token.text, cache)
            if (word != null &&
                VocabularySuggestionMiner.fold(word) !in excluded &&
                word.lowercase(Locale.ROOT) !in learnedSet
            ) {
                val target = singleMatches.getOrPut(word) { closestLearnedWord(word, learned) }
                if (target != null) {
                    tallies.getOrPut(target) { PairTally(target) }.add(word, dictation.id, dictation.createdAtMillis)
                }
            }

            for (length in 2..LONGEST_SPAN) {
                if (index + length > tokens.size) break
                val parts = tokens.subList(index, index + length)
                // A span stops at a sentence boundary, at a digit, and at the learned word itself.
                if (parts.drop(1).any { it.isSentenceInitial }) break
                if (parts.any { part -> part.text.any(Char::isDigit) }) break
                if (parts.any { learnedWord(it.text, learnedSet) != null }) break
                val surface = parts.joinToString(" ") { it.text }
                if (VocabularySuggestionMiner.fold(surface) in excluded) continue
                val target = bySkeleton[SpellingSimilarity.skeleton(surface)]
                    ?: byKey[SpellingSimilarity.phoneticKey(surface)]
                if (target == null || !SpellingSimilarity.spanMatches(surface, target)) continue
                tallies.getOrPut(target) { PairTally(target) }.add(surface, dictation.id, dictation.createdAtMillis)
            }
        }
    }

    return tallies.values
        .filter { it.records.isNotEmpty() }
        .map { it.suggestion() }
        .sortedWith(VocabularySuggestionMiner.RANKING)
}

/** The learned words worth pairing: composed, lowercase, three letters at least, no digit, not ignored. Sorted. */
internal fun usableLearnedWords(words: Collection<String>, ignored: Set<String>): List<String> =
    words.asSequence()
        .map { Normalizer.normalize(it, Normalizer.Form.NFC).lowercase(Locale.ROOT) }
        .filter { word ->
            SpellingSimilarity.length(SpellingSimilarity.skeleton(word)) >= VocabularySuggestionMiner.MINIMUM_LENGTH &&
                word.none(Char::isDigit) &&
                PAIRED_ID_PREFIX + word !in ignored
        }
        .toSortedSet()
        .toList()

/** The learned word a token writes exactly, ignoring case, with or without an elided article (`l'hermes`). */
internal fun learnedWord(text: String, learned: Set<String>): String? {
    val lower = text.lowercase(Locale.ROOT)
    if (lower in learned) return lower
    val index = lower.indexOfFirst { it in VocabularySuggestionMiner.APOSTROPHES }
    if (index < 0 || lower.substring(0, index) !in VocabularySuggestionMiner.ELISION_PREFIXES) return null
    val tail = lower.substring(index + 1)
    return if (tail in learned) tail else null
}

/** The learned word [candidate] is a spelling of, closest first, or null. */
internal fun closestLearnedWord(candidate: String, learned: List<String>): String? {
    var best: String? = null
    var bestScore = Int.MAX_VALUE
    for (word in learned) {
        val score = SpellingSimilarity.pairScore(candidate, word) ?: continue
        if (score < bestScore) {
            best = word
            bestScore = score
        }
    }
    return best
}

/** What History says about one learned word. */
internal class PairTally(private val learned: String) {
    private val variantCounts = HashMap<String, VocabularySuggestionMiner.FormCount>()
    val records = HashSet<Long>()
    private var occurrences = 0
    private var lastSeen = Long.MIN_VALUE

    /** The learned word written right, by surface form, mid-sentence only. */
    private val exactSurfaces = HashMap<String, Int>()

    fun add(variant: String, record: Long, date: Long) {
        variantCounts.merge(variant.lowercase(Locale.ROOT), VocabularySuggestionMiner.FormCount(variant, 1)) { old, new -> old.plus(new) }
        records += record
        occurrences += 1
        lastSeen = maxOf(lastSeen, date)
    }

    fun recordExact(surface: String, isSentenceInitial: Boolean) {
        if (isSentenceInitial) return
        exactSurfaces.merge(surface, 1, Int::plus)
    }

    /**
     * The user's own capitalisation when History has it mid-sentence (most frequent, then
     * alphabetical), the lowercase learned word otherwise.
     */
    private fun term(): String {
        val surface = exactSurfaces.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .firstOrNull()?.key
        return if (surface != null && surface.lowercase(Locale.ROOT) == learned) surface else learned
    }

    fun suggestion() = VocabularySuggestion(
        id = PAIRED_ID_PREFIX + learned,
        term = term(),
        forms = VocabularySuggestionMiner.rankedForms(variantCounts),
        occurrences = occurrences,
        dictationCount = records.size,
        lastSeen = lastSeen,
        looksLikeName = false,
    )
}
