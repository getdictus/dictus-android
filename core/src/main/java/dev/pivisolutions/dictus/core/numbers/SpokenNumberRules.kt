package dev.pivisolutions.dictus.core.numbers

/**
 * The rewrite itself: which spans convert, and the small rules for dates, times, decimals, percents
 * and phone numbers. Port of iOS `SpokenNumberRules`, function by function.
 *
 * One pass over a text, left to right. At each word it tries, in order, a French « premier » before
 * a month, an English date after its month, then a span of number words; anything else is copied as
 * written. An `end` below is always the index after the last word.
 */
internal class SpokenNumberRules(private val sentence: SpokenNumberSentence, language: SpokenNumbers.Language) {

    private val lexicon = SpokenNumberLexicon.of(language)
    private val isFrench = language == SpokenNumbers.Language.FRENCH
    private val words = sentence.words

    /** Built once per text: rebuilding the keys per span would be quadratic on many numbers. */
    private val parser = SpokenNumberParser(lexicon, isFrench, words.map { it.key })

    /** A rewrite of the words from an index until [end]. */
    private class Rewrite(val end: Int, val text: String)

    /**
     * @param originalEnd where the rewritten words ended in the original text.
     * @param shift the total move of the text after them.
     */
    class Change(val originalEnd: Int, val shift: Int, val written: SpokenNumbers.Written)

    class Result(val text: String, val changes: List<Change>)

    fun rewritten(): Result {
        val output = StringBuilder()
        val changes = ArrayList<Change>()
        var index = 0
        while (index < words.size) {
            val rewrite = firstOfMonth(index) ?: englishDate(index) ?: span(index)
            val end = rewrite?.end ?: (index + 1)
            val original = sentence.original(index, end)
            output.append(words[index].gapBefore)
            val start = output.length
            output.append(rewrite?.text ?: original)
            if (rewrite != null && rewrite.text != original) {
                val originalEnd = words[index].start + original.length
                // Only spaces and hyphens join the words of a number.
                val written = SpokenNumbers.Written(
                    range = start until output.length,
                    firstWord = original.substringBefore(' '),
                    lastWord = original.substringAfterLast(' '),
                )
                changes += Change(originalEnd, shift = output.length - originalEnd, written)
            }
            index = end
        }
        return Result(output.append(sentence.trailing).toString(), changes)
    }

    // --- Spans ---

    /**
     * The end of the run of number words starting at [start]: words joined by spaces or one hyphen,
     * with the joiner allowed between two number words (« vingt et un »).
     */
    private fun spanEnd(start: Int): Int {
        var end = start + 1
        while (end < words.size && sentence.joinsNumber(end)) {
            end += when {
                lexicon.isNumberWord(words[end].key) -> 1
                words[end].key == lexicon.joiner && end + 1 < words.size && sentence.joinsNumber(end + 1) &&
                    lexicon.isNumberWord(words[end + 1].key) -> 2
                else -> break
            }
        }
        return end
    }

    private fun pieces(start: Int): List<SpokenNumberPiece> {
        val pieces = allPieces(start)
        return if (pieces.isNotEmpty() && beginsOrdinal(pieces.last())) pieces.dropLast(1) else pieces
    }

    /** [pieces], with the one that begins an ordinal. */
    private fun allPieces(start: Int): List<SpokenNumberPiece> =
        if (start < words.size && lexicon.isNumberWord(words[start].key)) {
            parser.pieces(start, spanEnd(start))
        } else {
            emptyList()
        }

