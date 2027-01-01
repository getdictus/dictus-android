package dev.pivisolutions.dictus.core.whisper

import dev.pivisolutions.dictus.core.numbers.SpokenNumbers
import java.util.Locale

/**
 * Turns dictated punctuation cues ("virgule", "question mark", "à la ligne"...) into the marks
 * they name for French and English transcripts, and ensures French spacing before `!`, `?`, `;`,
 * and `:` (including marks emitted directly by Parakeet or Whisper).
 *
 * Port of `getdictus/dictus-desktop#127` (`src-tauri/src/spoken_punctuation.rs`), extended with
 * French spacing on ASR-emitted high punctuation (#569).
 */
object SpokenPunctuation {

    /** Punctuation an engine may have put around a cue that a punctuation mark supersedes. */
    private val SENTENCE_PUNCTUATION = setOf(',', '.', ';', ':', '!', '?', '…')

    /** Punctuation dropped after a break: Whisper ends "retour à la ligne." with a period. */
    private val BREAK_ABSORBED = setOf(',', '.', ';', ':')

    /** High punctuation marks that take a preceding space in French typography. */
    private val FRENCH_HIGH_MARKS = setOf('!', '?', ';', ':')

    /** Opening delimiters after which French spacing must not be inserted (e.g. `"(?)"`). */
    private val OPENING_DELIMITERS = setOf('(', '[', '{', '«', '“')

    /** Closing delimiters that may immediately follow a prose colon (e.g. `"(Attention:)"`). */
    private val COLON_CLOSING_DELIMITERS = setOf(')', ']', '}', '»', '”', '’', '"', '\'')

    /** Trailing punctuation characters that can sit outside a URL token (e.g. `"https://dictus.app!"`). */
    private val URL_TRAILING_PUNCTUATION = setOf('!', '?', ';', ':', '.', ',', '…', ')', ']', '}', '"', '”', '’', '»')

    private enum class Mark(
        val glyph: String,
        val isPunctuation: Boolean,
        val capitalizesNext: Boolean,
        val isHigh: Boolean,
    ) {
        Comma(glyph = ",", isPunctuation = true, capitalizesNext = false, isHigh = false),
        Period(glyph = ".", isPunctuation = true, capitalizesNext = true, isHigh = false),
        Question(glyph = "?", isPunctuation = true, capitalizesNext = true, isHigh = true),
        Exclamation(glyph = "!", isPunctuation = true, capitalizesNext = true, isHigh = true),
        Semicolon(glyph = ";", isPunctuation = true, capitalizesNext = false, isHigh = true),
        LineBreak(glyph = "\n", isPunctuation = false, capitalizesNext = true, isHigh = false),
        Paragraph(glyph = "\n\n", isPunctuation = false, capitalizesNext = true, isHigh = false),
        PeriodLineBreak(glyph = ".\n", isPunctuation = true, capitalizesNext = true, isHigh = false),
        ;

        fun absorbsAfter(): Set<Char> = if (isPunctuation) SENTENCE_PUNCTUATION else BREAK_ABSORBED
    }

    /**
     * Words are lowercase with ASCII apostrophes. A neighbour listed in [blockedPrev] /
     * [blockedNext] means the cue words are used as ordinary words ("un point de vue"), so
     * nothing converts.
     */
    private class Cue(
        val words: List<String>,
        val mark: Mark,
        val blockedPrev: Set<String> = emptySet(),
        val blockedNext: Set<String> = emptySet(),
        /**
         * Whisper writes "À la ligne" as "A la ligne" at the start of a sentence; anywhere else
         * "a la ligne" is the verb ("il a la ligne fixe").
         */
        val sentenceStartOnly: Boolean = false,
    )

    private class Language(
        val cues: List<Cue>,
        /** Previous words that make any cue of this language a noun. */
        val blockedPrev: Set<String>,
        val blockedPrevSuffixes: List<String>,
        /** Components of hyphenated compound number words (e.g. "trente-deux"). */
        val compoundNumberParts: Set<String>,
        val spaceBeforeHighMarks: Boolean,
    )

