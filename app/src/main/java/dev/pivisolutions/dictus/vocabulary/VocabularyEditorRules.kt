package dev.pivisolutions.dictus.vocabulary

import dev.pivisolutions.dictus.core.vocabulary.VocabularyEntry
import dev.pivisolutions.dictus.core.vocabulary.VocabularyStore
import java.util.UUID

/**
 * What the add / edit sheet decides from its two fields, iOS `VocabularyEditorView` (#208).
 *
 * WHY apart from the composable: these are the rules a unit test can hold the sheet to, and
 * the Save button and the store must never disagree. The candidate is built with
 * [VocabularyEntry.create] itself rather than validated by a copy of its rules.
 *
 * @param original the entry being edited, null for a new term.
 * @param isObserved the sheet was opened from a selection in History (#210).
 * @param entries what the store holds now, for the duplicate and limit checks.
 * @param mergesWithStoredTerm a sheet opened from a suggestion (#211), iOS `observedVariant != nil`:
 *   the user came to say "Dictus wrote this", so a term already stored takes the variants instead
 *   of being refused as a duplicate.
 */
internal class VocabularyEditorRules(
    private val original: VocabularyEntry?,
    private val entries: List<VocabularyEntry>,
    private val term: String,
    private val variantsLine: String,
    private val newId: UUID,
    private val now: Long,
    private val isObserved: Boolean = false,
    private val mergesWithStoredTerm: Boolean = false,
) {

    /** What Save would store, or null when the term is empty or too long. */
    val candidate: VocabularyEntry? = VocabularyEntry.create(
        term = term,
        variants = VocabularyEntry.variantsFromLine(variantsLine),
        isEnabled = original?.isEnabled ?: true,
        id = original?.id ?: newId,
        dateAdded = original?.dateAdded ?: now,
    )

    val duplicatesAnotherTerm: Boolean =
        term.isNotBlank() && VocabularyStore.containsTerm(entries, term, excluding = original?.id)

    /**
     * The stored entry the variants join instead of a new one, iOS `mergeTarget` (#210, #211).
     *
     * Only for a sheet opened from History or from a suggestion: there the user came to say
     * "Dictus wrote this", and refusing a term they already taught Dictus as a duplicate would send
     * them to retype the variant by hand. The plain « Ajouter un terme » sheet keeps refusing the
     * duplicate.
     */
    val mergeTarget: VocabularyEntry? =
        if ((isObserved || mergesWithStoredTerm) && original == null) {
            VocabularyStore.entryMatchingTerm(entries, term)
        } else {
            null
        }

    /** What Save stores: the stored entry with the new variants on a merge, the candidate otherwise. */
    val entryToSave: VocabularyEntry? =
        candidate?.let { built -> mergeTarget?.addingVariants(built.variants) ?: built }

    /** Whether Save adds an entry. A merge is an update: it keeps its place, date and switch. */
    val isNew: Boolean = original == null && mergeTarget == null

    /**
     * A new term the store has no room for. The list's add button is disabled at the cap; a sheet
     * opened from History or a suggestion is not, because a merge still fits, so the refusal is
     * said here.
     */
    val exceedsLimit: Boolean = isNew && entries.size >= VocabularyStore.MAX_ENTRIES

    /** A term with no variant yet: saved, to watch, and the sheet says it changes nothing (#819). */
    val variantsMissing: Boolean = candidate?.hasEffect == false

    /** A merge still needs a variant: without one Save would store nothing and close as if it had. */
    val canSave: Boolean = candidate != null && !exceedsLimit &&
        if (mergeTarget != null) candidate.hasEffect else !duplicatesAnotherTerm
}