    /**
     * Android only (iOS writes "20-first" and « 20-deuxième »): whether [piece] begins a compound
     * ordinal, which stays in words: "twenty-first", « vingt et unième », « deux cent cinquantième »,
     * "one hundred and first". Not « vingt premiers », nor "fifteen first prizes", nor "twenty
     * first-class tickets", nor "twenty second" with a space, which is a duration.
     */
    private fun beginsOrdinal(piece: SpokenNumberPiece): Boolean {
        val last = words[piece.end - 1].key
        val isRound = last in lexicon.hundreds || last in lexicon.scales
        val hasJoiner = piece.end < words.size && words[piece.end].key == lexicon.joiner && sentence.joinsNumber(piece.end)
        val index = if (hasJoiner) piece.end + 1 else piece.end
        if (index >= words.size || !sentence.joinsNumber(index)) return false
        val isHyphenated = words[index].gapBefore == "-"
        // « les vingt-cinquièmes rencontres », but « vingt centièmes » is a fraction.
        val word = words[index].key.let { if (isFrench && isHyphenated) it.removeSuffix("s") else it }
        val ordinal = lexicon.ordinals[word] ?: return false
        // "twenty first-class tickets": the ordinal belongs to the next word, not to the number.
        val isTiedToNextWord = index + 1 < words.size && words[index + 1].gapBefore == "-"
        if (!isHyphenated && isTiedToNextWord) return false
        return when {
            hasJoiner && isFrench -> (last in lexicon.tens && ordinal == 1L) || (last == "soixante" && ordinal == 11L)
            hasJoiner -> isRound
            word == "second" && !isHyphenated -> false
            isRound || ordinal >= 100 -> true
            // After 60 and 80 French goes on to 19: « soixante-dixième », « quatre-vingt-onzième ».
            last in lexicon.tens -> ordinal <= 9 || (isFrench && piece.value % 100 in listOf(60L, 80L) && ordinal <= 16)
            // « soixante-dix-septième ».
            else -> isFrench && last == "dix" && ordinal in 7..9
        }
    }

    /**
     * The digit run right before or right after a word, with only spaces, one hyphen or nothing in
     * between: the "5" and the "6" of « 5 cent 6 euros ».
     */
    private fun digits(index: Int, gapIndex: Int): String? {
        if (index !in words.indices || gapIndex !in words.indices || !words[index].isDigits) return null
        return words[index].text.takeIf { words[gapIndex].gapBefore.isEmpty() || sentence.joinsNumber(gapIndex) }
    }

    /**
     * The end of a span that touches digits, null when it touches none. The digits after it are
     * included, so what belongs to the number is looked for after them.
     */
    private fun mixedNumberEnd(start: Int): Int? {
        val end = spanEnd(start)
        return when {
            digits(end, gapIndex = end) != null -> end + 1
            joinsDigitContinuation(end, start) -> end + 2
            digits(start - 1, gapIndex = start) != null -> end
            else -> null
        }
    }

    /**
     * Mirrors the parser's "one hundred and five", « vingt et un » and « soixante et onze » when
     * the engine wrote the end in digits. A conjunction between two amounts (« vingt et 30 ») ends
     * the number.
     */
    private fun joinsDigitContinuation(end: Int, start: Int): Boolean {
        if (end + 1 >= words.size || words[end].key != lexicon.joiner ||
            !sentence.joinsNumber(end) || !sentence.joinsNumber(end + 1) || !words[end + 1].isDigits
        ) {
            return false
        }
        val value = words[end + 1].text.toLongOrNull() ?: return false
        val last = parser.pieces(start, end).lastOrNull()?.takeIf { it.end == end } ?: return false
        if (!isFrench) return words[end - 1].key in lexicon.hundreds && value in 1..99
        // « cent vingt » ends in 20, but « quatre-vingt » ends in 80.
        val tens = lexicon.tens[words[end - 1].key]?.takeIf { last.value % 100 == it } ?: return false
        return value == 1L || (tens == 60L && value == 11L)
    }

    /**
     * Where a kept span ends once what belongs to it is taken too: its decimal part (« virgule
     * cinq », « virgule 5 ») and its percent (« pour cent »), which would otherwise be rewritten
     * apart from it (« 12 trois virgule 5 % »). The decimal only before a unit or a percent, as in
     * [decimal]: otherwise « virgule » is the spoken comma, and the number after it is its own.
     */
    private fun keptEnd(numberEnd: Int): Int {
        var end = numberEnd
        val fraction = end + 1
        if (fraction < words.size && words[end].key == lexicon.decimalMark && sentence.joinsNumber(end) &&
            sentence.joinsNumber(fraction)
        ) {
            val fractionEnd = if (words[fraction].isDigits) fraction + 1 else pieces(fraction).lastOrNull()?.end
            if (fractionEnd != null && trigger(fractionEnd) != null) end = fractionEnd
        }
        return percentEnd(end) ?: end
    }

