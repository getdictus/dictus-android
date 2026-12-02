package dev.pivisolutions.dictus.ime.suggestion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The English pronoun's capital mid-sentence (#437, iOS #1112 `EnglishCapitalITests`). */
class EnglishCapitalITest {

    /** What Space writes for [typed], the engine having decided [decided] (null: it keeps the word). */
    private fun written(typed: String, decided: String? = null, offersOnly: Boolean = false, capitals: Boolean = true) =
        EnglishCapitalI.written(typed, decided, offersOnly, capitals) ?: decided ?: typed

    @Test
    fun `a lone i and its contractions take the capital`() {
        assertEquals("I", written("i"))
        assertEquals("I'm", written("im"))
        assertEquals("I've", written("ive"))
        assertEquals("I'm", written("im", decided = "i'm"))
        for ((typed, expected) in listOf("i'm" to "I'm", "i'll" to "I'll", "i've" to "I've", "i'd" to "I'd", "i’m" to "I’m")) {
            assertEquals(typed, expected, written(typed))
        }
    }

    @Test
    fun `other words and a capital already typed are left alone`() {
        for (word in listOf("ill", "id", "well", "its", "in", "is", "it", "ice", "ii", "a", "I", "I'm")) {
            assertNull(word, EnglishCapitalI.written(word, null, offersOnly = false, hostAddsCapitals = true))
        }
        assertEquals("ill", written("ilk", decided = "ill"))
        // The trie's own capital stays the trie's.
        assertNull(EnglishCapitalI.written("im", "I'm", offersOnly = false, hostAddsCapitals = true))
    }

    @Test
    fun `a field without capitals gets none`() {
        assertEquals("i", written("i", capitals = false))
        assertEquals("i'm", written("im", decided = "i'm", capitals = false))
        assertEquals("im", written("im", capitals = false))
    }

    @Test
    fun `a word only offered in the bar is left to the bar`() {
        assertNull(EnglishCapitalI.written("i", null, offersOnly = true, hostAddsCapitals = true))
        assertNull(EnglishCapitalI.written("im", null, offersOnly = true, hostAddsCapitals = true))
    }
}