    private val FR_NOUN_MODIFIERS = setOf(
        "bon", "mauvais", "seul", "dernier", "dernière", "premier", "première",
        "petit", "grand", "gros", "vrai", "beau", "meilleur", "nouveau",
    )

    private val FR_POINT_NEXT = setOf(
        "de", "du", "des", "d'", "par", "commun", "communs", "fort", "faible",
        "important", "importante", "essentiel", "clé", "mort", "culminant",
    )

    private val FR_LINE_NEXT = setOf("de", "du", "des", "d'", "suivante")

    private val FR_COMPOUND_NUMBER_PARTS = setOf(
        "et", "un", "une", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf",
        "dix", "onze", "douze", "treize", "quatorze", "quinze", "seize",
        "vingt", "vingts", "trente", "quarante", "cinquante", "soixante", "cent", "cents", "mille",
    )

    private val FRENCH = Language(
        cues = listOf(
            Cue(listOf("point"), Mark.Period, blockedPrev = FR_NOUN_MODIFIERS, blockedNext = FR_POINT_NEXT),
            Cue(listOf("virgule"), Mark.Comma),
            Cue(listOf("point", "d'interrogation"), Mark.Question),
            Cue(listOf("point", "d'exclamation"), Mark.Exclamation),
            Cue(listOf("point-virgule"), Mark.Semicolon),
            Cue(listOf("point", "virgule"), Mark.Semicolon),
            Cue(listOf("retour", "à", "la", "ligne"), Mark.LineBreak, blockedNext = FR_LINE_NEXT),
            Cue(listOf("à", "la", "ligne"), Mark.LineBreak, blockedNext = FR_LINE_NEXT),
            Cue(listOf("nouvelle", "ligne"), Mark.LineBreak, blockedNext = FR_LINE_NEXT),
            Cue(listOf("nouveau", "paragraphe"), Mark.Paragraph),
            Cue(listOf("point", "à", "la", "ligne"), Mark.PeriodLineBreak),
            Cue(listOf("a", "la", "ligne"), Mark.LineBreak, blockedNext = FR_LINE_NEXT, sentenceStartOnly = true),
            Cue(listOf("point", "a", "la", "ligne"), Mark.PeriodLineBreak, sentenceStartOnly = true),
        ),
        blockedPrev = setOf(
            "le", "la", "les", "l'", "un", "une", "des", "du", "de", "d'",
            "ce", "cet", "cette", "ces",
            "mon", "ton", "son", "ma", "ta", "sa", "mes", "tes", "ses",
            "notre", "votre", "nos", "vos", "leur", "leurs",
            "chaque", "quel", "quelle", "quels", "quelles",
            "tel", "telle", "aucun", "aucune", "tout", "toute",
            "certain", "certaine", "même", "autre",
            "à", "au", "aux",
            "zéro", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix",
            "onze", "douze", "treize", "quatorze", "quinze", "seize",
            "vingt", "trente", "quarante", "cinquante", "soixante", "cent", "cents", "mille",
        ),
        blockedPrevSuffixes = listOf("ième"),
        compoundNumberParts = FR_COMPOUND_NUMBER_PARTS,
        spaceBeforeHighMarks = true,
    )

    private val EN_NOUN_MODIFIERS = setOf(
        "first", "last", "next", "same", "whole", "entire", "long", "short",
        "given", "certain", "good", "key", "main",
    )

    private val EN_OF = setOf("of")

