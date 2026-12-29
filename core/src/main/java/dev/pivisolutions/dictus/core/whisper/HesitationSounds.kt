package dev.pivisolutions.dictus.core.whisper

import dev.pivisolutions.dictus.core.vocabulary.VocabularyReplacer

/**
 * Takes "euh", "hum", "um" out of a dictation and closes the gap they leave (#582): « un petit,
 * euh, peut-être » → « un petit, peut-être », « Euh, je pense » → « Je pense ».
 *
 * Port of iOS `HesitationSounds` (dictus-ios #1379), same output for the same input. Change the
 * rule there first.
 *
 * It removes pure sounds and nothing else. "ben", "bah", "hein", "bon", "voilà", "tu vois",
 * "like" and "you know" carry meaning and always stay. It never adds a word.
 *
 * Only in French and English: "um" is a common word in German and in Portuguese, so any other
 * language is returned unchanged.
 *
 * WHY `[\s\p{Z}]` in the patterns: Swift's `\s` covers the French no-break spaces U+00A0 and
 * U+202F, Java's does not.
 */
object HesitationSounds {

    /**
     * Each sound with its lengthened forms ("ummm", "hmmm"). "hum" is not in the English list: it
     * is a word there ("the hum of the fridge").
     */
    private val ENGLISH_SOUNDS = Regex("uh+|um+|uhm+|erm+|hm+|mm+", RegexOption.IGNORE_CASE)

    /** Not the English sounds: Pierre approved these five only. */
    private val FRENCH_SOUNDS = Regex("eu+h+|heu+|hum+|hm+|mm+h+", RegexOption.IGNORE_CASE)

    /** In capitals these are names, not sounds: "HM Treasury", "UM Montpellier". */
    private val ACRONYMS = setOf("HM", "MM", "UH", "UM")

    /** The two-letter forms are also units, "in mm", so they go only where a pause is clear. */
    private val SHORT_FORMS = setOf("hm", "mm")

    /** The units that "mm" and "hm" are listed with: "cm, mm, km". Both signs for micro. */
    private val OTHER_UNITS = setOf("nm", "\u00B5m", "\u03BCm", "cm", "dm", "m", "km", "inch", "inches")

    private const val QUOTES = "«»“”‘’()[]\""
    private const val DASHES = "-‐‑–—"
    private const val TERMINATORS = ".!?…"

    private val FREE_GAP = Regex("""^(?:,|–|—|…|\.{2,})$""")
    private val ALONE_BEFORE = Regex("""(?:^|[\s\p{Z},–—…«“‘(\["]|\.\.)$""")
    private val ALONE_AFTER = Regex("""^(?:$|[\s\p{Z},;:.!?–—…»”’)\]"])""")
    private val PAUSE_BEFORE = Regex("""[,;.!?…][»”’"]*[\s\p{Z}]*[«“"]?[\s\p{Z}]*$""")
    private val PAUSE_AT_START = Regex("""^[\s\p{Z}]*[«“"]?[\s\p{Z}]*$""")
    private val PAUSE_AFTER = Regex("""^[\s\p{Z}]*[,;:.!?…–—»”"\n-]""")
    private val STRAIGHT_QUOTE_OPENS = Regex("""(?:^|[\s\p{Z}])"$""")
    private val CLOSES = Regex("""^(?:[»”’)\]]|"[\s\p{Z},;:.!?…–—»”’)\]])""")
    private val COMMA_BEFORE_CLOSING = Regex("""^,(?=[\s\p{Z}]*[»”’)\]"])""")
    private val ATTACHED_MARK = Regex("""(?:^|[^.])\.$|[:;-]$""")
    private val LOOSE_END = Regex("""[ \t\u00A0\u202F,\-‐‑–—]+$""")

