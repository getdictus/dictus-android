package dev.pivisolutions.dictus.core.vocabulary

import java.text.Normalizer
import java.util.Locale

/**
 * The deterministic miner behind « Analyser mes transcriptions ». Port of iOS
 * `VocabularySuggestionMiner` (#211, iOS #512).
 *
 * Two sources of evidence, in this order:
 * 1. **Paired** ([pairedSuggestions], in `VocabularySuggestionPairing.kt`): the words the keyboard
 *    learned are spellings the user typed. Each is the correct spelling; History is searched for
 *    the engine's attempts at it, one word or a span of up to three. History alone found mostly
 *    names already spelled right on iOS: the engine's mistakes are real words, and History never
 *    holds the correct spelling.
 * 2. **History-only**: a word that is not a dictionary word, not part of a link or an e-mail
 *    address, carries no digit, is not already in the vocabulary, and was not ignored. Near
 *    spellings are grouped, and groups seen in at least two dictations kept. Ranked after every
 *    paired suggestion.
 *
 * WHY the dictionary is injected: the app asks the keyboard's spellcheck tries, which are native
 * and unavailable to a JVM test. The predicate keeps this class pure, and lets the tests say
 * exactly which words count as known.
 *
 * History holds the text after the vocabulary pass, so a variant the user already taught Dictus
 * never shows up, and its term does. That is why the exclusion covers terms as well as variants.
 *
 * @param isKnownWord whether a word is in a dictionary of the user's languages, or learned by the
 *   keyboard. Called once per distinct spelling, after every cheaper filter.
 */
class VocabularySuggestionMiner(private val isKnownWord: (String) -> Boolean) {

    /** One History record, as much of it as the miner reads. */
    data class Dictation(val id: Long, val text: String, val createdAtMillis: Long)

    /** A word as it stands in a transcript. */
    internal data class Token(
        val text: String,
        /** At the start of the text, of a line, or after `.`, `!`, `?` or `…`: a capital there is not a name's. */
        val isSentenceInitial: Boolean,
    )

    internal class Tokenized(val dictation: Dictation, val tokens: List<Token>)

    /**
     * The ranked suggestions for this History.
     *
     * @param vocabulary every stored entry, switched on or off: a term the user already wrote down
     *   is not a suggestion, whatever its switch says.
     * @param ignored folded spellings and ids the user dismissed ([VocabularySuggestionIgnoreList]).
     */
    fun suggestions(
        dictations: List<Dictation>,
        learnedWords: Collection<String> = emptyList(),
        vocabulary: List<VocabularyEntry>,
        ignored: Set<String>,
        limit: Int = DEFAULT_LIMIT,
    ): List<VocabularySuggestion> {
        val excluded = vocabularyKeys(vocabulary) + ignored
        val cache = HashMap<String, Boolean>()
        val tokenized = dictations.map { Tokenized(it, tokens(it.text)) }

        val paired = pairedSuggestions(tokenized, learnedWords, excluded, ignored, cache)
        // A spelling already explained by a learned word is not shown again as an unknown word.
        val explained = excluded + paired.flatMap { suggestion -> suggestion.forms.map(::fold) }
        val historyOnly = historyOnlySuggestions(tokenized, explained, cache)
        return (paired + historyOnly).take(maxOf(0, limit))
    }

    private fun historyOnlySuggestions(
        tokenized: List<Tokenized>,
        excluded: Set<String>,
        cache: MutableMap<String, Boolean>,
    ): List<VocabularySuggestion> {
        val tallies = HashMap<String, Tally>()
        for (item in tokenized) {
            for (token in item.tokens) {
                val word = candidateWord(token.text, cache) ?: continue
                val key = fold(word)
                if (key in excluded) continue
                tallies.getOrPut(key) { Tally(key) }
                    .add(word, item.dictation.id, item.dictation.createdAtMillis, token.isSentenceInitial)
            }
        }
        return group(tallies.values.toList())
            .filter { it.records.size >= MINIMUM_DICTATIONS }
            .map { it.suggestion() }
            .sortedWith(RANKING)
    }

    // Filtering one token

    /** The word a token stands for, or null when it is not a candidate. The dictionary is asked last. */
    internal fun candidateWord(raw: String, cache: MutableMap<String, Boolean>): String? {
        if (raw.codePoints().anyMatch(::isNumber)) return null
        val word = strippedWord(raw, cache) ?: return null
        if (SpellingSimilarity.length(word) < MINIMUM_LENGTH) return null
        if (known(word, cache)) return null
        // A compound whose every part is a word (`peut-être`, `Jean-Pierre`) is ordinary text.
        val parts = word.split('-').filter { it.isNotEmpty() }
        if (parts.size > 1 && parts.all { known(it, cache) }) return null
        return word
    }