    private val ENGLISH = Language(
        cues = listOf(
            Cue(listOf("comma"), Mark.Comma),
            Cue(listOf("period"), Mark.Period, blockedPrev = EN_NOUN_MODIFIERS, blockedNext = EN_OF),
            Cue(listOf("full", "stop"), Mark.Period, blockedPrev = EN_NOUN_MODIFIERS),
            Cue(listOf("question", "mark"), Mark.Question),
            Cue(listOf("exclamation", "mark"), Mark.Exclamation),
            Cue(listOf("exclamation", "point"), Mark.Exclamation),
            Cue(listOf("semicolon"), Mark.Semicolon),
            Cue(listOf("semi-colon"), Mark.Semicolon),
            Cue(listOf("new", "line"), Mark.LineBreak, blockedPrev = EN_NOUN_MODIFIERS, blockedNext = EN_OF),
            Cue(listOf("newline"), Mark.LineBreak),
            Cue(listOf("new", "paragraph"), Mark.Paragraph, blockedPrev = EN_NOUN_MODIFIERS, blockedNext = EN_OF),
        ),
        blockedPrev = setOf(
            "the", "a", "an", "this", "that", "these", "those", "my", "your", "his", "her", "its",
            "our", "their", "each", "every", "any", "some", "no", "zero", "two", "three", "four",
            "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "twenty", "thirty",
            "forty", "fifty", "sixty", "seventy", "eighty", "ninety", "hundred", "thousand", "million",
        ),
        blockedPrevSuffixes = emptyList(),
        compoundNumberParts = emptySet(),
        spaceBeforeHighMarks = false,
    )

    /** Cues dropped when the language is unknown: French "point" is also English "point". */
    private val AMBIGUOUS_WITHOUT_LANGUAGE: Set<List<String>> = setOf(listOf("point"))

    internal val FRENCH_MARKERS = setOf(
        "le", "la", "les", "de", "des", "du", "et", "est", "un", "une", "je", "tu", "il", "elle",
        "nous", "vous", "que", "qui", "pas", "ne", "ce", "pour", "dans", "avec", "mais", "sur",
        "au", "aux", "très", "virgule",
    )

    internal val ENGLISH_MARKERS = setOf(
        "the", "an", "and", "is", "are", "of", "to", "it", "you", "he", "she", "we", "they",
        "that", "this", "not", "for", "with", "but", "was", "be", "have", "i'm", "don't", "comma",
        "period",
    )

    /** French words that elide before a vowel: "l'eau", "qu'il", "jusqu'au". */
    private val ELIDED_HEADS = setOf(
        "c", "d", "j", "l", "m", "n", "qu", "s", "t", "jusqu", "lorsqu", "puisqu",
    )

    private data class Word(val start: Int, val end: Int, val norm: String) {
        fun elision(): Pair<String, String>? {
            val idx = norm.indexOf('\'')
            if (idx < 0) return null
            val head = norm.substring(0, idx)
            return if (head in ELIDED_HEADS) {
                norm.substring(0, idx + 1) to norm.substring(idx + 1)
            } else {
                null
            }
        }

        /** The word nearest to what precedes it: "d'" in "d'abord". */
        fun firstPart(): String = elision()?.first ?: norm

        /** The word nearest to what follows it: "un" in "qu'un", "l'" in "l'". */
        fun lastPart(): String {
            val rest = elision()?.second
            return if (!rest.isNullOrEmpty()) rest else norm
        }

        companion object {
            fun startsWithDigit(word: String): Boolean =
                word.isNotEmpty() && word[0] in '0'..'9'
        }
    }

    private class Rule(val cue: Cue, val language: Language) {
        fun blocksPrev(word: String): Boolean =
            Word.startsWithDigit(word) ||
                word in language.blockedPrev ||
                word in cue.blockedPrev ||
                language.blockedPrevSuffixes.any { word.endsWith(it) } ||
                isCompoundNumber(word, language.compoundNumberParts)

        fun blocksNext(word: String): Boolean =
            Word.startsWithDigit(word) || word in cue.blockedNext
    }

    private enum class Guess { French, English, Unknown }

    private data class Resolved(
        val rules: List<Rule>,
        val applyFrenchSpacing: Boolean,
    )

