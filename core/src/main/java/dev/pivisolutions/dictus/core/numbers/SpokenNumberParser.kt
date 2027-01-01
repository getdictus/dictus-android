package dev.pivisolutions.dictus.core.numbers

/**
 * One cardinal read from consecutive number words: « vingt et un » is one piece of value 21 over
 * three words; « deux trois » is two pieces.
 *
 * @param start index of its first word in the sentence.
 * @param end index after its last word.
 */
internal data class SpokenNumberPiece(val value: Long, val start: Int, val end: Int) {
    val wordCount: Int get() = end - start
}

/**
 * Splits a run of number words into cardinals, greedily: each piece takes as many words as still
 * make one well-formed number, and the next piece starts where that stops.
 *
 * WHY greedy splitting rather than one value per run: an engine that writes numbers in words can
 * leave out the hyphens and the commas, so a phone number arrives as « zéro six douze
 * trente-quatre ». A number never follows a smaller one of the same order (« douze trente », « deux
 * trois »), which is exactly where a piece ends.
 *
 * @param words the lowercased words of the sentence.
 */
internal class SpokenNumberParser(
    private val lexicon: SpokenNumberLexicon,
    private val isFrench: Boolean,
    private val words: List<String>,
) {
    /** A value and the index after its last word. */
    private class Read(val value: Long, val end: Int)

    /**
     * The pieces of the run [start] until [limit]. Stops early, and returns what it has, at a word
     * that cannot start a piece (a joiner left over, as in « deux et trois »).
     */
    fun pieces(start: Int, limit: Int): List<SpokenNumberPiece> {
        val pieces = ArrayList<SpokenNumberPiece>()
        var index = start
        while (index < limit) {
            val piece = number(index, limit) ?: break
            pieces += piece
            index = piece.end
        }
        return pieces
    }

    /**
     * A full cardinal: groups below a thousand, each optionally followed by a scale word smaller
     * than the previous one (« deux millions trois cent mille quatre »).
     */
    private fun number(start: Int, limit: Int): SpokenNumberPiece? {
        var total = 0L
        var index = start
        var lastScale = Long.MAX_VALUE
        while (index < limit) {
            val group = belowThousand(index, limit)
            val afterGroup = group?.end ?: index
            val scale = if (afterGroup < limit) lexicon.scales[words[afterGroup]] else null
            if (scale != null && scale < lastScale) {
                total += (group?.value ?: 1) * scale
                lastScale = scale
                index = afterGroup + 1
                continue
            }
            if (group != null) {
                total += group.value
                index = group.end
            }
            break
        }
        return if (index > start) SpokenNumberPiece(total, start, index) else null
    }

    /** 0 to 999: "[unit] cent [below hundred]", or a value below a hundred. */
    private fun belowThousand(start: Int, limit: Int): Read? {
        val hundreds = hundreds(start, limit) ?: return belowHundred(start, limit)
        val index = hundreds.end
        // English "one hundred and five".
        val afterJoiner = if (!isFrench && index + 1 < limit && words[index] == lexicon.joiner) {
            belowHundred(index + 1, limit)
        } else {
            null
        }
        val rest = afterJoiner ?: belowHundred(index, limit) ?: return hundreds
        return Read(hundreds.value + rest.value, rest.end)
    }

    /** « cent » alone (French), "<unit> cent(s)", English "<1–99> hundred" ("nineteen hundred"). */
    private fun hundreds(start: Int, limit: Int): Read? {
        if (start >= limit) return null
        if (words[start] in lexicon.hundreds) return if (isFrench) Read(100, start + 1) else null
        val prefix = belowHundred(start, limit) ?: return null
        if (prefix.end >= limit || words[prefix.end] !in lexicon.hundreds) return null
        // French says « deux cents » but never « vingt cents »; English says both.
        val allowed = if (isFrench) prefix.value in 2..9 && prefix.end == start + 1 else prefix.value in 1..99
        return if (allowed) Read(prefix.value * 100, prefix.end + 1) else null
    }

    /** 0 to 99. */
    private fun belowHundred(start: Int, limit: Int): Read? {
        if (start >= limit) return null
        val first = words[start]
        val next = if (start + 1 < limit) words[start + 1] else null
        if (isFrench && first == "quatre" && (next == "vingt" || next == "vingts")) {
            return tensFollowers(80, start + 2, limit)
        }
        lexicon.tens[first]?.let { return tensFollowers(it, start + 1, limit) }
        lexicon.teens[first]?.let { teen ->
            // French « dix sept », « dix-huit », « dix neuf ».
            val unit = if (isFrench && teen == 10L && next != null) lexicon.units[next] else null
            return if (unit != null && unit in 7..9) Read(10 + unit, start + 2) else Read(teen, start + 1)
        }
        return lexicon.units[first]?.let { Read(it, start + 1) }
    }

    /**
     * What may follow a tens word: a unit (« vingt-trois »), « et un » (« vingt et un »,
     * « nonante et un »), and in French after 60 and 80 a teen (« soixante-dix-huit », « quatre-vingt-onze »).
     */
    private fun tensFollowers(tens: Long, index: Int, limit: Int): Read {
        if (index >= limit) return Read(tens, index)
        val next = words[index]
        val afterJoiner = if (next == lexicon.joiner && index + 1 < limit) words[index + 1] else null
        if (isFrench && (tens == 60L || tens == 80L)) {
            if (next in lexicon.teens) {
                val teen = belowHundred(index, limit)
                if (teen != null && teen.value in 10..19) return Read(tens + teen.value, teen.end)
            }
            if (tens == 60L && afterJoiner == "onze") return Read(71, index + 2)
        }
        // Not after « quatre-vingt ». The regional tens are Android only: iOS writes « 90 et un euros ».
        if (isFrench && lexicon.tens[words[index - 1]] == tens && (afterJoiner == "un" || afterJoiner == "une")) {
            return Read(tens + 1, index + 2)
        }
        val unit = lexicon.units[next]
        return if (unit != null && unit in 1..9) Read(tens + unit, index + 1) else Read(tens, index)
    }
}
