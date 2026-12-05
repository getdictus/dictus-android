package dev.pivisolutions.dictus.ime.spatial

import dev.pivisolutions.dictus.ime.input.AutoCapMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Swipe typing's text rules (#432), the cases of iOS `SwipeTypingTextTests` (getdictus/dictus-ios
 * develop 48acfa2c, DictusCore/Tests/DictusCoreTests/SwipeTypingTextTests.swift, #948) that the
 * first part ports. Keys 40 px across and 54 px down, as iOS's test pitch.
 */
class SwipeTypingTextTest {
    private val pitchX = 40.0
    private val pitchY = 54.0
    private val start = KeyPoint(100.0, 50.0)

    private fun isSwipe(x: Double, y: Double, px: Double = pitchX, py: Double = pitchY) =
        SwipeTypingText.isSwipe(start, KeyPoint(x, y), px, py)

    @Test
    fun `a touch becomes a swipe past the next key`() {
        assertFalse("a slide to the next key's centre stays a slide", isSwipe(140.0, 50.0))
        assertFalse("a slide to the key just below stays a slide", isSwipe(100.0, 104.0))
        assertFalse("the staggered row's diagonal neighbour stays a slide", isSwipe(120.0, 104.0))
        assertTrue(isSwipe(149.0, 50.0))
        assertTrue(isSwipe(100.0, 116.0))
        assertFalse("no geometry, no swipe", isSwipe(900.0, 50.0, 0.0, 0.0))
    }

    @Test
    fun `a tap that slid stays near its start`() {
        assertTrue(SwipeTypingText.staysNearStart(listOf(start, KeyPoint(150.0, 50.0), KeyPoint(102.0, 52.0)), pitchX, pitchY))
        assertTrue(
            "measured in rows down, not key widths",
            SwipeTypingText.staysNearStart(listOf(start, KeyPoint(100.0, 130.0), start), pitchX, pitchY),
        )
        assertFalse(SwipeTypingText.staysNearStart(listOf(start, KeyPoint(170.0, 50.0), start), pitchX, pitchY))
        assertFalse(SwipeTypingText.staysNearStart(emptyList(), pitchX, pitchY))
    }

    @Test
    fun `a word can start and end on the same key`() {
        assertTrue(SwipeTypingText.startsAndEndsWith("pop", "p"))
        assertTrue("an accent sits on its base letter's key", SwipeTypingText.startsAndEndsWith("Été", "e"))
        assertTrue("ß is swiped through s", SwipeTypingText.startsAndEndsWith("saß", "s"))
        assertFalse(SwipeTypingText.startsAndEndsWith("as", "a"))
        assertFalse("one letter is a tap", SwipeTypingText.startsAndEndsWith("a", "a"))
    }

    @Test
    fun `a swiped word gets a space after a word`() {
        assertTrue(SwipeTypingText.needsSpace("hello"))
        assertTrue(SwipeTypingText.needsSpace("Hi."))
        assertTrue(SwipeTypingText.needsSpace("là,"))
    }

    @Test
    fun `no space at the start or after a space or opening punctuation`() {
        for (before in listOf(null, "", "hello ", "line\n", "(", "« ", "«", "¿", "@", "#", "/", "￼")) {
            assertFalse(before.toString(), SwipeTypingText.needsSpace(before))
        }
    }

    @Test
    fun `a straight quote opens after nothing or a space`() {
        assertFalse(SwipeTypingText.needsSpace("\""))
        assertFalse(SwipeTypingText.needsSpace("he said \""))
        assertTrue("a closing quote", SwipeTypingText.needsSpace("\"quoted\""))
        assertTrue("an apostrophe after a letter", SwipeTypingText.needsSpace("l'"))
    }

    @Test
    fun `the word before the swipe`() {
        assertEquals("want", SwipeTypingText.previousWord("I want "))
        assertEquals("the swipe adds the space", "want", SwipeTypingText.previousWord("I want"))
        assertEquals("suis", SwipeTypingText.previousWord("Je suis   "))
        assertEquals("aujourd'hui", SwipeTypingText.previousWord("aujourd’hui "))
        assertNull("a new sentence", SwipeTypingText.previousWord("Done. "))
        assertNull(SwipeTypingText.previousWord("line\n"))
        assertNull(SwipeTypingText.previousWord(""))
        assertNull(SwipeTypingText.previousWord(null))
    }

    @Test
    fun `shift capitalises the word`() {
        assertTrue(SwipeTypingText.startsWithCapital(true, "and", true, AutoCapMode.NONE))
    }

    /** "Hi." then a swipe: the swipe's own space ends the sentence, so the word takes the capital the keyboard gives after "Hi. ". */
    @Test
    fun `the swipe's own space can end a sentence`() {
        assertTrue(SwipeTypingText.startsWithCapital(false, "Hi.", true, AutoCapMode.SENTENCES))
        assertTrue(SwipeTypingText.startsWithCapital(false, "Quoi ?", true, AutoCapMode.SENTENCES))
        assertFalse(SwipeTypingText.startsWithCapital(false, "Hi,", true, AutoCapMode.SENTENCES))
        assertFalse(SwipeTypingText.startsWithCapital(false, "hello", true, AutoCapMode.SENTENCES))
        assertFalse(SwipeTypingText.startsWithCapital(false, "Hi.", false, AutoCapMode.SENTENCES))
        assertFalse(SwipeTypingText.startsWithCapital(false, "Hi.", true, AutoCapMode.NONE))
        assertTrue(SwipeTypingText.startsWithCapital(false, "New", true, AutoCapMode.WORDS))
    }

    @Test
    fun casing() {
        assertEquals("Bonjour", SwipeTypingText.cased("bonjour", capital = true, capsLock = false))
        assertEquals("Été", SwipeTypingText.cased("été", capital = true, capsLock = false))
        assertEquals("bonjour", SwipeTypingText.cased("bonjour", capital = false, capsLock = false))
        assertEquals("the word's own capital stays", "I'm", SwipeTypingText.cased("I'm", capital = false, capsLock = false))
        assertEquals("DÉJÀ", SwipeTypingText.cased("déjà", capital = false, capsLock = true))
    }

    @Test
    fun `punctuation goes against the swiped word and everything else starts the next`() {
        for (mark in listOf(",", ".", "!", "?", ";", ":", ")", "'", "’", "-", "/")) {
            assertFalse(mark, SwipeTypingText.startsNextWord(mark))
        }
        for (typed in listOf("w", "W", "1", "(", "\"", "@", "é")) {
            assertTrue(typed, SwipeTypingText.startsNextWord(typed))
        }
        assertFalse(SwipeTypingText.startsNextWord(" "))
        assertFalse(SwipeTypingText.startsNextWord(""))
    }

    @Test
    fun `the likeliest other reading takes the centre slot`() {
        assertEquals(listOf("three", "two", "four"), SwipeTypingText.barOrder(listOf("two", "three", "four", "five")))
        assertEquals(listOf("three", "two"), SwipeTypingText.barOrder(listOf("two", "three")))
        assertEquals(listOf("two"), SwipeTypingText.barOrder(listOf("two")))
        assertEquals(emptyList<String>(), SwipeTypingText.barOrder(emptyList()))
    }

    @Test
    fun `readings are offered once`() {
        assertEquals(listOf("its", "it's", "is"), SwipeTypingText.unique(listOf("its", "it's", "Its", "is")))
    }
}
