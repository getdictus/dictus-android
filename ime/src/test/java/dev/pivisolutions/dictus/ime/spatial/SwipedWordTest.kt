package dev.pivisolutions.dictus.ime.spatial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import dev.pivisolutions.dictus.ime.language.englishLanguageProfile
import org.junit.Test

/**
 * The swiped word's record (#432), the "swiped word" cases of iOS `SwipeTypingTextTests`
 * (getdictus/dictus-ios develop 48acfa2c, DictusCore/Tests/DictusCoreTests/SwipeTypingTextTests.swift:130-163, #948).
 */
class SwipedWordTest {
    @Test
    fun `delete takes back the word and the space it added`() {
        val swiped = SwipedWord("world", addedSpace = true, alternatives = listOf("word", "would"))
        assertEquals(" world", swiped.inserted)
        assertEquals(6, swiped.deletionCount("hello world"))
        assertEquals(7, SwipedWord("Bonjour", addedSpace = false, alternatives = emptyList()).deletionCount("Bonjour"))
    }

    @Test
    fun `a stale record deletes nothing whole`() {
        val swiped = SwipedWord("world", addedSpace = true, alternatives = emptyList())
        assertNull("something was typed since", swiped.deletionCount("hello world!"))
        assertNull("the space it added is gone", swiped.deletionCount("helloworld"))
        assertNull(swiped.deletionCount(null))
    }

    @Test
    fun `another reading takes the word's place`() {
        val swiped = SwipedWord("two", addedSpace = true, alternatives = listOf("yep", "tip", "typo", "toe"))
        assertEquals("three at most", listOf("yep", "tip", "typo"), swiped.alternatives)
        val replaced = requireNotNull(swiped.replacing("yep", "ok two"))
        assertEquals("the word only: the space stays", 3, replaced.deleteCount)
        assertEquals("yep", replaced.insert)
        assertEquals("yep", replaced.record.word)
        assertEquals(" yep", replaced.record.inserted)
        assertEquals("the word it replaced is offered back", listOf("two", "tip", "typo"), replaced.record.alternatives)
        assertEquals(4, replaced.record.deletionCount("ok yep"))
        assertNull("the word is no longer there", swiped.replacing("yep", "ok tw"))
        assertNull("the space the swipe added is gone", swiped.replacing("yep", "oktwo"))
        assertNull("the same word changes nothing", swiped.replacing("two", "ok two"))
    }

    @Test
    fun `the record never offers its own word`() {
        assertEquals(listOf("they"), SwipedWord("the", addedSpace = false, alternatives = listOf("the", "they")).alternatives)
    }

    /** iOS `testTheSwipeContractionsAddTheCommonOnesAutocorrectLeavesAlone` (SwipeTypingTextTests.swift:167-176). */
    @Test
    fun `the swipe contractions add the common ones autocorrect leaves alone`() {
        val words = SwipeExtraWords.englishContractions
        for (word in listOf("won't", "let's", "we'll", "I'll", "it's", "don't", "I'm")) assertTrue(word, word in words)
        assertFalse("written as you'd see it", "i'm" in words)
        assertEquals(words.size, words.toSet().size)
        // Autocorrect's own map is not touched: "wont" is still not an override.
        assertNull(englishLanguageProfile.overrides["wont"])
    }
}
