package dev.pivisolutions.dictus.core.numbers

/**
 * Writes numbers dictated in words as digits (#574): « mille soixante-cinq » → « 1065 »,
 * « quatorze heures trente » → « 14 h 30 », « le sept décembre » → « le 7 décembre ». French and
 * English only.
 *
 * Port of iOS `SpokenNumbers` (dictus-ios #1068, #1328). Same output for the same input, but for
 * the texts below, which iOS damages. The code marks each one "Android only"; change any other rule
 * on iOS first.
 * - A compound ordinal stays in words: "twenty-first", « vingt-deuxième ».
 * - "May one ask" stays in words.
 * - « millions » and « milliards » alone stay in words: « des millions de personnes ».
 * - A number that a hyphen ties to the next word ends neither a year nor a time: "twenty
 *   twenty-dollar bills", "from three thirty-page reports".
 * - « nonante et un » is 91, and so on for « septante », « huitante » and « octante ».
 *
 * A run of number words ("span") is read as one or more cardinals ([SpokenNumberParser]). A
 * cardinal is written in digits only when one of these holds:
 * - it is compound: two words or more (« vingt-trois », « trois cents »);
 * - its value is 13 or more (« quinze », « vingt »);
 * - it is followed by a unit, a percent, a month or an acronym (« trois euros », « trois PR »), or
 *   it is the day of an English date ("December seven");
 * - it comes right after a numbering word (« numéro cinq », "issue five").
 *
 * Never: the article (« un », « une », "one") or a scale word alone (« Mille excuses », "a
 * hundred"), an ordinal outside a date (« premier ministre »), or an idiom (« cent fois », « sur
 * son trente et un »). « deux ou trois choses » stays. Nor a span that touches digits
 * (« 5 cent 6 euros »): the engine wrote that number half in digits, and it stays as written. Only
 * the day of an English date may touch its digit year.
 *
 * WHY lists and not a full grammar: on iOS, NeMo's inverse normalization damaged 23 of 76
 * dictations (`plus` → `+`, `at` → `@`), so a word that no list holds is never touched.
 */
object SpokenNumbers {

    internal enum class Language {
        FRENCH, ENGLISH;

        companion object {
            /** From a language code: "fr", "fr-FR", "en-US"… Null for any other language. */
            fun of(code: String?): Language? = when (code?.lowercase()?.take(2)) {
                "fr" -> FRENCH
                "en" -> ENGLISH
                else -> null
            }
        }
    }

    /**
     * What the pass did.
     *
     * @param protected where the ranges of `protecting` are in [text]: digits are shorter than
     *   words, so every offset after a number moves.
     * @param written the parts of [text] the pass rewrote, in ascending order.
     */
    data class Outcome(
        val text: String,
        val protected: List<IntRange> = emptyList(),
        val written: List<Written> = emptyList(),
    )

    /**
     * A rewritten part of the text and the words it was dictated in, for `SpokenPunctuation`, which
     * reads the words around a cue.
     */
    data class Written(val range: IntRange, val firstWord: String, val lastWord: String)

    /**
     * [text] with its spoken numbers written in digits.
     *
     * @param languageCode "fr", "fr-FR", "en-US"… Any other language, or none, leaves the text as it is.
     * @param protecting ranges of [text] to copy as written, in ascending order: what the custom
     *   vocabulary wrote (`VocabularyReplacer.Outcome.writtenRanges`).
     */
    fun outcome(text: String, languageCode: String?, protecting: List<IntRange> = emptyList()): Outcome {
        val language = Language.of(languageCode) ?: return Outcome(text, protecting)
        val rewritten = SpokenNumberRules(SpokenNumberSentence.of(text, protecting), language).rewritten()
        if (rewritten.changes.isEmpty()) return Outcome(text, protecting)
        var nextChange = 0
        var shift = 0
        val protected = protecting.map { range ->
            while (nextChange < rewritten.changes.size && rewritten.changes[nextChange].originalEnd <= range.first) {
                shift = rewritten.changes[nextChange++].shift
            }
            range.first + shift..range.last + shift
        }
        return Outcome(rewritten.text, protected, rewritten.changes.map { it.written })
    }

    /** [outcome], the text only. */
    fun converted(text: String, languageCode: String?, protecting: List<IntRange> = emptyList()): String =
        outcome(text, languageCode, protecting).text
}
