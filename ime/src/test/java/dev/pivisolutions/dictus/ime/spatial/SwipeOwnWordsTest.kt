package dev.pivisolutions.dictus.ime.spatial

import dev.pivisolutions.dictus.ime.suggestion.TextReplacements
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Swipe typing reads the user's own words (#432), the cases of iOS `SwipeOwnWordsTests`
 * (getdictus/dictus-ios develop 48acfa2c, DictusCore/Tests/DictusCoreTests/SwipeOwnWordsTests.swift,
 * #1090) that hold without iOS's learned-word store, which Android does not have (no usage count,
 * no casing): the adoption rule and the writing of a learned word are tested on the pure functions.
 * iOS's contact « Zofiak » is a one-word text replacement here, Android's lexicon.
 */
class SwipeOwnWordsTest {
    private val fr = TypingModel.file(File("src/main/assets/spatial/fr.hextm"), "fr")

    private fun lexicon(vararg entries: Pair<String, String>) =
        SwipeLexicon(entries.map { (shortcut, phrase) -> TextReplacements.Entry(shortcut, phrase) })

    /** What a swipe through [word]'s keys types mid-sentence after [previous], as the keyboard reads and writes it. */
    private fun swiped(word: String, previous: String, lexicon: SwipeLexicon = SwipeLexicon.EMPTY): List<String> {
        val decoder = SwipeDecoder(fr)
        decoder.extraWords = SwipeDecoder.ExtraWords().apply {
            SwipeOwnWords.add(SwipeOwnWords.words(emptyMap(), lexicon.lowercasedWords), this, fr)
        }
        val keys = SwipeKeys.letterPage("fr")
        return decoder.decode(SwipeDecoderTest.through(word, keys), null, keys, previous, limit = 4).map { reading ->
            val written = SwipeOwnWords.written(
                reading.text,
                lexiconDecision = { lexicon.decision(it) { w -> fr.index(w.lowercase()) >= 0 } },
                learned = { null },
            )
            SwipeTypingText.cased(written, capital = false, capsLock = false)
        }
    }

    /** iOS `testAContactNameSwipesInItsCasing`: a word of the lexicon the model lacks swipes in its casing at its first use. */
    @Test
    fun `a lexicon word swipes in its casing`() {
        assertEquals("Zofiak", swiped("zofiak", "avec", lexicon("Zofiak" to "Zofiak")).first())
        assertFalse("without it, no such word", swiped("zofiak", "avec").any { it.lowercase() == "zofiak" })
    }

    /** iOS `testAnAppNameSwipesInItsCasing`. */
    @Test
    fun `an app name swipes in its casing`() {
        assertEquals("WhatsApp", swiped("whatsapp", "sur").first())
        assertEquals("Dictus", swiped("dictus", "avec").first())
    }

    /** iOS `testAWordWithInnerCapitalsKeepsThemAtTheStartOfASentence`, its casing half. */
    @Test
    fun `a word with inner capitals keeps them at the start of a sentence`() {
        assertEquals("WisprFlow", SwipeTypingText.cased("WisprFlow", capital = true, capsLock = false))
        assertEquals("iPhone", SwipeTypingText.cased("iPhone", capital = true, capsLock = false))
        assertEquals("Apple", SwipeTypingText.cased("Apple", capital = true, capsLock = false))
        assertEquals("Apple", SwipeTypingText.cased("apple", capital = true, capsLock = false))
        assertEquals("WISPRFLOW", SwipeTypingText.cased("WisprFlow", capital = false, capsLock = true))
    }

    /** iOS `testOnlyAdoptedLearnedWordsAreRead`. */
    @Test
    fun `only adopted learned words are read`() {
        val words = SwipeOwnWords.words(mapOf("bonjoru" to 1, "apple" to 2, "wisprflow" to 7, "x" to 9), listOf("zofiak"))
        assertFalse(words.contains("bonjoru"))
        assertTrue(words.contains("apple"))
        assertTrue(words.contains("wisprflow"))
        assertFalse("one letter is tapped, never swiped", words.contains("x"))
        assertTrue(words.contains("zofiak"))
        assertTrue("the curated names, as tap typing keeps them", words.contains("whatsapp"))
        assertEquals("sorted, so the keyboard can tell when they changed", words.sorted(), words)
        assertEquals("the one rule, tap typing's on iOS (#498)", 2, SwipeOwnWords.MINIMUM_USES)
    }

    /** iOS `testTheModelsOwnWordsAreNotReadTwice`. */
    @Test
    fun `the model's own words are not read twice`() {
        val extra = SwipeDecoder.ExtraWords()
        SwipeOwnWords.add(listOf("bonjour", "zofiak"), extra, fr)
        assertEquals("a model word keeps the model's own cost", listOf("zofiak"), extra.texts)
        assertEquals(listOf(SwipeDecoder.OWN_WORD_COST), extra.costs)
    }

    /** iOS `testWithNoOwnWordTheReadingsAreUnchanged`. */
    @Test
    fun `with no own word the readings are unchanged`() {
        val plain = SwipeDecoder(fr)
        val synced = SwipeDecoder(fr).apply {
            extraWords = SwipeDecoder.ExtraWords().apply { SwipeOwnWords.add(emptyList(), this, fr) }
        }
        val keys = SwipeKeys.letterPage("fr")
        for (word in listOf("bonjour", "merci", "maison", "pour")) {
            val path = SwipeDecoderTest.through(word, keys)
            assertEquals(word, plain.decode(path, null, keys, null, limit = 8), synced.decode(path, null, keys, null, limit = 8))
        }
    }

    /** iOS `testWritingFollowsTheLexiconThenTheAdoptedLearnedWord`. */
    @Test
    fun `writing follows the lexicon then the adopted learned word`() {
        val lexicon = lexicon("Pierre" to "Pierre", "qqc" to "quelque chose")
        fun written(reading: String, dictionary: Set<String> = emptySet(), learned: Map<String, SwipeOwnWords.Learned> = emptyMap()) =
            SwipeOwnWords.written(reading, { lexicon.decision(it) { w -> w in dictionary } }, { learned[it] })
        assertEquals("a lexicon word the dictionary lacks takes its casing", "Pierre", written("pierre"))
        assertEquals("« une pierre » stays, as when tapped", "pierre", written("pierre", dictionary = setOf("pierre")))
        assertEquals("a shortcut is not expanded by a swipe", "qqc", written("qqc"))
        assertEquals("iPhone", written("iphone"))
        assertEquals("Apple", written("apple", learned = mapOf("apple" to SwipeOwnWords.Learned(2, "Apple"))))
        assertEquals("a casing learned once is not a swipe's to apply", "apple", written("apple", learned = mapOf("apple" to SwipeOwnWords.Learned(1, "Apple"))))
        assertEquals("learned before casings were kept", "apple", written("apple", learned = mapOf("apple" to SwipeOwnWords.Learned(3, null))))
        assertEquals("already written", "I'm", written("I'm"))
    }
}
