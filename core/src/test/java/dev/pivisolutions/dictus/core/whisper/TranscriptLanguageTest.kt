package dev.pivisolutions.dictus.core.whisper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The language of a transcript whose engine chose it (#582). */
class TranscriptLanguageTest {

    @Test
    fun `each language is read from its common words`() {
        assertEquals("fr", TranscriptLanguage.of("Euh, je voudrais un café."))
        assertEquals("fr", TranscriptLanguage.of("C'est bon, euh, j'arrive."))
        assertEquals("en", TranscriptLanguage.of("Um, I think it is fine."))
        assertEquals("en", TranscriptLanguage.of("I am at the office."))
        assertEquals("de", TranscriptLanguage.of("Wir treffen uns um neun."))
        assertEquals("pt", TranscriptLanguage.of("Eu quero um café."))
    }

    @Test
    fun `a text without a leading language has none`() {
        assertNull(TranscriptLanguage.of("Euh."))
        assertNull(TranscriptLanguage.of(""))
        assertNull(TranscriptLanguage.of("the chat est"))
    }
}
