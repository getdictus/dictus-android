package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.suggestion.CorrectionProposal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun decide(word: String, before: String, fix: String, active: StubEvidence, other: StubEvidence) =
    BilingualCheck.decide(
        word, before, active, other,
        own = { CorrectionProposal.Autocorrect(fix, emptyList()) },
        theirs = { null },
    )

private val BilingualCheck.Decision.written: String?
    get() = (proposal as? CorrectionProposal.Autocorrect)?.correction

/** iOS `BilingualCheckSplitTests` (dictus-ios #1086): the active language never splits a word the other has. */
class BilingualCheckSplitTest {

    private val french = ShippedDictionaries.french.with(
        "franchement" to -6.79, "probablement" to -6.19, "magnifique" to -6.16, "sinon" to -5.33,
    )
    private val english = ShippedDictionaries.english.with(
        "its" to -3.78, "raining" to -9.72, "cement" to -8.37, "basement" to -8.20, "unique" to -5.90,
        "notebook" to -8.0, "rainbow" to -8.5, "tonight" to -6.5, "lot" to -5.38, "alot" to -8.27,
    )

    /** The issue's sentence: after `its raining`, English wrote `fra cement`. */
    @Test
    fun `a French word after English words is not split`() {
        val decision = decide("franchement", "its raining ", "fra cement", english, french)
        assertNull(decision.proposal)
        assertEquals(BilingualCheck.Rule.KEPT_UNSPLIT, decision.rule)
    }

    @Test
    fun `other French words after English words are not split`() {
        for ((word, before, split) in listOf(
            Triple("probablement", "the meeting was ", "pro basement"),
            Triple("magnifique", "the view was ", "mag unique"),
            Triple("sinon", "we can go now ", "si on"),
        )) {
            val decision = decide(word, before, split, english, french)
            assertNull(word, decision.proposal)
            assertEquals(word, BilingualCheck.Rule.KEPT_UNSPLIT, decision.rule)
        }
    }

    /** The other way: French split English words after French ones. */
    @Test
    fun `an English word after French words is not split`() {
        for ((word, before, split) in listOf(
            Triple("notebook", "j'ai perdu mon ", "note moi"),
            Triple("rainbow", "on regarde le ", "rai nos"),
            Triple("tonight", "je sors ", "to light"),
        )) {
            val decision = decide(word, before, split, french, english)
            assertNull(word, decision.proposal)
            assertEquals(word, BilingualCheck.Rule.KEPT_UNSPLIT, decision.rule)
        }
    }

    /** A real missed space stays fixed: French does not have `alot`. */
    @Test
    fun `a missed space neither language has is still split`() {
        val decision = decide("alot", "thanks ", "a lot", english, french)
        assertEquals("a lot", decision.written)
        assertEquals(BilingualCheck.Rule.ACTIVE, decision.rule)
    }

    /** A one-word fix of a word the other language has still goes through the frequency rules. */
    @Test
    fun `a one-word fix is left to the frequency rules`() {
        assertEquals("faut", decide("fait", "", "faut", ShippedDictionaries.french, ShippedDictionaries.english).written)
    }

    /** An elision is no split: English has `cest`, and French's `c'est` still stands. */
    @Test
    fun `an elision is no split`() {
        val english = ShippedDictionaries.english.with("cest" to -8.52)
        assertEquals("c'est", decide("cest", "", "c'est", ShippedDictionaries.french, english).written)
    }
}

/**
 * iOS `BilingualCheckSentenceStartTests` (dictus-ios #1116): at a sentence's start, a word of one
 * language of the pair is never replaced by the other language's commoner word.
 */
class BilingualCheckSentenceStartTest {

    private val french = ShippedDictionaries.french.with(
        "ils" to -2.28, "lettre" to -5.51, "monde" to -3.61, "autrement" to -6.44, "doucement" to -5.58,
        "document" to -8.14, "samedi" to -6.56, "sales" to -7.00, "téléphone" to -6.0, "il" to -1.5,
    ).without("telephone")
    private val english = ShippedDictionaries.english.with(
        "its" to -3.78, "ils" to -9.75, "letter" to -5.84, "monday" to -5.67, "monde" to -9.51,
        "agreement" to -5.34, "document" to -5.46, "sales" to -4.89, "same" to -4.59, "telephone" to -8.0,
        "ul" to -11.0,
    )

    /** The issue's title: French wrote `Ils` for `Its` starting a sentence. */
    @Test
    fun `English words starting a sentence stay with French active`() {
        for ((word, fix) in listOf("Its" to "Ils", "Letter" to "Lettre", "Monday" to "Monde")) {
            for (before in listOf("", "Bonjour. ", "Ok !\n")) {
                val decision = decide(word, before, fix, french, english)
                assertNull("$word after \"$before\"", decision.proposal)
                assertEquals(word, BilingualCheck.Rule.KEPT_AT_SENTENCE_START, decision.rule)
            }
        }
    }

    @Test
    fun `French words starting a sentence stay with English active`() {
        for ((word, fix) in listOf(
            "Autrement" to "Agreement", "Doucement" to "Document", "Samedi" to "Sales", "Samedi" to "Same",
        )) {
            val decision = decide(word, "", fix, english, french)
            assertNull(word, decision.proposal)
            assertEquals(word, BilingualCheck.Rule.KEPT_AT_SENTENCE_START, decision.rule)
        }
    }

    /** Inside a French sentence, the frequencies still decide, as before iOS #1077. */
    @Test
    fun `inside a sentence the frequencies still decide`() {
        val decision = decide("its", "je pense que ", "ils", french, english)
        assertEquals("ils", decision.written)
        assertEquals(BilingualCheck.Rule.ACTIVE, decision.rule)
    }

    /** Accents put back are no other word: `Telephone` starting a sentence is `Téléphone`. */
    @Test
    fun `accents are still put back at a sentence start`() {
        assertEquals("Téléphone", decide("Telephone", "", "Téléphone", french, english).written)
    }

    /** A two-letter word of the other dictionary is mostly a slip: `Ul` still becomes `Il`. */
    @Test
    fun `two-letter slips are still fixed at a sentence start`() {
        assertEquals("Il", decide("Ul", "", "Il", french, english).written)
    }

    /** `Cest` starting a sentence is `C'est`, and English's `Dont` is `Don't`, though the other language has the bare spelling. */
    @Test
    fun `an apostrophe put back is still written at a sentence start`() {
        assertEquals("C'est", decide("Cest", "", "C'est", french, english.with("cest" to -8.52)).written)
        assertEquals("Don't", decide("Dont", "", "Don't", english, french.with("dont" to -4.0)).written)
    }

    @Test
    fun `starts sentence`() {
        assertTrue(LanguageLean.startsSentence("Its", ""))
        assertTrue(LanguageLean.startsSentence("Its", "Its"))
        assertTrue(LanguageLean.startsSentence("its", "Fini. "))
        assertTrue(LanguageLean.startsSentence("its", "Fini.\n- "))
        assertFalse(LanguageLean.startsSentence("its", "je pense its"))
        assertFalse(LanguageLean.startsSentence("its", "a "))
    }
}
