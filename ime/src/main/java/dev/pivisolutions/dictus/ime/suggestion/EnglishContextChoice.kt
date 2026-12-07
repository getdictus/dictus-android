package dev.pivisolutions.dictus.ime.suggestion

import dev.pivisolutions.dictus.ime.language.ContextualHomograph
import java.util.Locale

/**
 * English words the context decides (#437): `its` or `it's`, `id` or `I'd`, `well` or `we'll`,
 * chosen with the English typing model's word pairs (`spatial/en.hextm`), on the space bar from
 * the word before, and once the next word is typed, by revising the word before.
 *
 * Port of iOS `EnglishContextChoice` (dictus-ios #1114, `DictusCore/Sources/DictusCore/
 * TextCorrection/EnglishContextChoice.swift`), itself from Hex (github.com/anomalyco/hex, `dev` at
 * `2f8c3b70`, MIT, Copyright (c) 2026 Christopher Langton), `AutocorrectEngine.swift`: the groups
 * and `contractionWords` (:1266-1286), the margins and costs (:1288-1303), `contextCost`
 * (:1311-1331), `contextChoice` (:1336-1355), `matchContextCase` (:1359-1363) and `revision`
 * (:1368-1383); `previousWord` from `AutocorrectEngine+Distance.swift:86-96`,
 * `withoutAddedCapitals` from `AutocorrectEngine.swift:1171-1175`, and `wont` → `won't` from the
 * table of sure fixes (`AutocorrectEngine+Dictionaries.swift:44`).
 *
 * WHY the word pairs and not a list per word: a pair model knows every word. "yes id" is
 * "yes I'd" because P(would | i) · P(i | yes) beats P(id | yes) by more than the margin, "the id"
 * stays because P(id | the) wins. One rule for every group.
 */
object EnglishContextChoice {

    /** The model's pair costs, in nats. [dev.pivisolutions.dictus.ime.spatial.TypingModel] is one. */
    interface WordPairs {
        /** -ln P([word] | [previous]) with the unigram backoff, or null when [word] is unknown. */
        fun cost(word: String, previous: String?): Double?

        fun hasPair(first: String, second: String): Boolean
    }

    /** The same letters with and without an apostrophe. `were`/`we're` is not one (Hex, :1263-1265). */
    val groups: List<List<String>> = listOf(
        listOf("id", "I'd"), listOf("ill", "I'll"), listOf("hell", "he'll"), listOf("shell", "she'll"),
        listOf("wed", "we'd"), listOf("lets", "let's"), listOf("well", "we'll"), listOf("its", "it's"),
    )

    /** The pairs barely spell contractions, so a contraction is scored as the words it stands for. */
    private val contractionWords: Map<String, List<List<String>>> = mapOf(
        "i'd" to listOf(listOf("i", "would"), listOf("i", "had")), "i'll" to listOf(listOf("i", "will")),
        "he'll" to listOf(listOf("he", "will")), "she'll" to listOf(listOf("she", "will")),
        "we'd" to listOf(listOf("we", "would"), listOf("we", "had")), "let's" to listOf(listOf("let", "us")),
        "we'll" to listOf(listOf("we", "will")), "it's" to listOf(listOf("it", "is"), listOf("it", "has")),
    )

    private val groupOf: Map<String, List<String>> =
        groups.flatMap { group -> group.map { it.lowercase(Locale.ROOT) to group } }.toMap()

    /** Nats the better word must win by: with the word before only, and once the next word is known. */
    private const val MARGIN_PREVIOUS = 3.0
    private const val MARGIN_NEXT = 1.5
    /** The same when the letters change too: no group has one today, kept so the rule reads as Hex's. */
    private const val LETTER_MARGIN_PREVIOUS = 6.0
    private const val LETTER_MARGIN_NEXT = 3.0
    /** -ln P of a word the model lacks. */
    private const val UNKNOWN_COST = 15.0
    /** How much likelier a sentence starts with a contraction's pronoun: the pairs have no sentence starts. */
    private const val SENTENCE_START = 3.0
    /** A next word that never follows "will", "would", "had" or "us" is evidence against the contraction. */
    private const val MISSING_FOLLOWER = 5.0
    private val richFollowers = setOf("will", "would", "had", "us")