    /**
     * [text] without its hesitation sounds. Empty when it held nothing else.
     *
     * In doubt the text stays: a sound left in is a small fault, a lost word or symbol is not.
     * Beside a sound, only spaces, commas and the marks of [merged] can go.
     *
     * @param languageCode "fr", "fr-FR", "en-US"… Any other language leaves the text as it is.
     * @param protecting ranges of [text] to leave as written, in ascending order: what the custom
     *   vocabulary wrote ([VocabularyReplacer.Outcome.writtenRanges]).
     */
    fun removed(text: String, languageCode: String, protecting: List<IntRange> = emptyList()): String {
        val sounds = when (languageCode.lowercase().take(2)) {
            "fr" -> FRENCH_SOUNDS
            "en" -> ENGLISH_SOUNDS
            else -> return text
        }
        val sentence = Sentence.of(text, protecting)
        val words = sentence.words
        // gaps[i] comes before word i, gaps[i + 1] after it.
        val gaps = words.map { it.gapBefore } + sentence.trailing

        val isSound = words.indices.map { index ->
            val word = words[index].text
            sounds.matches(word) &&
                word !in ACRONYMS && !words[index].isProtected &&
                standsAlone(gaps[index], gaps[index + 1], isFirst = index == 0, isLast = index == words.lastIndex) &&
                !isQuoted(gaps[index], gaps[index + 1]) &&
                (word.lowercase() !in SHORT_FORMS || isPause(index, words, gaps))
        }
        if (true !in isSound) return text

        val output = StringBuilder()
        var gap = gaps[0]
        var capitalizesNext = false
        for (index in words.indices) {
            val word = words[index].text
            val after = gaps[index + 1]
            if (isSound[index]) {
                val left = Before.of(gap, opensText = output.isEmpty())
                val right = After.of(after, endsText = index == words.lastIndex)
                // A capital that opened a sentence passes to the word that now opens it, but
                // not past a closing quote: "We go. Um" she said.
                if (left.opensSentence && word.first().isUpperCase()) capitalizesNext = true
                if (output.isNotEmpty() && right.closes) capitalizesNext = false
                gap = merged(left, right)
            } else {
                val takesCapital = capitalizesNext && word == word.lowercase() && !words[index].isProtected &&
                    isPlainWord(word, before = gap, after = after, isLast = index == words.lastIndex)
                output.append(gap).append(if (takesCapital) capitalized(word) else word)
                capitalizesNext = false
                gap = after
            }
        }
        // Nothing but sounds and punctuation is silence; an emoji beside them is not.
        if (output.isEmpty() && gap.all { isSeparator(it) || it in QUOTES }) return ""
        output.append(gap)
        // A sound that ended the text leaves its full stop or its quote, never a comma or a space.
        return if (isSound.last()) output.replace(LOOSE_END, "") else output.toString()
    }

    private fun capitalized(word: String): String {
        val first = VocabularyReplacer.graphemes(word).first()
        return first.uppercase() + word.substring(first.length)
    }

    // --- The words ---

    private class Word(
        val text: String,
        /** The characters between the previous word (or the start) and this one. */
        val gapBefore: String,
        val isProtected: Boolean,
    )

    /**
     * A text cut into words and the separators between them, so the characters around a removed
     * word come back exactly as they were. Port of iOS `SpokenNumberSentence`, `keepsSpansWhole`.
     */
    private class Sentence(val words: List<Word>, val trailing: String) {

        private enum class Kind { LETTERS, DIGITS, SYMBOL, PROTECTED }

        companion object {
            /**
             * A word is a run of letters, a run of digits, one of the symbols a unit is written
             * with (€, $, %, °), or a whole range of [protecting], its symbols and spaces included
             * ("@alice"). Everything else is separator.
             */
            fun of(text: String, protecting: List<IntRange>): Sentence {
                val words = ArrayList<Word>()
                val gap = StringBuilder()
                val current = StringBuilder()
                var currentKind: Kind? = null

                fun flush() {
                    if (current.isEmpty()) return
                    words += Word(current.toString(), gap.toString(), currentKind == Kind.PROTECTED)
                    gap.clear()
                    current.clear()
                    currentKind = null
                }

                var offset = 0
                var nextRange = 0
                for (character in VocabularyReplacer.graphemes(text)) {
                    while (nextRange < protecting.size && protecting[nextRange].last < offset) {
                        flush()
                        nextRange++
                    }
                    val isProtected = nextRange < protecting.size && offset in protecting[nextRange]
                    val kind = if (isProtected) Kind.PROTECTED else kindOf(character)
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
                return Sentence(words, trailing = gap.toString())
            }

            private fun kindOf(character: String): Kind? = when {
                Character.isAlphabetic(character.codePointAt(0)) -> Kind.LETTERS
                VocabularyReplacer.isWordCharacter(character) -> Kind.DIGITS
                character in SYMBOLS -> Kind.SYMBOL
                else -> null
            }

            private val SYMBOLS = setOf("€", "$", "%", "°")
        }
    }

