package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.ln

class KeyboardLanguagePairTest {

    /** iOS #1123: only the French + English pair; Spanish and German stay monolingual. */
    @Test
    fun `only French and English have a partner, each other`() {
        assertEquals(SupportedLanguage.ENGLISH, KeyboardLanguagePair.of(SupportedLanguage.FRENCH)?.secondary)
        assertEquals(SupportedLanguage.FRENCH, KeyboardLanguagePair.of(SupportedLanguage.ENGLISH)?.secondary)
        assertNull(KeyboardLanguagePair.of(SupportedLanguage.SPANISH))
        assertNull(KeyboardLanguagePair.of(SupportedLanguage.GERMAN))
    }

    @Test
    fun `the other language of the pair`() {
        val pair = KeyboardLanguagePair(SupportedLanguage.FRENCH, SupportedLanguage.ENGLISH)
        assertEquals(SupportedLanguage.ENGLISH, pair.other(SupportedLanguage.FRENCH))
        assertEquals(SupportedLanguage.FRENCH, pair.other(SupportedLanguage.ENGLISH))
    }

    /** The top word is 0 nats; a word stored at half the scale is half the top count's log below it. */
    @Test
    fun `the trie frequency scale reads nats below the top word`() {
        val scale = TrieFrequencyScale(topCount = 1_000_000L)
        assertEquals(0.0, scale.logFrequency(65535), 1e-9)
        assertEquals(-ln(1_000_001.0) / 2, scale.logFrequency(65535 / 2), 1e-3)
        assertEquals(-ln(1_000_001.0), scale.logFrequency(0), 1e-9)
    }

    @Test
    fun `the last segment is what the trie stores`() {
        assertEquals("est", lastSegment("C'est"))
        assertEquals("est", lastSegment("c’est"))
        assertEquals("l", lastSegment("l'"))
        assertEquals("call", lastSegment("Call"))
    }
}
