package dev.pivisolutions.dictus.core.vocabulary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A selection in a history entry becomes a variant, and the entry it makes corrects the next
 * dictation. Port of iOS `ObservedVariantTests` (#723 on iOS, #210).
 */
class ObservedVariantTest {

    // Cleaning the selection

    @Test
    fun `a word selected alone is taken as is`() {
        assertEquals("cubernetes", ObservedVariant.from("cubernetes"))
    }

    @Test
    fun `sentence marks and quotes at either end are dropped`() {
        assertEquals("cloud code", ObservedVariant.from("cloud code,"))
        assertEquals("parakit", ObservedVariant.from(" «parakit» "))
        assertEquals("dictus", ObservedVariant.from("(dictus)."))
    }

    @Test
    fun `punctuation inside a spelling is kept`() {
        assertEquals("l'ampli", ObservedVariant.from("l'ampli"))
        assertEquals("node.js", ObservedVariant.from("node.js"))
    }

    @Test
    fun `marks that end real spellings are kept`() {
        assertEquals("C#", ObservedVariant.from("C#"))
        assertEquals("c++", ObservedVariant.from("c++"))
    }

    @Test
    fun `a span across a line break is joined with one space`() {
        assertEquals("cloud code", ObservedVariant.from("cloud\n  code"))
        assertEquals("cloud code", ObservedVariant.from("cloud code"))
    }

    @Test
    fun `nothing usable gives no variant`() {
        assertNull(ObservedVariant.from(""))
        assertNull(ObservedVariant.from("  \n"))
        assertNull(ObservedVariant.from(" , . "))
    }

    @Test
    fun `a selection longer than a variant may be gives no variant`() {
        // VocabularyEntry would drop it, and the sheet would open with nothing in it.
        val atLimit = "a".repeat(VocabularyEntry.MAX_FIELD_LENGTH)
        assertEquals(atLimit, ObservedVariant.from(atLimit))
        assertNull(ObservedVariant.from(atLimit + "a"))
    }

    // Merging into a stored term

    @Test
    fun `adding a variant keeps the entry its date and its switch`() {
        val stored = requireNotNull(
            VocabularyEntry.create(term = "Kubernetes", variants = listOf("cubernetes"), isEnabled = false, dateAdded = 1_000),
        )
        val merged = stored.addingVariants(listOf("kubernetès"))
        assertEquals(stored.id, merged.id)
        assertEquals(1_000L, merged.dateAdded)
        assertFalse(merged.isEnabled)
        assertEquals(listOf("cubernetes", "kubernetès"), merged.variants)
    }

    @Test
    fun `adding a variant already there changes nothing`() {
        val stored = requireNotNull(VocabularyEntry.create(term = "Kubernetes", variants = listOf("cubernetes")))
        assertEquals(stored, stored.addingVariants(listOf("CUBERNETES")))
        assertEquals(stored, stored.addingVariants(listOf("Kubernetes")))
    }

    @Test
    fun `the store finds a stored term whatever the case`() {
        val stored = requireNotNull(VocabularyEntry.create(term = "Kubernetes", variants = listOf("cubernetes")))
        val entries = listOf(stored)

        assertEquals(stored.id, VocabularyStore.entryMatchingTerm(entries, "  kubernetes ")?.id)
        assertNull(VocabularyStore.entryMatchingTerm(entries, "Kube"))
        assertNull(VocabularyStore.entryMatchingTerm(entries, "   "))
    }

    // End to end, without the screen

    @Test
    fun `an entry made from a selection corrects the next transcript`() {
        // The variant the sheet is prefilled with, the term the user types, the entry the sheet
        // builds, and the pass every dictation goes through.
        val variant = requireNotNull(ObservedVariant.from("parakit,"))
        val entry = requireNotNull(
            VocabularyEntry.create(term = "Parakeet", variants = VocabularyEntry.variantsFromLine(variant)),
        )
        assertTrue(entry.hasEffect)
        assertEquals(
            "J'utilise Parakeet sur Android.",
            CustomVocabulary.corrected("J'utilise parakit sur Android.", listOf(entry)),
        )
    }

    @Test
    fun `a variant merged into a stored term corrects the next transcript`() {
        val stored = requireNotNull(VocabularyEntry.create(term = "Parakeet", variants = listOf("parakit")))
        val variant = requireNotNull(ObservedVariant.from("para kit"))
        val merged = stored.addingVariants(listOf(variant))
        assertEquals("Parakeet puis Parakeet", CustomVocabulary.corrected("parakit puis para kit", listOf(merged)))
    }
}
