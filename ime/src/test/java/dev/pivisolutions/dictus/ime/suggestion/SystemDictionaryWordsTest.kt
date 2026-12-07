package dev.pivisolutions.dictus.ime.suggestion

import dev.pivisolutions.dictus.ime.suggestion.SystemDictionaryWords.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** iOS `AppleDictionaryWordsTests` cases (dictus-ios #1102), on a fixed dictionary. */
class SystemDictionaryWordsTest {
    /** `texted`, `coworker`, `Venmo`, `Hulu` are words; anything else a typo; `pending` not answered yet. */
    private val dictionary = SystemSpelling { word ->
        when (word) {
            "texted", "coworker", "Venmo", "Hulu", "Texted" -> true
            "pending", "Pending" -> null
            else -> false
        }
    }

    private fun verdict(word: String, hostAddsCapitals: Boolean = true) =
        SystemDictionaryWords.verdict(word, dictionary, hostAddsCapitals)

    @Test
    fun `a word the dictionary holds is kept`() {
        assertEquals(Verdict.Keep, verdict("texted"))
        assertEquals(Verdict.Keep, verdict("coworker"))
        assertEquals(Verdict.Keep, verdict("Texted"))
    }

    @Test
    fun `a name the dictionary holds only with a capital takes it`() {
        assertEquals(Verdict.Spelling("Venmo"), verdict("venmo"))
        assertEquals(Verdict.Spelling("Hulu"), verdict("hulu"))
    }

    @Test
    fun `a field without capitals keeps the name as typed`() {
        assertEquals(Verdict.Keep, verdict("venmo", hostAddsCapitals = false))
    }

    @Test
    fun `shorthand is kept without asking`() {
        val nothingKnown = SystemSpelling { error("asked $it") }
        assertEquals(Verdict.Keep, SystemDictionaryWords.verdict("ngl", nothingKnown, true))
        assertEquals(Verdict.Keep, SystemDictionaryWords.verdict("IDK", nothingKnown, true))
    }

    @Test
    fun `a typo, an unanswered word or a word that is not plain letters is left to the trie`() {
        assertNull(verdict("teh"))
        assertNull(verdict("pending"))
        // A capital typed somewhere is the user's: no lowercase lookup, no recasing.
        assertNull(verdict("vEnmo"))
        for (word in listOf("a", "co-worker", "venmo2", "venmo's", "café")) assertNull(word, verdict(word))
    }

    @Test
    fun `a lowercase word is asked with its capital, a capitalised one alone`() {
        assertEquals(listOf("venmo", "Venmo"), SystemDictionaryWords.asked("venmo"))
        assertEquals(listOf("Venmo"), SystemDictionaryWords.asked("Venmo"))
    }
}
