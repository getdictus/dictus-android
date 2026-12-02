package dev.pivisolutions.dictus.vocabulary

import dev.pivisolutions.dictus.core.vocabulary.VocabularyEntry
import dev.pivisolutions.dictus.core.vocabulary.VocabularyStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/** The add / edit sheet's rules, iOS `VocabularyEditorView` (#208). */
class VocabularyEditorRulesTest {

    private val kubernetes = requireNotNull(VocabularyEntry.create("Kubernetes", listOf("cubernetes")))
    private val newId = UUID.randomUUID()

    private fun rules(
        term: String,
        line: String = "",
        original: VocabularyEntry? = null,
        entries: List<VocabularyEntry> = listOf(kubernetes),
        isObserved: Boolean = false,
    ) = VocabularyEditorRules(original, entries, term, line, newId, now = 42L, isObserved = isObserved)

    @Test
    fun `an empty term cannot be saved`() {
        assertNull(rules("  ").candidate)
        assertFalse(rules("  ").canSave)
    }

    @Test
    fun `the variants field is split on commas and cleaned by the entry`() {
        val candidate = requireNotNull(rules(" Claude ", "clode,  cloud , ,Clode").candidate)
        assertEquals("Claude", candidate.term)
        assertEquals(listOf("clode", "cloud"), candidate.variants)
        assertEquals(newId, candidate.id)
        assertEquals("clode, cloud", candidate.variantsLine)
    }

    @Test
    fun `a term alone is saved, and the sheet says it changes nothing yet`() {
        val alone = rules("Claude")
        assertTrue(alone.canSave)
        assertTrue(alone.variantsMissing)
        assertFalse(rules("Claude", "clode").variantsMissing)
    }

    @Test
    fun `a new term already stored, whatever its case, is refused`() {
        val duplicate = rules("kubernetes ", "k8s")
        assertTrue(duplicate.duplicatesAnotherTerm)
        assertFalse(duplicate.canSave)
    }

    @Test
    fun `editing keeps the entry's own term, id, date and switch`() {
        val off = kubernetes.withEnabled(false)
        val edit = rules("Kubernetes", "cubernetes, kuber netes", original = off, entries = listOf(off))
        assertFalse(edit.duplicatesAnotherTerm)
        assertTrue(edit.canSave)
        val candidate = requireNotNull(edit.candidate)
        assertEquals(off.id, candidate.id)
        assertEquals(off.dateAdded, candidate.dateAdded)
        assertFalse(candidate.isEnabled)
    }

    @Test
    fun `a new term at the limit is refused, an edit is not`() {
        val full = (1..VocabularyStore.MAX_ENTRIES).map { requireNotNull(VocabularyEntry.create("term$it")) }
        assertTrue(rules("Claude", entries = full).exceedsLimit)
        assertFalse(rules("Claude", entries = full).canSave)
        assertTrue(rules("term1", "terme un", original = full.first(), entries = full).canSave)
    }

    // Opened from a selection in History (#210), iOS `.observed(variant:)`

    @Test
    fun `a sheet opened from a selection starts with it as the variant and an empty term`() {
        val subject = VocabularyEditorSubject.Observed("parakit")
        assertEquals("", subject.initialTerm)
        assertEquals("parakit", subject.initialVariantsLine)
        assertEquals("", VocabularyEditorSubject.New.initialVariantsLine)
        assertEquals("cubernetes", VocabularyEditorSubject.Existing(kubernetes).initialVariantsLine)
    }

    @Test
    fun `a new term typed on a selection adds an entry with the selection as its variant`() {
        val observed = rules("Parakeet", "parakit", isObserved = true)
        assertTrue(observed.canSave)
        assertTrue(observed.isNew)
        assertNull(observed.mergeTarget)
        val entry = requireNotNull(observed.entryToSave)
        assertEquals("Parakeet", entry.term)
        assertEquals(listOf("parakit"), entry.variants)
    }

    @Test
    fun `a stored term typed on a selection merges the variant into it`() {
        val off = kubernetes.withEnabled(false)
        val merge = rules("kubernetes ", "kubernetès", entries = listOf(off), isObserved = true)
        assertEquals(off.id, merge.mergeTarget?.id)
        assertFalse(merge.isNew)
        assertTrue(merge.canSave)
        val entry = requireNotNull(merge.entryToSave)
        assertEquals(off.id, entry.id)
        assertEquals(off.dateAdded, entry.dateAdded)
        assertFalse(entry.isEnabled)
        assertEquals(listOf("cubernetes", "kubernetès"), entry.variants)
    }

    @Test
    fun `a merge without a variant cannot be saved`() {
        assertFalse(rules("Kubernetes", "", isObserved = true).canSave)
    }

    @Test
    fun `a merge still fits when the vocabulary is full, a new term does not`() {
        val full = listOf(kubernetes) + (1 until VocabularyStore.MAX_ENTRIES).map {
            requireNotNull(VocabularyEntry.create("term$it"))
        }
        assertTrue(rules("Kubernetes", "kuber", entries = full, isObserved = true).canSave)
        val newOne = rules("Parakeet", "parakit", entries = full, isObserved = true)
        assertTrue(newOne.exceedsLimit)
        assertFalse(newOne.canSave)
    }

    // Opened from a vocabulary suggestion (#211)

    private fun suggested(term: String, line: String, entries: List<VocabularyEntry> = listOf(kubernetes)) =
        VocabularyEditorRules(null, entries, term, line, newId, now = 42L, mergesWithStoredTerm = true)

    @Test
    fun `a sheet opened from a suggestion adds its variants to a term already stored`() {
        val merge = suggested("kubernetes", "kuber netes")
        assertEquals(kubernetes, merge.mergeTarget)
        assertFalse(merge.isNew)
        assertTrue(merge.canSave)
        val stored = requireNotNull(merge.entryToSave)
        assertEquals(kubernetes.id, stored.id)
        assertEquals(listOf("cubernetes", "kuber netes"), stored.variants)
    }

    @Test
    fun `a merge needs a variant, and still fits at the limit`() {
        assertFalse(suggested("Kubernetes", "").canSave)
        val full = listOf(kubernetes) + (2..VocabularyStore.MAX_ENTRIES).map { requireNotNull(VocabularyEntry.create("term$it")) }
        assertTrue(suggested("Kubernetes", "k8s", entries = full).canSave)
        assertFalse(suggested("Claude", "clode", entries = full).canSave)
    }

    @Test
    fun `a suggestion for a new term is stored as a new entry`() {
        val fresh = suggested("Hermes", "airmes")
        assertNull(fresh.mergeTarget)
        assertTrue(fresh.isNew)
        assertEquals(newId, fresh.entryToSave?.id)
    }
}