    /**
     * Rewrites spoken punctuation cues in [text] and applies French spacing before `! ? ; :` when
     * [language] resolves to French ("fr", "fr-FR", or "auto" detected as French). [translateToEnglish]
     * forces English rules (for parity with Desktop). Text where no rule applies is returned as is.
     *
     * @param numbers what [SpokenNumbers] wrote in [text] (#574). A cue beside one is judged by the
     *   words the user said: a digit blocks a cue, so « fini virgule vingt personnes » would lose
     *   its comma for having become « 20 personnes ».
     * @param said the text before [SpokenNumbers]. Where a number was written, "auto" reads the
     *   language there: « soixante et onze » has a French word, « 71 » has none.
     */
    fun apply(
        text: String,
        language: String,
        translateToEnglish: Boolean = false,
        numbers: List<SpokenNumbers.Written> = emptyList(),
        said: String = text,
    ): String {
        val words = asSpoken(tokenize(text), numbers)
        val resolved = resolve(language, translateToEnglish, if (numbers.isEmpty()) words else tokenize(said))
        if (resolved.rules.isEmpty() && !resolved.applyFrenchSpacing) {
            return text
        }
        val afterCues = if (resolved.rules.isEmpty()) {
            text
        } else {
            Rewriter(text).run(words, resolved.rules)
        }
        return if (resolved.applyFrenchSpacing) {
            applyFrenchSpacing(afterCues)
        } else {
            afterCues
        }
    }

    private fun resolve(language: String, translateToEnglish: Boolean, words: List<Word>): Resolved {
        val primary = language.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)
        val languages: List<Language>
        val ambiguous: Set<List<String>>
        val applyFrenchSpacing: Boolean

        if (translateToEnglish) {
            languages = listOf(ENGLISH)
            ambiguous = emptySet()
            applyFrenchSpacing = false
        } else {
            when (primary) {
                "fr" -> {
                    languages = listOf(FRENCH)
                    ambiguous = emptySet()
                    applyFrenchSpacing = true
                }
                "en" -> {
                    languages = listOf(ENGLISH)
                    ambiguous = emptySet()
                    applyFrenchSpacing = false
                }
                "auto" -> when (guess(words)) {
                    Guess.French -> {
                        languages = listOf(FRENCH)
                        ambiguous = emptySet()
                        applyFrenchSpacing = true
                    }
                    Guess.English -> {
                        languages = listOf(ENGLISH)
                        ambiguous = emptySet()
                        applyFrenchSpacing = false
                    }
                    Guess.Unknown -> {
                        languages = listOf(FRENCH, ENGLISH)
                        ambiguous = AMBIGUOUS_WITHOUT_LANGUAGE
                        applyFrenchSpacing = false
                    }
                }
                else -> {
                    languages = emptyList()
                    ambiguous = emptySet()
                    applyFrenchSpacing = false
                }
            }
        }

        val rules = languages
            .flatMap { lang -> lang.cues.map { cue -> Rule(cue, lang) } }
            .filter { rule -> rule.cue.words !in ambiguous }
            .sortedByDescending { it.cue.words.size }