    private fun span(start: Int): Rewrite? {
        if (!lexicon.isNumberWord(words[start].key)) return null
        mixedNumberEnd(start)?.let { numberEnd ->
            val end = keptEnd(numberEnd)
            return Rewrite(end, sentence.original(start, end))
        }
        val pieces = pieces(start)
        if (pieces.isEmpty()) {
            // The number that begins an ordinal is kept whole: read again from its second word,
            // « quatre-vingt-dixième » would become « quatre-20-dixième ».
            return allPieces(start).firstOrNull()?.let { Rewrite(it.end, sentence.original(start, it.end)) }
        }
        // In « 5 pour cent », « cent » belongs to the digit's percent phrase. In « 5 pour cent
        // vingt », the cardinal extends past that phrase and still means 120.
        if (isFrench && digits(start - 2, gapIndex = start - 1) != null && percentEnd(start - 1) == pieces.first().end) {
            return null
        }
        phoneNumber(pieces)?.let { return Rewrite(pieces.last().end, it) }

        val text = StringBuilder()
        var end = start
        var position = 0
        while (position < pieces.size) {
            val piece = pieces[position]
            if (position > 0) text.append(words[piece.start].gapBefore)
            val pair = englishTime(pieces, position) ?: englishYear(pieces, position)
            if (pair != null) {
                text.append(pair.text)
                end = pair.end
                position += 2
                continue
            }
            val isLast = position == pieces.lastIndex
            if (isLast) {
                tail(piece)?.let { return Rewrite(it.end, text.append(it.text).toString()) }
            }
            val isTriggered = (isLast && trigger(piece.end) != null) || (position == 0 && followsNumberingWord(start))
            text.append(if (shouldConvert(piece, isTriggered)) rendered(piece) else sentence.original(piece.start, piece.end))
            end = piece.end
            position++
        }
        return Rewrite(end, text.toString())
    }

    private fun shouldConvert(piece: SpokenNumberPiece, isTriggered: Boolean): Boolean {
        val first = words[piece.start].key
        if (piece.wordCount == 1 && first in lexicon.neverAlone) return false
        // « un million de fois », "one thousand thanks": the article and a scale word.
        if (piece.wordCount == 2 && lexicon.units[first] == 1L && isScale(piece.start + 1)) return false
        if (isIdiom(piece)) return false
        return piece.wordCount >= 2 || piece.value >= 13 || isTriggered
    }

    private fun isIdiom(piece: SpokenNumberPiece): Boolean = lexicon.idioms.any { idiom ->
        val start = piece.start - idiom.numberAt
        // The idiom covers the whole piece: « son trente et un mille euros » is 31 000. And it is
        // one phrase, with no punctuation inside: « sur son. Trente et un euros » is not it.
        start >= 0 && start + idiom.words.size in piece.end..words.size &&
            idiom.words.indices.all {
                words[start + it].key == idiom.words[it] && (it == 0 || sentence.joinsNumber(start + it))
            }
    }

    // --- What precedes a number ---

    /**
     * Whether the word before [start] numbers it: « numéro cinq », « n° cinq », « page trois »,
     * "issue five". Only spaces between the two, as between a number and its unit.
     */
    private fun followsNumberingWord(start: Int): Boolean {
        if (start == 0) return false
        val gap = words[start].gapBefore
        if (gap.isEmpty() || gap.any { it != ' ' }) return false
        val before = words[start - 1]
        if (before.key in lexicon.numberingWords) return true
        // "n°": the degree sign glued to the letter before it.
        return before.key == "°" && before.gapBefore.isEmpty() && start >= 2 &&
            words[start - 2].key + before.key in lexicon.numberingWords
    }

    // --- What follows a number ---

    private sealed interface Trigger {
        /** A percent phrase ending before [end]. */
        class Percent(val end: Int) : Trigger

        /** A unit, a month (French) or an acronym, kept as written. */
        data object Kept : Trigger
    }

    private fun percentEnd(index: Int): Int? = (trigger(index) as? Trigger.Percent)?.end

    /** What the word at [index] makes of the number before it, if anything. */
    private fun trigger(index: Int): Trigger? {
        if (index >= words.size || words[index].gapBefore.any { it != ' ' }) return null
        for (phrase in lexicon.percentWords) {
            val end = index + phrase.size
            val matches = end <= words.size && phrase.indices.all {
                words[index + it].key == phrase[it] && (it == 0 || sentence.joinsNumber(index + it))
            }
            if (matches) return Trigger.Percent(end)
        }
        // A unit the vocabulary wrote (« cinq Go ») is not rewritten here, it only says that the
        // number before it counts something: so its text and not its key.
        val isKept = words[index].text.lowercase() in lexicon.unitWords ||
            (isFrench && words[index].key in lexicon.months) ||
            isAcronym(index)
        return if (isKept) Trigger.Kept else null
    }

