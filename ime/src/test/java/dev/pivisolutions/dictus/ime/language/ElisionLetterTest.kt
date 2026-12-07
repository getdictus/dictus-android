package dev.pivisolutions.dictus.ime.language

import dev.pivisolutions.dictus.trie.KeyboardProximity
import dev.pivisolutions.dictus.trie.TrieKeyboardLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of dictus-ios `ElisionLetterTests` and the #1108 `ProperNounGuardTests` cases (#436). */
class ElisionLetterTest {
    private val rule = requireNotNull(ElisionLetter.of(frenchLanguageProfile.elisionOnset))
    private val azerty = KeyboardProximity.costTable(TrieKeyboardLayout.AZERTY)::cost
    private val qwerty = KeyboardProximity.costTable(TrieKeyboardLayout.QWERTY)::cost

    @Test
    fun `the one-letter elisions are tried most frequent first`() {
        assertEquals(listOf('l', 'd', 'n', 's', 't', 'j', 'c', 'm'), rule.letters)
        assertNull(ElisionLetter.of(englishLanguageProfile.elisionOnset))
    }

    @Test
    fun `a doubled elision keeps the word from its last prefix`() {
        assertEquals("c'est", rule.withoutDoubleElision("c'c'est"))
        assertEquals("c'etait", rule.withoutDoubleElision("c'c'etait"))
        assertEquals("c'est", rule.withoutDoubleElision("C'c'est"))
        assertEquals("l’homme", rule.withoutDoubleElision("l’l’homme"))
        assertEquals("qu'il", rule.withoutDoubleElision("j'qu'il"))
    }

    @Test
    fun `one elision, a word with apostrophes, or nothing after the last one is not doubled`() {
        listOf("c'est", "aujourd'hui", "presqu'île", "jusqu'à", "rock'n'roll", "c'c'", "cest", "k'c'est")
            .forEach { assertNull(it, rule.withoutDoubleElision(it)) }
    }

    @Test
    fun `the letter before the apostrophe is read as the elisions next to it on AZERTY`() {
        assertEquals(ElisionLetter.Misplaced("experiéce", listOf('l', 'j')), rule.misplaced("k'experiéce", azerty))
        assertEquals(listOf('d', 't', 'c'), rule.misplaced("f'accord", azerty)?.letters)
        assertEquals(listOf('d', 's', 'c'), rule.misplaced("x'ai", azerty)?.letters)
        assertEquals("ai", rule.misplaced("K'ai", azerty)?.rest)
    }

    @Test
    fun `the neighbours follow the active layout`() {
        assertEquals(listOf('l', 'j', 'm'), rule.misplaced("k'ai", qwerty)?.letters)
        assertEquals(listOf('l', 'j'), rule.misplaced("k'ai", azerty)?.letters)
    }

    @Test
    fun `a valid elision, a longer prefix or a key with no elision nearby is not misplaced`() {
        listOf("l'eau", "qu'il", "j'ai", "aujourd'hui", "k'", "k'a'b", "ka", "1'ai").forEach {
            assertNull(it, rule.misplaced(it, azerty))
        }
        // A name, and spoken French's own elisions (host probe of #436).
        listOf("O'Neill", "O'Toole", "y'en", "Y'a", "p'tite").forEach { assertNull(it, rule.misplaced(it, azerty)) }
        // `a` touches only `z` and `q`, neither a one-letter elision.
        assertNull(rule.misplaced("a'ai", azerty))
    }

    @Test
    fun `j is never read right after je`() {
        assertFalse(rule.allows('j', "je"))
        assertFalse(rule.allows('j', "Je"))
        assertTrue(rule.allows('l', "je"))
        assertTrue(rule.allows('j', null))
        assertTrue(rule.allows('j', "et"))
    }

    @Test
    fun `readings rank by the previous word, then the prefix, then the elision frequency`() {
        fun reading(letter: Char, previous: Int, prefix: Int) =
            ElisionLetter.Reading(letter, "$letter'ai", previous, prefix)
        val l = reading('l', 0, 0)
        val j = reading('j', 0, 5)
        assertEquals(listOf(j, l), rule.ranked(listOf(l, j)))
        val lAfterJe = reading('l', 3, 0)
        assertEquals(listOf(lAfterJe, j), rule.ranked(listOf(j, lAfterJe)))
        val d = reading('d', 0, 0)
        assertEquals(listOf(l, d), rule.ranked(listOf(d, l)))
    }

    @Test
    fun `an all-caps acronym after an elision is recognised`() {
        listOf("L'IA", "l'ONU", "d'UX", "L’IA").forEach { assertTrue(it, ElisionLetter.isAcronymAfterElision(it)) }
    }

    @Test
    fun `mixed case, one letter, digits or no elision are not acronyms after an elision`() {
        listOf("L'ia", "l'Onu", "l'A", "l'O2", "'IA", "J'AI-", "PDF", "IA", "aujourd'hui").forEach {
            assertFalse(it, ElisionLetter.isAcronymAfterElision(it))
        }
    }
}