    /** The token without an elided article in front or a possessive behind, unless the whole is a word (`aujourd'hui`). */
    private fun strippedWord(raw: String, cache: MutableMap<String, Boolean>): String? {
        val index = raw.indexOfFirst { it in APOSTROPHES }
        if (index < 0) return raw
        if (known(raw, cache)) return null
        val head = raw.substring(0, index)
        val tail = raw.substring(index + 1)
        if (head.lowercase(Locale.ROOT) in ELISION_PREFIXES && tail.isNotEmpty()) return tail
        if (tail.lowercase(Locale.ROOT) == "s" && head.isNotEmpty()) return head
        return raw
    }

    internal fun known(word: String, cache: MutableMap<String, Boolean>): Boolean =
        cache.getOrPut(word) { isKnownWord(word) }

    /** What the History says about one folded spelling, then about one group. */
    internal class Tally(val key: String) {
        /** Count per surface spelling, keyed by its lowercase form: `Parakit` and `parakit` are one form. */
        val formCounts = HashMap<String, FormCount>()
        val records = HashSet<Long>()
        var occurrences = 0
        var lastSeen = Long.MIN_VALUE
        private var hasLowercase = false
        private var hasNameLikeCapital = false

        fun add(form: String, record: Long, date: Long, isSentenceInitial: Boolean) {
            val lower = form.lowercase(Locale.ROOT)
            formCounts.merge(lower, FormCount(form, 1), FormCount::plus)
            records += record
            occurrences += 1
            lastSeen = maxOf(lastSeen, date)
            if (form == lower) {
                hasLowercase = true
            } else if (isLikelyProperNoun(form, isSentenceInitial)) {
                hasNameLikeCapital = true
            }
        }

        fun absorb(other: Tally) {
            for ((lower, entry) in other.formCounts) formCounts.merge(lower, entry, FormCount::plus)
            records += other.records
            occurrences += other.occurrences
            lastSeen = maxOf(lastSeen, other.lastSeen)
            hasLowercase = hasLowercase || other.hasLowercase
            hasNameLikeCapital = hasNameLikeCapital || other.hasNameLikeCapital
        }

        fun suggestion() = VocabularySuggestion(
            id = key,
            term = null,
            forms = rankedForms(formCounts),
            occurrences = occurrences,
            dictationCount = records.size,
            lastSeen = lastSeen,
            looksLikeName = hasNameLikeCapital && !hasLowercase,
        )
    }

    /** One surface spelling and how often it was seen. */
    internal data class FormCount(val spelling: String, val count: Int) {
        /**
         * Two spellings differing only by case are shown as the lowercase one when there is one
         * (a capital is often only the start of a sentence), the first seen otherwise.
         */
        fun plus(other: FormCount): FormCount {
            val lowerFirst = spelling != spelling.lowercase(Locale.ROOT) &&
                other.spelling == other.spelling.lowercase(Locale.ROOT)
            return FormCount(if (lowerFirst) other.spelling else spelling, count + other.count)
        }
    }

