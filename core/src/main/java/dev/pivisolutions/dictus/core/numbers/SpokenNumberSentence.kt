package dev.pivisolutions.dictus.core.numbers

import dev.pivisolutions.dictus.core.vocabulary.VocabularyReplacer
import java.text.Normalizer

/**
 * A text cut into words and the separators between them, so a rewrite of some words can put every
 * other character back exactly as it was. Port of iOS `SpokenNumberSentence`, read by
 * [SpokenNumbers] and by `HesitationSounds`.
 */
internal class SpokenNumberSentence private constructor(
    val words: List<Word>,
    /** The characters after the last word. */
    val trailing: String,
) {

    class Word(
        /** As written. */
        val text: String,
        /** The characters between the previous word (or the start) and this one. */
        val gapBefore: String,
        /** Where the word starts in the text. */
        val start: Int,
        val isProtected: Boolean,
        /** Whether the word is a run of digits. */
        val isDigits: Boolean,
    ) {
        /**
         * Lowercased, for the lexicon. Empty for a protected word: no lexicon holds the empty
         * string, so no rule can read the word as a number, take it into a span or rewrite it.
         *
         * WHY composed: Swift holds « é » and « e » with a combining accent equal, Kotlin does not.
         */
        val key: String by lazy(LazyThreadSafetyMode.NONE) {
            if (isProtected) "" else Normalizer.normalize(text.lowercase(), Normalizer.Form.NFC)
        }
    }

    /** The words [from] until [until] with the gaps between them, as written. */
    fun original(from: Int, until: Int): String = buildString {
        for (index in from until until) {
            if (index > from) append(words[index].gapBefore)
            append(words[index].text)
        }
    }

    /**
     * Whether the gap before word [index] lets it continue a number: one or more spaces, or one
     * hyphen. A comma, a full stop or a new line ends the number.
     */
    fun joinsNumber(index: Int): Boolean {
        val gap = words[index].gapBefore
        return gap == "-" || (gap.isNotEmpty() && gap.all { it == ' ' })
    }

    private enum class Kind {
        LETTERS, DIGITS, SYMBOL,

        /** A whole protected range. */
        SPAN;

        companion object {
            private val SYMBOLS = setOf("€", "$", "%", "°")

            fun of(character: String): Kind? = when {
                Character.isAlphabetic(character.codePointAt(0)) -> LETTERS
                VocabularyReplacer.isWordCharacter(character) -> DIGITS
                character in SYMBOLS -> SYMBOL
                else -> null
            }
        }
    }

    companion object {
        /**
         * A word is a run of letters, a run of digits, or one of the symbols a unit is written
         * with (€, $, %, °). Everything else is separator.
         *
         * @param protecting ranges of [text], in ascending order. A word touching one is protected.
         * @param keepsSpansWhole makes each range one protected word, its symbols and spaces
         *   included ("@alice"), instead of protecting the words in it.
         */
        fun of(
            text: String,
            protecting: List<IntRange> = emptyList(),
            keepsSpansWhole: Boolean = false,
        ): SpokenNumberSentence {
            val words = ArrayList<Word>()
            val gap = StringBuilder()
            val current = StringBuilder()
            var currentKind: Kind? = null
            var offset = 0
            var nextRange = 0

            fun flush() {
                if (current.isEmpty()) return
                val start = offset - current.length
                while (nextRange < protecting.size && protecting[nextRange].last < start) nextRange++
                words += Word(
                    text = current.toString(),
                    gapBefore = gap.toString(),
                    start = start,
                    isProtected = nextRange < protecting.size && protecting[nextRange].first < offset,
                    isDigits = currentKind == Kind.DIGITS,
                )
                gap.clear()
                current.clear()
                currentKind = null
            }

            var nextSpan = if (keepsSpansWhole) 0 else protecting.size
            for (character in VocabularyReplacer.graphemes(text)) {
                while (nextSpan < protecting.size && protecting[nextSpan].last < offset) {
                    flush()
                    nextSpan++
                }
                val isInSpan = nextSpan < protecting.size && offset in protecting[nextSpan]
                val kind = if (isInSpan) Kind.SPAN else Kind.of(character)
                if (kind != currentKind || kind == Kind.SYMBOL) flush()
                if (kind == null) {
                    gap.append(character)
                } else {
                    current.append(character)
                    currentKind = kind
                }
                offset += character.length
            }
            flush()
            return SpokenNumberSentence(words, trailing = gap.toString())
        }
    }
}