        return Resolved(rules, applyFrenchSpacing)
    }

    /** The words of [text], lowercase with ASCII apostrophes. */
    internal fun words(text: String): List<String> = tokenize(text).map { it.norm }

    /** Whether the word is elided as only French does: "l'eau", "qu'il". */
    internal fun isElided(word: String): Boolean = word.substringBefore('\'', "") in ELIDED_HEADS

    private fun guess(words: List<Word>): Guess {
        val french = words.count { w -> w.norm in FRENCH_MARKERS || w.elision() != null }
        val english = words.count { w -> w.norm in ENGLISH_MARKERS }
        return when {
            french > english -> Guess.French
            french < english -> Guess.English
            else -> Guess.Unknown
        }
    }

    private fun isApostrophe(c: Char): Boolean = c == '\'' || c == '’'

    private fun normalize(word: String): String =
        word.lowercase(Locale.ROOT).replace('’', '\'')

    private fun tokenize(text: String): List<Word> {
        val words = ArrayList<Word>()
        var i = 0
        val n = text.length
        while (i < n) {
            if (!text[i].isLetterOrDigit()) {
                i++
                continue
            }
            val start = i
            var j = i + 1
            while (j < n) {
                val c = text[j]
                if (c.isLetterOrDigit()) {
                    j++
                    continue
                }
                val joins = isApostrophe(c) || c == '-'
                val followedByWord = j + 1 < n && text[j + 1].isLetterOrDigit()
                if (joins && followedByWord) {
                    j += 2
                    continue
                }
                // "l' point" keeps its apostrophe so the article is recognised.
                if (isApostrophe(c) && normalize(text.substring(start, j)) in ELIDED_HEADS) {
                    j++
                }
                break
            }
            words += Word(start = start, end = j, norm = normalize(text.substring(start, j)))
            i = j
        }
        return words
    }

    /** The words at either end of a written number, back to the ones that were dictated. */
    private fun asSpoken(words: List<Word>, numbers: List<SpokenNumbers.Written>): List<Word> {
        if (numbers.isEmpty()) return words
        val firstWords = numbers.associate { it.range.first to it.firstWord }
        val lastWords = numbers.associate { it.range.last + 1 to it.lastWord }
        return words.map { word ->
            // The last word wins where both are one token (« 23 »): it is what a cue after the
            // number reads, and no number word blocks a cue before it.
            val spoken = lastWords[word.end] ?: firstWords[word.start]
            if (spoken == null) word else word.copy(norm = normalize(spoken))
        }
    }

    private fun isInlineSpace(c: Char): Boolean =
        c == ' ' || c == '\t' || c == '\u00A0' || c == '\u202F'

    private fun isSpaceOrWhitespace(c: Char): Boolean =
        c.isWhitespace() || isInlineSpace(c)

    private fun isAsciiPunctuation(c: Char): Boolean =
        c in '!'..'/' || c in ':'..'@' || c in '['..'`' || c in '{'..'~'

    /** `"(hello period)"` gives `"(hello.)"`. French `« »` keeps its inner space. */
    private fun startsWithClosingDelimiter(s: String): Boolean {
        if (s.isEmpty()) return false
        return when (s[0]) {
            ')', ']', '}', '”', '’' -> true
            '"', '\'' -> s.length == 1 || isSpaceOrWhitespace(s[1]) || isAsciiPunctuation(s[1])
            else -> false
        }
    }

    private fun adjacent(text: String, end: Int, start: Int): Boolean {
        for (idx in end until start) {
            if (!isInlineSpace(text[idx])) return false
        }
        return true
    }

    private fun longestMatch(
        text: String,
        words: List<Word>,
        i: Int,
        rules: List<Rule>,
        atSentenceStart: Boolean,
    ): Rule? = rules.firstOrNull { rule ->
        if (rule.cue.sentenceStartOnly && !atSentenceStart) return@firstOrNull false
        val len = rule.cue.words.size
        if (i + len > words.size) return@firstOrNull false
        for (k in 0 until len) {
            if (words[i + k].norm != rule.cue.words[k]) return@firstOrNull false
            if (k > 0 && !adjacent(text, words[i + k - 1].end, words[i + k].start)) return@firstOrNull false
        }
        true
    }

    private fun isCompoundNumber(word: String, numberParts: Set<String>): Boolean {
        if (numberParts.isEmpty() || '-' !in word) return false
        val parts = word.split('-')
        return parts.all { it in numberParts } && parts.any { it != "et" }
    }

    /**
     * Whisper punctuation between a neighbour and the cue marks a pause, so only a neighbour
     * separated by spaces can turn the cue into an ordinary word. Cues inside URL tokens
     * (e.g. `https://example.com/period`) are always skipped.
     */
    private fun blocked(text: String, words: List<Word>, i: Int, rule: Rule): Boolean {
        if (isInUrlToken(text, words[i].start)) return true
        val last = i + rule.cue.words.size - 1
        val prev = if (i > 0 && adjacent(text, words[i - 1].end, words[i].start)) words[i - 1] else null
        val next = if (last + 1 < words.size && adjacent(text, words[last].end, words[last + 1].start)) words[last + 1] else null
        return (prev != null && rule.blocksPrev(prev.lastPart())) ||
            (next != null && rule.blocksNext(next.firstPart()))
    }

    private data class EmittedMark(
        val start: Int,
        val mark: Mark,
        /** "point à la ligne": a mark that replaces this one keeps the line break. */
        val lineBreakAfter: Boolean,
    )

    private class Rewriter(private val text: String) {
        private val out = StringBuilder(text.length)
        private var copiedTo = 0

        /** The last emitted mark, while nothing has been written after it. */
        private var lastMark: EmittedMark? = null
        private var separatorPending = false
        private var capitalizeAt: Int? = null
        private var converted = false

        fun run(words: List<Word>, rules: List<Rule>): String {
            var i = 0
            while (i < words.size) {
                val wordStart = words[i].start
                val atSentenceStart = capitalizeAt == wordStart || isAtSentenceStart(wordStart)
                val rule = longestMatch(text, words, i, rules, atSentenceStart)
                if (rule == null) {
                    i++
                } else {
                    if (!blocked(text, words, i, rule)) {
                        convert(words, i, rule)
                    }
                    i += rule.cue.words.size
                }
            }
            flush(text.length)
            return if (converted) out.toString() else text
        }

        private fun isAtSentenceStart(pos: Int): Boolean {
            var idx = pos
            while (idx > 0 && isInlineSpace(text[idx - 1])) idx--
            if (idx == 0) return true
            return when (text[idx - 1]) {
                '.', '?', '!', '…', '\n' -> true
                else -> false
            }
        }

        private fun convert(words: List<Word>, i: Int, rule: Rule) {
            val mark = rule.cue.mark
            val next = i + rule.cue.words.size
            val cueStart = words[i].start
            val cueEnd = words[next - 1].end
            val gapStart = if (i > 0) maxOf(words[i - 1].end, copiedTo) else copiedTo
            flush(gapStart)
            val gap = text.substring(gapStart, cueStart)
            var lineBreakAfter = mark == Mark.PeriodLineBreak

            if (mark.isPunctuation) {
                val rawKept = buildString(gap.length) {
                    for (c in gap) {
                        if (c !in SENTENCE_PUNCTUATION) append(c)
                    }
                }.trimEnd(::isInlineSpace)
                val kept = if ('\n' in rawKept) {
                    rawKept.split('\n').joinToString("\n") { it.trimEnd(::isInlineSpace) }
                } else {
                    rawKept
                }
                if (kept.isEmpty()) {
                    val prev = lastMark
                    lastMark = null
                    if (prev != null && prev.mark.isPunctuation) {
                        out.setLength(prev.start)
                        lineBreakAfter = lineBreakAfter || prev.lineBreakAfter
                    }
                } else {
                    push(kept)
                }
            } else {
                push(gap.trimEnd(::isInlineSpace))
            }

            emit(mark, rule.language, lineBreakAfter)
            val absorbs = mark.absorbsAfter()
            var nextCopy = cueEnd
            while (nextCopy < text.length && (isInlineSpace(text[nextCopy]) || text[nextCopy] in absorbs)) {
                nextCopy++
            }
            copiedTo = nextCopy
            capitalizeAt = if (next < words.size && (mark.capitalizesNext || lineBreakAfter)) {
                words[next].start
            } else {
                null
            }
            converted = true
        }

        private fun emit(mark: Mark, language: Language, lineBreakAfter: Boolean) {
            val start = out.length
            val atLineStart = out.isEmpty() || out.endsWith('\n')
            if (mark.isHigh && language.spaceBeforeHighMarks && !atLineStart) {
                out.append(' ')
            }
            out.append(mark.glyph)
            if (lineBreakAfter && !out.endsWith('\n')) {
                out.append('\n')
            }
            lastMark = EmittedMark(start, mark, lineBreakAfter)
            separatorPending = !out.endsWith('\n')
        }

        private fun flush(to: Int) {
            if (to <= copiedTo) return
            val from = copiedTo
            copiedTo = to
            val at = capitalizeAt
            if (at != null && at in from until to) {
                capitalizeAt = null
                val chunk = buildString(to - from) {
                    append(text, from, at)
                    append(text[at].uppercase(Locale.ROOT))
                    append(text, at + 1, to)
                }
                push(chunk)
            } else {
                push(text.substring(from, to))
            }
        }

        private fun push(s: String) {
            if (s.isEmpty()) return
            val atLineStart = out.isEmpty() || out[out.length - 1] == '\n'
            if (separatorPending &&
                !atLineStart &&
                s[0] != '\n' &&
                !startsWithClosingDelimiter(s)
            ) {
                out.append(' ')
            }
            out.append(s)
            separatorPending = false
            lastMark = null
        }
    }

    /**
     * Ensures a single space before `!`, `?`, `;`, and `:` in French text, including marks emitted
     * directly by Parakeet or Whisper. Leaves URLs, times (`14:30`), ratios (`3:2`), repeated
     * punctuation (`!!`, `?!`), and already-spaced marks intact.
     */
    private fun applyFrenchSpacing(text: String): String {
        var out: StringBuilder? = null
        var copiedTo = 0
        for (i in text.indices) {
            val c = text[i]
            if (c !in FRENCH_HIGH_MARKS) continue
            if (c == ':' && !isProseColon(text, i)) continue
            if (isInsideUrl(text, i)) continue

            var spaceStart = i
            while (spaceStart > copiedTo && isInlineSpace(text[spaceStart - 1])) {
                spaceStart--
            }
            val prevIdx = spaceStart - 1
            if (prevIdx < 0) continue
            val prevChar = text[prevIdx]
            if (prevChar == '\n' || prevChar == '\r' || prevChar in FRENCH_HIGH_MARKS || prevChar in OPENING_DELIMITERS) {
                continue
            }

            val gapLen = i - spaceStart
            val alreadySingleSpace = gapLen == 1 &&
                (text[spaceStart] == ' ' || text[spaceStart] == '\u00A0' || text[spaceStart] == '\u202F')
            if (alreadySingleSpace) continue

            val sb = out ?: StringBuilder(text.length + 8).also { out = it }
            sb.append(text, copiedTo, spaceStart)
            sb.append(' ')
            copiedTo = i
        }
        val result = out ?: return text
        result.append(text, copiedTo, text.length)
        return result.toString()
    }

    /**
     * A prose colon is followed by end of text, whitespace, or a closing delimiter — never by `/`
     * (`https://`), a digit (`14:30`, `3:2`), another colon (`::`), or a letter (`mailto:foo`).
     */
    private fun isProseColon(text: String, index: Int): Boolean {
        val next = text.getOrNull(index + 1) ?: return true
        return next == '\n' || next == '\r' || isSpaceOrWhitespace(next) || next in COLON_CLOSING_DELIMITERS
    }

    /** Bounds of the whitespace-delimited token around [index] when it looks like a URL/URI. */
    private fun urlTokenBounds(text: String, index: Int): IntRange? {
        var tokenStart = index
        while (tokenStart > 0 && !isSpaceOrWhitespace(text[tokenStart - 1])) tokenStart--
        var tokenEnd = index + 1
        while (tokenEnd < text.length && !isSpaceOrWhitespace(text[tokenEnd])) tokenEnd++

        val token = text.substring(tokenStart, tokenEnd)
        val trimmedToken = token.trimStart('(', '[', '{', '"', '\'', '«', '“')
        val looksLikeUrl = token.contains("://") ||
            trimmedToken.startsWith("mailto:", ignoreCase = true) ||
            trimmedToken.startsWith("www.", ignoreCase = true)
        return if (looksLikeUrl) tokenStart until tokenEnd else null
    }

    private fun isInUrlToken(text: String, index: Int): Boolean =
        urlTokenBounds(text, index) != null

    /**
     * True when [index] sits inside a URL/URI token before its end (e.g. `?` in
     * `https://dictus.app/search?q=1`), false for trailing sentence punctuation (`https://dictus.app!`).
     */
    private fun isInsideUrl(text: String, index: Int): Boolean {
        val bounds = urlTokenBounds(text, index) ?: return false
        for (k in index + 1..bounds.last) {
            if (text[k] !in URL_TRAILING_PUNCTUATION) return true
        }
        return false
    }
}
