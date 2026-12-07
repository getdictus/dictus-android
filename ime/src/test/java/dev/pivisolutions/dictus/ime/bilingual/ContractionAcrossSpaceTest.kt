package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContractionAcrossSpaceTest {

    private val frenchFirst = KeyboardLanguagePair(SupportedLanguage.FRENCH, SupportedLanguage.ENGLISH)
    private val neverLearned: (String) -> Boolean = { false }

    /** iOS `ContextualContractionTests.test_its_beforeAWordNoPossessiveTakes_isItIs` (#995). */
    @Test
    fun `its before a word no possessive takes is it's`() {
        assertEquals("it's", ContractionAcrossSpace.contraction(SupportedLanguage.ENGLISH, "its", "raining"))
        assertEquals("it's", ContractionAcrossSpace.contraction(SupportedLanguage.ENGLISH, "its", "a"))
        assertEquals("It's", ContractionAcrossSpace.contraction(SupportedLanguage.ENGLISH, "Its", "Not"))
    }

    /** iOS `ContextualContractionTests.test_its_beforeANounOrAdjective_staysPossessive`. */
    @Test
    fun `its before a noun or adjective stays possessive`() {
        for (next in listOf("tail", "own", "new", "true", "collar", "employees", "best")) {
            assertNull(next, ContractionAcrossSpace.contraction(SupportedLanguage.ENGLISH, "its", next))
        }
        assertNull(ContractionAcrossSpace.contraction(SupportedLanguage.ENGLISH, "ill", "a"))
        assertNull(ContractionAcrossSpace.contraction(SupportedLanguage.FRENCH, "its", "a"))
    }

    /** iOS `BilingualAutocorrectSwitchTests.testOnWithEnglishPartnerItsRainingBecomesItsContraction` (#1020). */
    @Test
    fun `on a French and English pair its raining becomes it's raining`() {
        assertEquals("it's raining", frenchFirst.contractionAcrossSpace("its", "raining", neverLearned))
        assertEquals("It's a", frenchFirst.contractionAcrossSpace("Its", "a", neverLearned))
        // The possessive stays, and a learned word is never rewritten (iOS ADR 0004).
        assertNull(frenchFirst.contractionAcrossSpace("its", "tail", neverLearned))
        assertNull(frenchFirst.contractionAcrossSpace("its", "raining") { it == "its" })
        // Either language of the pair has the rule: the English keyboard too.
        assertEquals(
            "it's raining",
            KeyboardLanguagePair(SupportedLanguage.ENGLISH, SupportedLanguage.FRENCH)
                .contractionAcrossSpace("its", "raining", neverLearned),
        )
    }
}