    companion object {

        /** A word seen in one dictation only is not a pattern: a one-off is far more often a name said once. */
        const val MINIMUM_DICTATIONS = 2

        /** Shorter tokens are interjections, initials and elided articles; edit distance means nothing there. */
        const val MINIMUM_LENGTH = 3

        /** The screen shows the top ten, and refills as the user adds or ignores. */
        const val DEFAULT_LIMIT = 10

        /** French elided articles and pronouns: `l'parakit` is the word `parakit`. */
        internal val ELISION_PREFIXES = setOf("l", "d", "j", "m", "n", "s", "t", "c", "qu", "jusqu", "lorsqu", "puisqu")

        internal val APOSTROPHES = setOf('\'', '’')
        private val JOINERS = setOf('\'', '’', '-')
        private const val SENTENCE_ENDS = ".!?…"

        /** The comparison form: case and diacritics folded, for grouping, exclusion and ignoring. */
        fun fold(word: String): String = SpellingSimilarity.fold(word)

        // Tokenising

        /** The words of a transcript, links and e-mail addresses removed. */
        internal fun tokens(text: String): List<Token> = tokensOfClean(cleaned(text))

        /**
         * The text the tokenizer reads: composed, so a decomposed `é` from a paste counts as the same
         * word, and with links and e-mail addresses replaced by a space.
         */
        internal fun cleaned(text: String): String = removingLinks(Normalizer.normalize(text, Normalizer.Form.NFC))

        /**
         * A word is a run of letters, digits and combining marks, with an apostrophe or a hyphen kept
         * when it joins two of them (`aujourd'hui`, `peut-être`).
         */
        private fun tokensOfClean(clean: String): List<Token> {
            val tokens = ArrayList<Token>()
            val current = StringBuilder()
            var sentenceInitial = true
            var nextIsSentenceInitial = true

            fun flush() {
                while (current.isNotEmpty() && current.last() in JOINERS) current.setLength(current.length - 1)
                if (current.isNotEmpty()) {
                    tokens += Token(current.toString(), sentenceInitial)
                    nextIsSentenceInitial = false
                }
                current.setLength(0)
            }

            var index = 0
            while (index < clean.length) {
                val codePoint = clean.codePointAt(index)
                index += Character.charCount(codePoint)
                if (Character.isLetter(codePoint) || isNumber(codePoint) || isMark(codePoint)) {
                    if (current.isEmpty()) sentenceInitial = nextIsSentenceInitial
                    current.appendCodePoint(codePoint)
                } else if (codePoint < 0x10000 && codePoint.toChar() in JOINERS && current.isNotEmpty()) {
                    current.appendCodePoint(codePoint)
                } else {
                    flush()
                    if (isNewline(codePoint) || (codePoint < 0x10000 && codePoint.toChar() in SENTENCE_ENDS)) {
                        nextIsSentenceInitial = true
                    }
                }
            }
            flush()
            return tokens
        }

        private val EMAIL = Regex("[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}-]+(?:\\.[\\p{L}\\p{N}-]+)+")

        /** A scheme, `www.`, or a host ending in a known top-level domain: `dictus.app` goes, `etc.` stays. */
        private val LINK = Regex(
            "(?i)(?:\\b(?:https?|ftp)://\\S+|\\bwww\\.\\S+|" +
                "\\b[\\p{L}\\p{N}-]+(?:\\.[\\p{L}\\p{N}-]+)*\\.(?:com|net|org|edu|gov|io|app|dev|ai|co|me|info|biz|" +
                "fr|de|es|it|uk|us|eu|be|ch|ca|nl|pt|br|lu|at|xyz|tech|site|online|cloud|page|link|tv|ly)\\b(?:/\\S*)?)",
        )

        /**
         * The text with every link and e-mail address replaced by a space, iOS `NSDataDetector`,
         * so the words on either side stay apart.
         */
        internal fun removingLinks(text: String): String = text.replace(EMAIL, " ").replace(LINK, " ")

        private fun isNumber(codePoint: Int): Boolean = when (Character.getType(codePoint)) {
            Character.DECIMAL_DIGIT_NUMBER.toInt(), Character.LETTER_NUMBER.toInt(), Character.OTHER_NUMBER.toInt() -> true
            else -> false
        }

        private fun isMark(codePoint: Int): Boolean = when (Character.getType(codePoint)) {
            Character.NON_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt() -> true
            else -> false
        }

        private fun isNewline(codePoint: Int): Boolean =
            codePoint == '\n'.code || codePoint == '\r'.code || codePoint == 0x85 || codePoint == 0x2028 || codePoint == 0x2029

        /**
         * iOS `ProperNounGuard.isLikelyProperNoun`: an all-caps acronym anywhere, or a capitalised
         * word of three letters or more mid-sentence.
         */
        internal fun isLikelyProperNoun(word: String, isAtSentenceStart: Boolean): Boolean {
            if (word.isEmpty() || !word.codePoints().allMatch(Character::isLetter)) return false
            val length = SpellingSimilarity.length(word)
            if (length >= 2 && word.codePoints().allMatch(Character::isUpperCase)) return true
            if (isAtSentenceStart || length < 3) return false
            val first = word.codePointAt(0)
            return Character.isUpperCase(first) &&
                word.substring(Character.charCount(first)).codePoints().allMatch(Character::isLowerCase)
        }

        // Keys

        /**
         * Every word of every term and variant, folded, plus each whole field. Word by word because
         * History holds `Parakeet v3` after the pass, and its token `Parakeet` must not come back.
         */
        internal fun vocabularyKeys(vocabulary: List<VocabularyEntry>): Set<String> {
            val keys = HashSet<String>()
            for (entry in vocabulary) {
                for (field in listOf(entry.term) + entry.variants) {
                    keys += fold(field)
                    for (token in tokens(field)) keys += fold(token.text)
                }
            }
            return keys
        }

        // Grouping and ranking

        /**
         * Near spellings joined behind the most frequent one. Leader-based rather than transitive:
         * with chaining, `abcd` - `abce` - `abfe` would pull two unrelated words into one group.
         */
        internal fun group(tallies: List<Tally>): List<Tally> {
            val ordered = tallies.sortedWith(
                compareByDescending<Tally> { it.records.size }.thenByDescending { it.occurrences }.thenBy { it.key },
            )
            val leaders = ArrayList<Tally>()
            for (tally in ordered) {
                val leader = leaders.firstOrNull { SpellingSimilarity.areNearSpellings(it.key, tally.key) }
                if (leader != null) leader.absorb(tally) else leaders += tally
            }
            return leaders
        }

        /** Most frequent first, then alphabetical. */
        internal fun rankedForms(counts: Map<String, FormCount>): List<String> =
            counts.values.sortedWith(compareByDescending<FormCount> { it.count }.thenBy { it.spelling }).map { it.spelling }

        /**
         * Words that do not look like names first; then more dictations, more spellings, more
         * occurrences, more recent, and the id as the last tie-break.
         */
        internal val RANKING: Comparator<VocabularySuggestion> = compareBy<VocabularySuggestion> { it.looksLikeName }
            .thenByDescending { it.dictationCount }
            .thenByDescending { it.forms.size }
            .thenByDescending { it.occurrences }
            .thenByDescending { it.lastSeen }
            .thenBy { it.id }
    }
}