    // --- Is it a sound? ---

    /**
     * Whether nothing is attached to the word: "uh-huh", "d'euh", "@um", "um.com" and "mm/s" are
     * not hesitations. Dashes and dots may touch it: "I—um—think", "well...um...yes".
     */
    private fun standsAlone(before: String, after: String, isFirst: Boolean, isLast: Boolean): Boolean {
        fun isFree(gap: String) = gap.any(::isSpace) || FREE_GAP.containsMatchIn(gap)
        return (isFirst || isFree(before)) && (isLast || isFree(after)) &&
            ALONE_BEFORE.containsMatchIn(before) && ALONE_AFTER.containsMatchIn(after)
    }

    /**
     * Whether the sound stands alone in quotes or brackets, « il a dit "euh" »: then it is quoted,
     * not hesitated. Its own punctuation may come before the closing mark: “Um,”.
     */
    private fun isQuoted(before: String, after: String): Boolean {
        val closing = after.firstOrNull { !isSpace(it) && it !in ".,!?…:;" }
        if (before.lastOrNull() == '"') return closing == '"'
        val closer = when (before.lastOrNull { !isSpace(it) }) {
            '«' -> '»'
            '“' -> '”'
            '‘' -> '’'
            '(' -> ')'
            '[' -> ']'
            else -> return false
        }
        return closing == closer
    }

    /**
     * Whether "mm" or "hm" is a pause and not a unit: it opens a sentence or follows a comma, a
     * semicolon or a full stop, it has a mark of its own, and no unit is listed beside it.
     * "Hm, yes" and "five, mm, maybe six", but not "in mm.", "mm is the unit" or "cm, mm, km".
     */
    private fun isPause(index: Int, words: List<Word>, gaps: List<String>): Boolean {
        // The "m" of "I'm" is not a metre.
        fun isUnit(index: Int) = words.getOrNull(index)
            ?.let { it.text.lowercase() in OTHER_UNITS && it.gapBefore != "'" && it.gapBefore != "’" } == true
        val isFollowed = index == words.lastIndex || PAUSE_AFTER.containsMatchIn(gaps[index + 1])
        val isPreceded = PAUSE_BEFORE.containsMatchIn(gaps[index]) ||
            (index == 0 && PAUSE_AT_START.containsMatchIn(gaps[index]))
        return isFollowed && isPreceded && !isUnit(index - 1) && !isUnit(index + 1)
    }

    // --- What stays around it ---

    private fun isNewline(c: Char): Boolean = c in "\n\r\u000B\u000C\u0085\u2028\u2029"

    private fun isSpace(c: Char): Boolean = c.isWhitespace() || isNewline(c)

    private fun isMark(c: Char): Boolean = c in TERMINATORS || c in ";:" || c in DASHES

    /** The only characters that may go with a sound. */
    private fun isSeparator(c: Char): Boolean = isSpace(c) || c == ',' || isMark(c)

    /** How much a run of separators separates its two sides. */
    private enum class Strength {
        COMMA, DASH, MARK, TERMINATOR;

        companion object {
            fun of(separator: String): Strength = when {
                separator.any { it in TERMINATORS } -> TERMINATOR
                separator.any { it in ";:" } -> MARK
                separator.any(::isMark) -> DASH
                else -> COMMA
            }
        }
    }

    /** The gap before a sound: [kept] up to its last symbol, then only separators. */
    private class Before(
        val kept: String,
        val separator: String,
        /** Whether the sound opens its text, its quote, its line or its sentence. */
        val opens: Boolean,
        val opensSentence: Boolean,
    ) {
        companion object {
            fun of(gap: String, opensText: Boolean): Before {
                val separator = gap.takeLastWhile(::isSeparator)
                val kept = gap.dropLast(separator.length)
                val opensQuote = kept.isNotEmpty() && kept.last() in "«“‘([" ||
                    STRAIGHT_QUOTE_OPENS.containsMatchIn(kept) && separator.none(::isSpace)
                // A bracket inside a sentence opens none: "we go (Um, maybe)".
                val opensBracket = kept.isNotEmpty() && kept.last() in "([" && Strength.of(kept) != Strength.TERMINATOR
                return Before(
                    kept = kept,
                    separator = separator,
                    opens = opensText || opensQuote,
                    opensSentence = opensText || (opensQuote && !opensBracket) ||
                        Strength.of(separator) == Strength.TERMINATOR || separator.any(::isNewline),
                )
            }
        }
    }

