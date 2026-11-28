package dev.pivisolutions.dictus.core.vocabulary

/**
 * One word the History suggests adding to the vocabulary, iOS `VocabularySuggestion` (#211).
 *
 * The forms are the evidence, what the engine actually wrote: they become the variants of the
 * entry the user creates on « Ajouter ».
 *
 * Two kinds, told apart by [term]. A **paired** suggestion was anchored on a word the keyboard
 * learned from the user's typing: that word is the correct spelling, so it is prefilled. A
 * **History-only** suggestion is an unknown spelling with nothing to anchor it: the user types the
 * correct spelling, and it ranks after every paired one.
 */
data class VocabularySuggestion(
    /** `learned:` plus the learned word for a paired suggestion, the folded leading spelling otherwise. */
    val id: String,
    /** The correct spelling to prefill, for a paired suggestion; null otherwise. */
    val term: String?,
    /** The spellings seen, distinct ignoring case, most frequent first. */
    val forms: List<String>,
    /** How many times any of the forms appears, across all dictations. */
    val occurrences: Int,
    /** How many dictations contain at least one of the forms. The ranking key. */
    val dictationCount: Int,
    /** When the newest dictation containing a form was made, epoch milliseconds. */
    val lastSeen: Long,
    /**
     * Every occurrence reads as a correctly written name (capitalised mid-sentence, or an
     * acronym, never in lowercase). Ranked after the others: a name the engine spells right is
     * not a mistake.
     */
    val looksLikeName: Boolean,
) {
    /** The forms as the editor's variants field. */
    val variantsLine: String
        get() = forms.joinToString(", ")

    /** Whether the correct spelling came from the keyboard's learned words. */
    val isPaired: Boolean
        get() = term != null
}
