package dev.pivisolutions.dictus.ime.suggestion

import dev.pivisolutions.dictus.ime.ui.SuggestionPresentationMode
import dev.pivisolutions.dictus.ime.ui.typedWordQuoted
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The typed word's row flags are the published row's only (#458, CodeRabbit on #461). */
class TypedWordRowTest {
    @Test
    fun `a kept word's row no longer quotes the next word once its lookup starts`() {
        val row = TypedWordRow()
        row.published(keepsTypedWord = true, correctsTypedWord = false)
        assertTrue(row.quoted())

        // The next key asks for new completions: the bar shows the typed word alone meanwhile.
        row.clear()

        assertFalse(row.keepsTypedWord.value)
        assertFalse(row.quoted())
    }

    @Test
    fun `a corrected word's row no longer quotes the next word once its lookup starts`() {
        val row = TypedWordRow()
        row.published(keepsTypedWord = false, correctsTypedWord = true)
        assertTrue(row.quoted())

        row.clear()

        assertFalse(row.correctsTypedWord.value)
        assertFalse(row.quoted())
    }

    @Test
    fun `a new row replaces both flags`() {
        val row = TypedWordRow()
        row.published(keepsTypedWord = true, correctsTypedWord = false)

        row.published(keepsTypedWord = false, correctsTypedWord = true)

        assertFalse(row.keepsTypedWord.value)
        assertTrue(row.correctsTypedWord.value)
    }

    private fun TypedWordRow.quoted() =
        typedWordQuoted(SuggestionPresentationMode.COMPLETION, null, keepsTypedWord.value, correctsTypedWord.value)
}
