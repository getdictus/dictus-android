package dev.pivisolutions.dictus.core.vocabulary

/**
 * What a selection in a saved transcript becomes when the user picks « Ajouter au vocabulaire »
 * on it. Port of iOS `ObservedVariant` (#723 on iOS, #210).
 *
 * The selection is the evidence: it is what the engine actually wrote, so it goes in the
 * entry's variants, and the user types the correct spelling as the term.
 *
 * WHY the selection is cleaned rather than taken as is: [VocabularyReplacer] matches a variant
 * character for character, between word boundaries. A span dragged one character too far
 * carries a comma, and a variant `cloud code,` matches almost nothing. Sentence punctuation
 * and quotes at either end are dropped; punctuation **inside** the span is kept (`l'ampli`,
 * `Node.js`). A span across a line break is joined with one space.
 */
object ObservedVariant {

    /**
     * Characters dropped from either end, after whitespace: what a selection picks up from the
     * text around a word. Not `#`, `+`, `@` or `&`, which end real spellings (`C#`, `C++`).
     */
    private const val SURROUNDING_MARKS = ".,;:!?…\"'«»“”‘’()[]{}"

    /** What [Char.isWhitespace] accepts, as a run: no-break spaces included, as Swift's `isWhitespace`. */
    private val WHITESPACE_RUN = Regex("[\\p{javaWhitespace}\\p{Z}]+")

    /**
     * The variant a selection stands for, or null when there is nothing usable in it: empty,
     * whitespace or marks only, or longer than [VocabularyEntry.MAX_FIELD_LENGTH] once cleaned.
     * [VocabularyEntry.create] would drop such a variant, and an action that opens a sheet with
     * nothing in it is worse than no action.
     */
    fun from(selection: String): String? {
        val trimmed = selection.trim { it.isWhitespace() || it in SURROUNDING_MARKS }
        val joined = trimmed.split(WHITESPACE_RUN).joinToString(" ")
        if (joined.isEmpty() || VocabularyReplacer.graphemes(joined).size > VocabularyEntry.MAX_FIELD_LENGTH) {
            return null
        }
        return joined
    }
}
