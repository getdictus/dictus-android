package dev.pivisolutions.dictus.history

import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** When the selection toolbar offers « Ajouter au vocabulaire », iOS `TranscriptTextView` (#210). */
class TranscriptTextTest {

    private val text = "J'utilise parakit, sur Android."
    private val parakitComma = TextRange(10, 18)

    @Test
    fun `a selection with the vocabulary available offers its cleaned variant`() {
        assertEquals("parakit", vocabularyVariantFor(text, parakitComma, isVocabularyAvailable = true))
    }

    @Test
    fun `the item is absent without Pro or with the switch off`() {
        // Both read as one gate, ProFeatureSwitches.isAvailable(VOCABULARY), as iOS FeatureGate.
        assertNull(vocabularyVariantFor(text, parakitComma, isVocabularyAvailable = false))
    }

    @Test
    fun `the item is absent when the selection gives no variant`() {
        assertNull(vocabularyVariantFor(text, TextRange(17, 19), isVocabularyAvailable = true))
        assertNull(vocabularyVariantFor(text, TextRange(5), isVocabularyAvailable = true))
    }

    @Test
    fun `a selection made backwards gives the same variant`() {
        assertEquals("parakit", vocabularyVariantFor(text, TextRange(18, 10), isVocabularyAvailable = true))
    }
}