    /** "PR", "PRs", "API"; or the "P R" an engine spells. */
    private fun isAcronym(index: Int): Boolean {
        val text = words[index].text
        val letters = text.removeSuffix("s")
        if (letters.length >= 2 && letters.all(Char::isUpperCase)) return true
        fun isCapital(word: String) = word.length == 1 && word[0].isUpperCase()
        return isCapital(text) && index + 1 < words.size && sentence.joinsNumber(index + 1) &&
            isCapital(words[index + 1].text)
    }

    /**
     * The rules that may take words after the last piece of a span: a French time, a decimal, a
     * percent.
     */
    private fun tail(piece: SpokenNumberPiece): Rewrite? {
        frenchTime(piece)?.let { return it }
        decimal(piece)?.let { return it }
        val end = percentEnd(piece.end) ?: return null
        if (isIdiom(piece) || (piece.wordCount == 1 && words[piece.start].key in lexicon.neverAlone)) return null
        return Rewrite(end, rendered(piece) + lexicon.percentSign)
    }

    /**
     * « quatorze heures trente » → « 14 h 30 », « une heure cinq » → « 1 h 05 ». Not when the
     * minutes are counted (« deux heures trente minutes »), nor when they touch digits
     * (« quatorze heures vingt 5 »). Without minutes, the hour stays a number before a unit:
     * « neuf heures » → « 9 heures ».
     */
    private fun frenchTime(hour: SpokenNumberPiece): Rewrite? {
        val hourWord = hour.end
        val minute = hourWord + 1
        if (!isFrench || hour.value !in 0..24 || minute >= words.size || words[hourWord].key !in lexicon.hourWords ||
            !sentence.joinsNumber(hourWord) || !sentence.joinsNumber(minute) || mixedNumberEnd(minute) != null
        ) {
            return null
        }
        val minutes = pieces(minute).firstOrNull()?.takeIf { it.value in 1..59 } ?: return null
        if (minutes.end < words.size && words[minutes.end].key in lexicon.durationWords) return null
        return Rewrite(minutes.end, "${hour.value} h " + twoDigits(minutes.value))
    }

    /**
     * « trois virgule cinq pour cent » → « 3,5 % », "three point five percent" → "3.5%". Only
     * before a unit, a percent or a closing scale word: a lone « virgule » is the spoken comma.
     */
    private fun decimal(whole: SpokenNumberPiece): Rewrite? {
        val mark = whole.end
        if (mark + 1 >= words.size || words[mark].key != lexicon.decimalMark || !sentence.joinsNumber(mark) ||
            !sentence.joinsNumber(mark + 1)
        ) {
            return null
        }
        val fraction = pieces(mark + 1)
        val last = fraction.lastOrNull() ?: return null
        val end = last.end
        // "two point five million": the scale closes the number, it is not a fractional digit, and
        // stays a word, as in [rendered]. A scale anywhere else, or a hundred in the decimal part
        // ("two point five million five hundred"), makes the amount unclear: the whole expression
        // stays as spoken, percent phrase included. Words are better than a wrong amount.
        val closing = words[end - 1]
        val scale = lexicon.scales[closing.key]
        val digitWords = mark + 1 until (if (scale == null) end else end - 1)
        val keptEnd = percentEnd(end) ?: end
        val isUnclear = digitWords.any { isScale(it) || words[it].key in lexicon.hundreds } ||
            (scale != null && (last.wordCount < 2 || keptEnd > end || (whole.start until whole.end).any(::isScale)))
        if (isUnclear) return Rewrite(keptEnd, sentence.original(whole.start, keptEnd))

        val number = "${whole.value}" + lexicon.decimalSeparator
        if (scale != null) {
            val digits = (fraction.dropLast(1).map { it.value } + last.value / scale).joinToString("")
            return Rewrite(end, number + digits + " " + closing.text)
        }
        val digits = fraction.joinToString("") { it.value.toString() }
        return when (val trigger = trigger(end)) {
            is Trigger.Percent -> Rewrite(trigger.end, number + digits + lexicon.percentSign)
            Trigger.Kept -> Rewrite(end, number + digits)
            null -> null
        }
    }

    private fun isScale(index: Int): Boolean = words[index].key in lexicon.scales

    // --- Phone numbers ---

