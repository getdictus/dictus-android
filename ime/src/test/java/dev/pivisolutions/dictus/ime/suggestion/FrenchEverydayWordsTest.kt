package dev.pivisolutions.dictus.ime.suggestion

import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** #435, port of iOS `FrenchEverydayWordsTests` (getdictus/dictus-ios#1118). */
class FrenchEverydayWordsTest {
    private val french = SupportedLanguage.FRENCH

    @Test
    fun `the list is iOS's 31 words`() {
        assertEquals(31, FrenchEverydayWords.slang.size)
        assertTrue(FrenchEverydayWords.slang.all { it == it.lowercase() })
    }

    @Test
    fun `kiffe and its forms are kept, capitalised and after an elision too`() {
        listOf("kiffe", "kiffer", "kiffé", "Kiffe", "KIFFES", "j'kiffe", "j’kiffe", "chelou", "wesh", "fringues")
            .forEach { assertTrue(it, FrenchEverydayWords.keeps(it, french, switchOn = true)) }
    }

    @Test
    fun `a decomposed accent reads as its precomposed form`() {
        // `kiffé`, `kiffée`, `galèrent` typed as a letter followed by a combining accent.
        listOf("kiffe\u0301", "KIFFE\u0301E", "gale\u0300rent", "j'kiffe\u0301")
            .forEach { assertTrue(it, FrenchEverydayWords.keeps(it, french, switchOn = true)) }
        // Letters are counted after NFC: `vélo` has 4, under the minimum, though 5 code points here.
        assertTrue(FrenchEverydayWords.allowsReplacement("ve\u0301lo", 1.9, french, switchOn = true))
    }

    @Test
    fun `a typo of a slang word and a word outside the list are not kept`() {
        listOf("kiffw", "chelo", "livre", "mec", "pote").forEach {
            assertFalse(it, FrenchEverydayWords.keeps(it, french, switchOn = true))
        }
    }

    @Test
    fun `nothing is kept with the switch off or on another keyboard`() {
        assertFalse(FrenchEverydayWords.keeps("kiffe", french, switchOn = false))
        listOf(SupportedLanguage.ENGLISH, SupportedLanguage.SPANISH, SupportedLanguage.GERMAN, null).forEach {
            assertFalse("$it", FrenchEverydayWords.keeps("kiffe", it, switchOn = true))
        }
    }

    @Test
    fun `a correction costing 1_2 or more of a word of 5 letters or more is refused`() {
        assertFalse(FrenchEverydayWords.allowsReplacement("kiffw", 1.26, french, switchOn = true))
        assertFalse(FrenchEverydayWords.allowsReplacement("kiffw", 1.2, french, switchOn = true))
        assertTrue(FrenchEverydayWords.allowsReplacement("kiffw", 1.19, french, switchOn = true))
        assertTrue(FrenchEverydayWords.allowsReplacement("tzble", 0.40, french, switchOn = true))
    }

    @Test
    fun `a word under 5 letters is left to the trie, its elision not counted`() {
        assertTrue(FrenchEverydayWords.allowsReplacement("teug", 1.9, french, switchOn = true))
        assertTrue(FrenchEverydayWords.allowsReplacement("l'ami", 1.9, french, switchOn = true))
        assertFalse(FrenchEverydayWords.allowsReplacement("l'amiex", 1.9, french, switchOn = true))
    }

    @Test
    fun `every correction is allowed with the switch off or on another keyboard`() {
        assertTrue(FrenchEverydayWords.allowsReplacement("kiffw", 1.9, french, switchOn = false))
        assertTrue(FrenchEverydayWords.allowsReplacement("tommorow", 1.94, SupportedLanguage.ENGLISH, switchOn = true))
    }

    @Test
    fun `a refused replacement becomes a suggestion and the ranking is kept`() {
        val candidates = listOf(CorrectionCandidate("livre", 1.26, 50_000), CorrectionCandidate("kif", 1.5, 10_000))
        val decision = CorrectionRanking.Decision("livre", listOf("livre", "kif"))

        val refused = FrenchEverydayWords.applied(decision, candidates, "kiffw", french, switchOn = true)
        assertNull(refused.replacement)
        assertEquals(listOf("livre", "kif"), refused.ranked)
        assertEquals(CorrectionProposal.Suggest(listOf("livre", "kif")), refused.proposal)

        assertSame(decision, FrenchEverydayWords.applied(decision, candidates, "kiffw", french, switchOn = false))
    }
}