    /** Contractions typed without their apostrophe whose spelling is too rare to be meant. Lowercase. */
    private val sureFixes = mapOf("wont" to "won't")

    /**
     * Characters of the anchor the text before the committed word must end with: as many as the
     * iOS rejection memory's position key reads (`AutocorrectRejectionMemory.keyLength`).
     */
    const val ANCHOR_LENGTH = 32

    /**
     * What the space bar writes for [word], which the engine keeps, or null to keep it: `wont` →
     * `won't`, or the word of a group the word before makes clearly likelier (Hex's
     * `contextChoice` with no next word, `AutocorrectEngine.swift:1066-1074`). [context] is the
     * text before the cursor, ending with [word]; [mayChange] is false for a learned word (lowercase).
     *
     * WHY only on a word the engine keeps: every rule develop has decides first and as before.
     */
    fun chosen(
        word: String,
        context: String,
        pairs: WordPairs?,
        hostAddsCapitals: Boolean,
        mayChange: (String) -> Boolean,
    ): String? {
        if (word.contains('\'') || word.contains('’') || !mayChange(word.lowercase(Locale.ROOT))) return null
        val chosen = sureFix(word) ?: if (isGroupWord(word) && !isAllCaps(word) && pairs != null) {
            choice(
                word, previousWord(context, word), next = null,
                startsSentence = ContextualHomograph.isAtSentenceStart(context, word), pairs = pairs,
            )
        } else {
            null
        }
        return chosen?.let { written(it, word, hostAddsCapitals) }
    }

    fun isGroupWord(word: String): Boolean = word.lowercase(Locale.ROOT) in groupOf

    /**
     * The word of [word]'s group the words around it make clearly likelier, cased as Hex cases it,
     * or null to keep [word]. [previous] and [next] are lowercase, null when there is none.
     */
    fun choice(word: String, previous: String?, next: String?, startsSentence: Boolean, pairs: WordPairs): String? {
        val lower = word.lowercase(Locale.ROOT)
        val group = groupOf[lower] ?: return null
        val own = cost(lower, previous, next, startsSentence, pairs)
        val best = group.filter { it.lowercase(Locale.ROOT) != lower }
            .map { it to cost(it.lowercase(Locale.ROOT), previous, next, startsSentence, pairs) }
            .minByOrNull { it.second } ?: return null
        val sameLetters = best.first.replace("'", "").lowercase(Locale.ROOT) == lower.replace("'", "")
        val margin = when {
            sameLetters && next == null -> MARGIN_PREVIOUS
            sameLetters -> MARGIN_NEXT
            next == null -> LETTER_MARGIN_PREVIOUS
            else -> LETTER_MARGIN_NEXT
        }
        if (own - best.second < margin) return null
        return matchContextCase(word, best.first)
    }

    /** -ln P(word | previous) + -ln P(next | word), a contraction as its words. Hex's `contextCost`. */
    private fun cost(word: String, previous: String?, next: String?, startsSentence: Boolean, pairs: WordPairs): Double {
        val expanded = contractionWords[word]
        val best = (expanded ?: listOf(listOf(word))).minOf { words ->
            var cost = pairs.cost(words[0], previous) ?: UNKNOWN_COST
            for (k in 1 until words.size) cost += pairs.cost(words[k], words[k - 1]) ?: UNKNOWN_COST
            if (next != null) {
                val last = words.last()
                cost += pairs.cost(next, last) ?: UNKNOWN_COST
                if (last in richFollowers && !pairs.hasPair(last, next)) cost += MISSING_FOLLOWER
            }
            cost
        }
        return if (expanded != null && startsSentence) best - SENTENCE_START else best
    }

    /** [target] cased as [word] reads: a capital first letter carries over, except the I of `I'd`. */
    internal fun matchContextCase(word: String, target: String): String {
        val first = word.firstOrNull() ?: return target
        if (!first.isUpperCase() || target.isEmpty()) return target
        return target.replaceFirstChar { it.uppercase(Locale.ROOT) }
    }