    /**
     * French: « zéro six douze trente-quatre cinquante-six soixante-dix-huit » → « 06 12 34 56 78 ».
     * English: seven digits or more read one by one, "five five five one two three four five six
     * seven" → "555 123 4567".
     */
    private fun phoneNumber(pieces: List<SpokenNumberPiece>): String? {
        if (isFrench) {
            if (pieces.size < 4 || pieces[0].value != 0L || pieces.any { it.value > 99 }) return null
            val groups = ArrayList<String>()
            var position = 0
            while (position < pieces.size) {
                val value = pieces[position].value
                val next = pieces.getOrNull(position + 1)?.value
                if (value == 0L && next != null && next <= 9) {
                    groups += "0$next"
                    position += 2
                } else {
                    groups += "$value"
                    position++
                }
            }
            return groups.joinToString(" ")
        }
        if (pieces.size < 7 || pieces.any { it.wordCount != 1 || it.value > 9 }) return null
        val digits = pieces.joinToString("") { it.value.toString() }
        return if (digits.length == 10) {
            "${digits.substring(0, 3)} ${digits.substring(3, 6)} ${digits.substring(6)}"
        } else {
            digits
        }
    }

    /**
     * Android only (iOS writes "2020-dollar bills" and "3:30-page reports"): whether a hyphen ties
     * the number that stops at [end] to a word that is not a number. It counts that word, so it is
     * neither the end of a year nor the minutes of a time.
     */
    private fun isTiedToNextWord(end: Int): Boolean =
        end < words.size && words[end].gapBefore == "-" && !lexicon.isNumberWord(words[end].key)

    // --- Dates ---

    /**
     * French « premier » before a month: « le premier décembre » → « le 1er décembre ». The only
     * ordinal the pass writes in French.
     */
    private fun firstOfMonth(index: Int): Rewrite? {
        val isFirst = lexicon.firstOfMonth != null && words[index].key == lexicon.firstOfMonth &&
            index + 1 < words.size && sentence.joinsNumber(index + 1) && words[index + 1].gapBefore != "-" &&
            words[index + 1].key in lexicon.months
        return if (isFirst) Rewrite(index + 1, "1er") else null
    }

    /**
     * English day after a capitalised month, with its year: "December seven twenty twenty six" →
     * "December 7, 2026", "March seventh" → "March 7". Capitalised because "may" is also a verb.
     */
    private fun englishDate(index: Int): Rewrite? {
        if (isFrench || index == 0 || !sentence.joinsNumber(index)) return null
        val month = words[index - 1]
        if (month.key !in lexicon.months || !month.text.first().isUpperCase()) return null
        val day = englishDay(index) ?: return null
        val date = withYear(day, index)
        return if (date === day && isMayOneQuestion(index)) null else date
    }

    /**
     * Whether the "one" at [index], after "May" and with no year after it, opens a question: "May
     * one ask why?". Inside a sentence the verb is written "may", so only a "May" that starts one
     * can be it, and only with a word right after "one" that no date takes.
     */
    private fun isMayOneQuestion(index: Int): Boolean {
        if (words[index - 1].key != "may" || words[index].key != "one" || !startsSentence(index - 1) || index + 1 >= words.size) {
            return false
        }
        val next = words[index + 1]
        return next.gapBefore.isNotEmpty() && next.gapBefore.all { it == ' ' } &&
            !next.isDigits && next.key !in lexicon.mayOneDateFollowers
    }

    /**
     * Whether the word at [index] is the first of the text, of a line, or after ". ! ? …", quotes
     * and brackets in between aside. Not after a colon or a comma.
     */
    private fun startsSentence(index: Int): Boolean {
        val gap = words[index].gapBefore
        if (index == 0 || gap.any { it in LINE_BREAKS }) return true
        val mark = gap.lastOrNull { !it.isWhitespace() && it !in QUOTES_AND_BRACKETS }
        return mark != null && mark in SENTENCE_ENDS
    }

    /** The [day] that starts at [index], with the year after it if there is one. */
    private fun withYear(day: Rewrite, index: Int): Rewrite {
        // Digits after the day are its year ("December seven 2026"), or the rest of the day itself
        // ("December twenty 5", "December twenty first 5"), which stays as written.
        val after = digits(day.end, gapIndex = day.end)
        if (after != null && after.length != 4) return Rewrite(day.end, sentence.original(index, day.end))
        if (day.end < words.size && sentence.joinsNumber(day.end) && mixedNumberEnd(day.end) == null) {
            val year = pieces(day.end)
            val first = year.firstOrNull()
            if (first != null && first.value in 1000..2999) return Rewrite(first.end, "${day.text}, ${first.value}")
            englishYear(year, 0)?.let { return Rewrite(it.end, "${day.text}, ${it.text}") }
        }
        return day
    }

