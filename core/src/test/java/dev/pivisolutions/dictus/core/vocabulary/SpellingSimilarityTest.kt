package dev.pivisolutions.dictus.core.vocabulary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS `SpellingSimilarityTests` for what #211 ports (no step 2 `spanScore`). */
class SpellingSimilarityTest {

    private fun pairs(candidate: String, learned: String) =
        assertNotNull("`$candidate` should pair with `$learned`", SpellingSimilarity.pairScore(candidate, learned))

    private fun doesNotPair(candidate: String, learned: String) =
        assertNull("`$candidate` must not pair with `$learned`", SpellingSimilarity.pairScore(candidate, learned))

    @Test
    fun airmesIsHermes() {
        assertTrue(SpellingSimilarity.editDistance("airmes", "hermes", 3) > 1)
        assertEquals(SpellingSimilarity.phoneticKey("hermes"), SpellingSimilarity.phoneticKey("airmes"))
        pairs("airmes", "hermes")
        pairs("Airmès", "hermes")
    }

    @Test
    fun frenchAndEnglishSpellingsOfOneSoundPair() {
        pairs("parakit", "parakeet")
        pairs("clode", "claude")
        pairs("kubernetes", "cubernetes")
        pairs("fizer", "phiser")
        pairs("hermès", "hermes")
    }

    @Test
    fun aDroppedOrDoubledLetterInALongWordPairs() {
        pairs("whisperkitt", "whisperkit")
        pairs("testfligt", "testflight")
        pairs("dictuss", "dictus")
    }

    @Test
    fun unrelatedWordsDoNotPair() {
        doesNotPair("maison", "dictus")
        doesNotPair("parole", "parakeet")
        doesNotPair("hermine", "hermes")
        doesNotPair("trello", "hermes")
    }

    @Test
    fun ordinaryWordsThatOneEditApartDoNotPairThroughTheLooserBand() {
        doesNotPair("pomme", "homard")
        doesNotPair("maison", "moisir")
        doesNotPair("dictee", "dictus")
    }

    @Test
    fun shortWordsNeverPair() {
        doesNotPair("le", "les")
        doesNotPair("ai", "hi")
    }

    @Test
    fun aWordHeardAsTwoWordsMatchesBySkeletonOrSound() {
        assertTrue(SpellingSimilarity.spanMatches("whisper kit", "whisperkit"))
        assertTrue(SpellingSimilarity.spanMatches("her mes", "hermes"))
        assertTrue(SpellingSimilarity.spanMatches("air mes", "hermes"))
        assertTrue(SpellingSimilarity.spanMatches("chat gpt", "chatgpt"))
    }

    @Test
    fun ordinarySpansDoNotMatchByMereCloseness() {
        assertFalse(SpellingSimilarity.spanMatches("dit tus", "dictus"))
        assertFalse(SpellingSimilarity.spanMatches("le mot", "lemon"))
        assertFalse("too short to stand for a word on its own", SpellingSimilarity.spanMatches("de la", "dela"))
    }

    @Test
    fun thePhoneticKeyFoldsSilentLettersAndDoubles() {
        assertEquals("ermes", SpellingSimilarity.phoneticKey("Hermès"))
        assertEquals(SpellingSimilarity.phoneticKey("klod"), SpellingSimilarity.phoneticKey("claude"))
        assertEquals(SpellingSimilarity.phoneticKey("parakit"), SpellingSimilarity.phoneticKey("parakeet"))
    }

    @Test
    fun allowedEditsGrowWithLength() {
        assertEquals(1, SpellingSimilarity.allowedEdits("dictus", "dictuss"))
        assertEquals(2, SpellingSimilarity.allowedEdits("testflight", "testfligt"))
        assertEquals(3, SpellingSimilarity.allowedEdits("kubernetesctl", "cubernetesctl"))
    }
}
