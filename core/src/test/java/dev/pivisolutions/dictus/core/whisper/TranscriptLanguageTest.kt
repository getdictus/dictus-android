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
        assertEquals("es", TranscriptLanguage.of("Hemos contado mil sesenta y cinco personas en la sala esta mañana."))
        assertEquals("it", TranscriptLanguage.of("Sono mille euro, grazie."))
        assertEquals("nl", TranscriptLanguage.of("Het kost vijftig cent."))
    }

    /** The number pass must not read "cents" as a French hundred (#574). */
    @Test
    fun `number words tell French from English`() {
        assertEquals("fr", TranscriptLanguage.of("Vingt-trois euros."))
        assertEquals("fr", TranscriptLanguage.of("Quatre-vingt-dix-neuf."))
        assertEquals("en", TranscriptLanguage.of("Fifty cents."))
        assertEquals("en", TranscriptLanguage.of("Twenty-three dollars."))
        // Words the two languages, or another one, share.
        for (text in listOf("Six.", "Cent.", "Six millions.", "Onze.", "Quinze.", "Ten.", "Four.")) {
            assertNull(text, TranscriptLanguage.of(text))
        }
    }

    /** A word that two of the languages have speaks for neither of the added ones. */
    @Test
    fun `a word of two languages does not hide the one spoken`() {
        for ((code, texts) in mapOf(
            "pt" to listOf("Este é um livro.", "Esta é boa.", "Porque eu sei.", "O sono é bom."),
            "fr" to listOf("Je suis las.", "Il alla dormir.", "Un chat perché.", "Une anche neuve."),
            "en" to listOf("The van broke down.", "The hay smells good.", "Yo, that works."),
            "de" to listOf("Ich muss los.", "Er las und schlief.", "Heb das auf."),
            "it" to listOf("Io tengo questo."),
            "nl" to listOf("Vijftig.", "Vijfentwintig.", "Tweehonderdvijf.", "Zeventien."),
        )) {
            for (text in texts) assertEquals(text, code, TranscriptLanguage.of(text))
        }
        // German has these too.
        for (text in listOf("Vier.", "Acht.", "Elf.")) assertNull(text, TranscriptLanguage.of(text))
    }

    /** French and English sentences with words that look like another language's. */
    @Test
    fun `the other languages take no French or English text`() {
        for (text in listOf(
            "Il y a un van devant la porte.", "Je te dis que tu es là.", "Prends la clé de la voiture.", "Vous êtes dans El Paso.",
        )) {
            assertEquals(text, "fr", TranscriptLanguage.of(text))
        }
        for (text in listOf("The van is here.", "It is the best of Los Angeles.", "He has to see it.")) {
            assertEquals(text, "en", TranscriptLanguage.of(text))
        }
    }

    @Test
    fun `a text without a leading language has none`() {
        assertNull(TranscriptLanguage.of("Euh."))
        assertNull(TranscriptLanguage.of(""))
        assertNull(TranscriptLanguage.of("the chat est"))
    }
}