    /** "seven", "seventh", "twenty-first", as the day of a date. */
    private fun englishDay(index: Int): Rewrite? {
        val key = words[index].key
        lexicon.dayOrdinals[key]?.let { return Rewrite(index + 1, "$it") }
        val tens = lexicon.tens[key]
        if (tens != null && tens <= 30 && index + 1 < words.size && sentence.joinsNumber(index + 1)) {
            val unit = lexicon.dayOrdinals[words[index + 1].key]
            if (unit != null && unit <= 9 && tens + unit <= 31) return Rewrite(index + 2, "${tens + unit}")
        }
        val day = pieces(index).firstOrNull()?.takeIf { it.value in 1..31 } ?: return null
        return Rewrite(day.end, "${day.value}")
    }

    /**
     * English year read in two halves: "twenty twenty-six" → "2026", "nineteen eighty-four" →
     * "1984". Only 19xx and 20xx, the years a dictation names.
     */
    private fun englishYear(pieces: List<SpokenNumberPiece>, position: Int): Rewrite? {
        if (isFrench || position + 1 >= pieces.size) return null
        val century = pieces[position]
        val rest = pieces[position + 1]
        if (century.value !in 19..20 || century.wordCount != 1 || rest.value !in 10..99) return null
        if (isTiedToNextWord(rest.end)) return null
        return Rewrite(rest.end, "${century.value * 100 + rest.value}")
    }

    // --- English clock times ---

    /**
     * "at two thirty" → "at 2:30", "two thirty PM" → "2:30 PM". Needs the word before ("at", "by",
     * "around"…) or "am"/"pm" after: "three thirty-page reports" is not a time.
     */
    private fun englishTime(pieces: List<SpokenNumberPiece>, position: Int): Rewrite? {
        if (isFrench || position + 1 >= pieces.size) return null
        val hour = pieces[position]
        val minutes = pieces[position + 1]
        if (hour.value !in 1..12 || hour.wordCount != 1 || minutes.value !in 10..59) return null
        if (isTiedToNextWord(minutes.end)) return null
        val hasPrefix = position == 0 && hour.start > 0 && words[hour.start - 1].key in lexicon.timePrefixes
        val hasSuffix = position + 1 == pieces.lastIndex && isMeridiem(minutes.end)
        return if (hasPrefix || hasSuffix) Rewrite(minutes.end, "${hour.value}:${twoDigits(minutes.value)}") else null
    }

    /** "am", "pm", "PM", "a.m.", "p.m.". */
    private fun isMeridiem(index: Int): Boolean {
        if (index >= words.size || words[index].gapBefore != " ") return false
        val key = words[index].key
        if (key == "am" || key == "pm") return true
        return (key == "a" || key == "p") && index + 1 < words.size && words[index + 1].key == "m" &&
            words[index + 1].gapBefore == "."
    }

    // --- Writing ---

    /**
     * Digits, grouped by thousands from 10 000 up (« 12 500 », "12,500"). A round number of millions
     * keeps its scale word: « trois millions » → « 3 millions ».
     */
    private fun rendered(piece: SpokenNumberPiece): String {
        val lastWord = words[piece.end - 1]
        val scale = lexicon.scales[lastWord.key]
        return if (scale != null && scale >= 1_000_000 && piece.value % scale == 0L) {
            grouped(piece.value / scale) + " " + lastWord.text
        } else {
            grouped(piece.value)
        }
    }

    private fun grouped(value: Long): String {
        val digits = value.toString()
        if (value < 10_000) return digits
        return digits.reversed().chunked(3).joinToString(lexicon.thousandsSeparator).reversed()
    }

    private fun twoDigits(value: Long): String = value.toString().padStart(2, '0')

    private companion object {
        const val SENTENCE_ENDS = ".!?…"
        const val QUOTES_AND_BRACKETS = "\"'“”‘’«»()[]"
        const val LINE_BREAKS = "\n\r\u000B\u000C\u0085\u2028\u2029"
    }
}