    /**
     * The gap after a sound: only separators, then [kept] from its first symbol. A mark attached to
     * what follows is part of it: "-5", ".5", ":)".
     */
    private class After(
        val separator: String,
        val kept: String,
        /** Whether [kept] begins with a closing quote or bracket. */
        val closes: Boolean,
    ) {
        companion object {
            fun of(gap: String, endsText: Boolean): After {
                var start = gap.indexOfFirst { !isSeparator(it) }.let { if (it < 0) gap.length else it }
                // A mark before a closing quote ends the sentence, « oui, euh ? », but ":)" is a smiley.
                val isSmiley = start in 1 until gap.length && gap[start] == ')' && gap[start - 1] in ":;-"
                val isClosing = start < gap.length && gap[start] in "»”’)]\""
                if (isSmiley || !isClosing && (start < gap.length || !endsText)) {
                    val runStart = start - gap.take(start).takeLastWhile(::isMark).length
                    if (runStart > 0 && isSpace(gap[runStart - 1])) start = runStart
                }
                val kept = gap.substring(start)
                return After(
                    separator = gap.substring(0, start),
                    kept = kept,
                    // A straight quote closes unless the next word touches it.
                    closes = CLOSES.containsMatchIn(kept) || (endsText && kept.firstOrNull() == '"'),
                )
            }
        }
    }

    /**
     * The one gap that replaces the two around a removed sound: every symbol and line break of
     * both, and one separator between them. The stronger one stays, the first when they are equal,
     * so the sound's own comma goes with it: « un petit euh, peut-être » → « un petit peut-être »,
     * “red”, um. → “red”.
     */
    private fun merged(left: Before, right: After): String {
        val breaks = right.separator.dropWhile { !isNewline(it) }
        if (left.opens) return left.kept + left.separator.trimmedBefore(breaks) + breaks + right.kept
        if (right.closes) {
            // (now! Um) → (now!), « Oui, euh » → « Oui »
            val strongest = if (Strength.of(right.separator) > Strength.of(left.separator)) right.separator else left.separator
            val mark = if (Strength.of(strongest) >= Strength.MARK) strongest.filterNot(::isNewline).trimmed() else ""
            val lines = (left.separator + right.separator).filter(::isNewline)
            val space = right.separator.takeLastWhile { isSpace(it) && !isNewline(it) }
            return left.kept + mark + lines + space + right.kept
        }
        if (left.separator.any(::isNewline) || Strength.of(right.separator) <= Strength.of(left.separator)) {
            // "yes,um, no" keeps the space of its second gap.
            val needsSpace = left.separator.isNotEmpty() && !isSpace(left.separator.last()) &&
                right.separator.isNotEmpty() && isSpace(right.separator.last())
            val separator = left.separator + if (needsSpace && breaks.isEmpty()) " " else ""
            return left.kept + separator.trimmedBefore(breaks) + breaks + right.kept
        }
        // “Stop!” um. → “Stop!”: the sentence already has its end.
        if (Strength.of(left.kept) == Strength.TERMINATOR && Strength.of(right.separator) == Strength.TERMINATOR) {
            return left.kept + breaks.ifEmpty { " " } + right.kept
        }
        // “red,” um. → “red”.
        return left.kept.replace(COMMA_BEFORE_CLOSING, "") + right.separator + right.kept
    }

    /**
     * Whether a capital suits the word: not "@alice", ".gitignore", "--help", "alice@example.com"
     * or "km/h". An ellipsis before the word is not part of it.
     */
    private fun isPlainWord(word: String, before: String, after: String, isLast: Boolean): Boolean {
        val isAttached = before.isNotEmpty() && before.last().let { it !in QUOTES && !isSeparator(it) } ||
            ATTACHED_MARK.containsMatchIn(before)
        val isAddress = !isLast && after.none(::isSpace) && after.isNotEmpty() && after.first() in "@./_\\:"
        return !isAttached && !isAddress && word !in OTHER_UNITS && word !in SHORT_FORMS
    }

    /** Without the spaces, commas and dashes at its end. */
    private fun String.trimmed(): String =
        dropLastWhile { (isSpace(it) && !isNewline(it)) || it == ',' || it in DASHES }

    /** Without them only when a line break follows. */
    private fun String.trimmedBefore(breaks: String): String = if (breaks.isEmpty()) this else trimmed()
}