    /**
     * [fix] as the space bar writes it in place of [typed]: in a field that adds no capitals, a
     * capital [typed] lacks comes off (`id` → `i'd`). Null when that leaves [typed].
     */
    internal fun written(fix: String, typed: String, hostAddsCapitals: Boolean): String? {
        val result = if (hostAddsCapitals || typed.any(Char::isUpperCase)) fix else fix.lowercase(Locale.ROOT)
        return result.takeIf { it != typed }
    }

    /** The sure fix for [word] (`wont` → `won't`) with its first capital, or null; capitals stay. */
    fun sureFix(word: String): String? {
        val fix = sureFixes[word.lowercase(Locale.ROOT)] ?: return null
        if (isAllCaps(word)) return null
        return if (word.first().isUpperCase()) fix.replaceFirstChar { it.uppercase(Locale.ROOT) } else fix
    }

    /**
     * The word right before [token] at the end of [before], separated from it by spaces only,
     * lowercase, its curly apostrophe read as straight; null after punctuation or at the start.
     */
    fun previousWord(before: String, token: String): String? {
        var rest = if (before.endsWith(token)) before.dropLast(token.length) else before
        if (!rest.endsWith(' ')) return null
        rest = rest.trimEnd(' ')
        val word = rest.takeLastWhile { it.isLetter() || it == '\'' || it == '’' }.replace('’', '\'')
        return word.takeIf(String::isNotEmpty)?.lowercase(Locale.ROOT)
    }

    private fun isAllCaps(word: String) = word == word.uppercase(Locale.ROOT) && word != word.lowercase(Locale.ROOT)

    /** The word before the committed one, revised now that the next word follows it. */
    data class Revision(
        /** The text replaced: the word before, its spaces and the word committed, as in the editor. */
        val span: String,
        /** What is written instead: the revised word, the same spaces, the same word. */
        val replacement: String,
    )

    /**
     * The revision of the word before [word] (`well see` → `we'll see`), or null to leave it.
     *
     * [context] is the text before the cursor, ending with [word], which the space bar keeps.
     * [anchor] is the text before the cursor right after the space bar committed the word before:
     * the text before [word] must still be it, equal outright when either is shorter than
     * [ANCHOR_LENGTH], else on its last [ANCHOR_LENGTH] characters. A caret moved elsewhere or a
     * host that changed the text fails it, and nothing is deleted. Only an apostrophe-less word of
     * a group, never one in capitals, and only into its contraction.
     */
    fun revision(
        context: String,
        word: String,
        anchor: String?,
        pairs: WordPairs,
        hostAddsCapitals: Boolean,
        mayChange: (String) -> Boolean,
    ): Revision? {
        if (anchor == null || word.isEmpty() || !context.endsWith(word)) return null
        val before = context.dropLast(word.length)
        val shared = minOf(ANCHOR_LENGTH, anchor.length, before.length)
        if (anchor.length < ANCHOR_LENGTH || before.length < ANCHOR_LENGTH) {
            if (before != anchor) return null
        } else if (before.takeLast(shared) != anchor.takeLast(shared)) {
            return null
        }
        val head = before.trimEnd(' ')
        val spaces = before.length - head.length
        if (spaces == 0) return null
        val target = head.takeLastWhile { it.isLetter() || it == '\'' || it == '’' }
        if (
            target.length < 2 || target.length + spaces > shared ||
            target.contains('\'') || target.contains('’') || isAllCaps(target) ||
            !isGroupWord(target) || !mayChange(target.lowercase(Locale.ROOT))
        ) {
            return null
        }
        val targetContext = head
        val next = word.split(' ').first().lowercase(Locale.ROOT)
        val choice = choice(
            target, previousWord(targetContext, target), next,
            startsSentence = ContextualHomograph.isAtSentenceStart(targetContext, target), pairs = pairs,
        )?.takeIf { it.contains('\'') } ?: return null
        val revised = if (hostAddsCapitals || target.first().isUpperCase()) choice else choice.lowercase(Locale.ROOT)
        if (revised == target) return null
        val separator = " ".repeat(spaces)
        return Revision(target + separator + word, revised + separator + word)
    }
}
