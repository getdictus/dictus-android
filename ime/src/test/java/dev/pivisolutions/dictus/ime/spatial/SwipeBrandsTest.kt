package dev.pivisolutions.dictus.ime.spatial

import dev.pivisolutions.dictus.ime.suggestion.CuratedNames
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Swipe typing reads well-known brand names in their casing (#432), the cases of iOS
 * `SwipeBrandsTests` (getdictus/dictus-ios develop 48acfa2c,
 * DictusCore/Tests/DictusCoreTests/SwipeBrandsTests.swift, #1090).
 */
class SwipeBrandsTest {
    private fun model(language: String) = TypingModel.file(File("src/main/assets/spatial/$language.hextm"), language)

    /** iOS `testEachLanguageShipsTheListRuleV3Kept`. */
    @Test
    fun `each language ships the list rule v3 kept`() {
        assertEquals(74, SwipeBrands.names("fr").size)
        assertEquals(61, SwipeBrands.names("en").size)
        assertEquals(77, SwipeBrands.names("es").size)
        assertEquals(65, SwipeBrands.names("de").size)
        assertEquals("a language with no list reads no brand", emptyList<String>(), SwipeBrands.names("it"))
    }

    /** iOS `testTheAskedNamesAreInAndTheDroppedOnesOut`. */
    @Test
    fun `the asked names are in and the dropped ones out`() {
        val french = SwipeBrands.names("fr")
        for (name in listOf("Apple", "Google", "Samsung", "Microsoft", "Amazon")) assertTrue(name, name in french)
        assertFalse("rule v3: Android takes « androïde »'s swipes in French", "Android" in french)
        assertFalse("and « androide »'s in Spanish", "Android" in SwipeBrands.names("es"))
        for (name in listOf("Ford", "Intel", "PayPal", "Barbie", "Reuters", "Kia")) assertFalse(name, name in french)
        assertFalse("Nike" in SwipeBrands.names("de"))
        assertFalse("Sony" in SwipeBrands.names("en"))
        assertTrue("Samsung" in SwipeBrands.names("en"))
    }

    /** iOS `testEveryNameIsAWordTheModelLacks`: the list adds words, it never re-ranks one. */
    @Test
    fun `every name is a word the model lacks`() {
        val curated = CuratedNames.recased.mapTo(HashSet()) { it.lowercase() }
        for (language in listOf("fr", "en", "es", "de")) {
            val model = model(language)
            val names = SwipeBrands.names(language)
            assertEquals("$language: once each", names.size, names.mapTo(HashSet()) { it.lowercase() }.size)
            val extra = SwipeDecoder.ExtraWords()
            SwipeOwnWords.add(names, extra, model)
            assertEquals("$language: every name is read, in its casing", names, extra.texts)
            for (name in names) {
                assertTrue("$language: the model has $name", model.index(name.lowercase()) < 0)
                assertFalse("$language: $name is a curated name", name.lowercase() in curated)
                assertNotEquals("$language: $name has a capital", name.lowercase(), name)
            }
        }
    }

    /** iOS `testABrandGoesInInItsCasingUnlessTheUserHasTheWord`. */
    @Test
    fun `a brand goes in in its casing unless the user has the word`() {
        val words = SwipeOwnWords.words(emptyMap(), emptyList(), listOf("Apple", "GitHub"))
        assertTrue(words.contains("Apple"))
        assertTrue(words.contains("GitHub"))
        assertFalse(words.contains("apple"))
        val learned = SwipeOwnWords.words(mapOf("apple" to 2), listOf("github"), listOf("Apple", "GitHub"))
        assertTrue("the user's own word, written as the user types it", learned.contains("apple"))
        assertTrue(learned.contains("github"))
        assertFalse(learned.contains("Apple"))
        assertFalse(learned.contains("GitHub"))
        assertEquals(learned.sorted(), learned)
    }

    /** iOS `testAModelWordInCapitalsIsNotReadTwice`: « Google » stays out in English. */
    @Test
    fun `a model word in capitals is not read twice`() {
        val model = model("en")
        assertTrue(model.index("google") >= 0)
        val extra = SwipeDecoder.ExtraWords()
        SwipeOwnWords.add(listOf("Google", "Zofiak"), extra, model)
        assertEquals(listOf("Zofiak"), extra.texts)
    }

    /** What a swipe through [word]'s keys types mid-sentence after [previous], for a user with no own word but the brands. */
    private fun swiped(word: String, previous: String, language: String): List<String> {
        val model = model(language)
        val decoder = SwipeDecoder(model).apply {
            extraWords = SwipeDecoder.ExtraWords().apply {
                SwipeOwnWords.add(SwipeOwnWords.words(emptyMap(), emptyList(), SwipeBrands.names(language)), this, model)
            }
        }
        val keys = SwipeKeys.letterPage(language)
        return decoder.decode(SwipeDecoderTest.through(word, keys), null, keys, previous, limit = 4).map { reading ->
            SwipeTypingText.cased(SwipeOwnWords.written(reading.text, { null }, { null }), capital = false, capsLock = false)
        }
    }

    /** iOS `testAppleGoogleAndSamsungSwipeWithTheirCapitalInFrench`. */
    @Test
    fun `Apple, Google and Samsung swipe with their capital in French`() {
        assertEquals("Apple", swiped("apple", "chez", "fr").first())
        assertEquals("Google", swiped("google", "sur", "fr").first())
        assertEquals("Samsung", swiped("samsung", "un", "fr").first())
    }

    /** iOS `testAModelWordSwipesAsBefore`: English's « apple » stays a fruit. */
    @Test
    fun `a model word swipes as before`() {
        assertEquals("apple", swiped("apple", "an", "en").first())
        assertEquals("Samsung", swiped("samsung", "a", "en").first())
    }

    /** iOS `testADictionaryWordKeepsItsSwipe`. */
    @Test
    fun `a dictionary word keeps its swipe`() {
        assertEquals("androïde", swiped("androïde", "un", "fr").first())
        assertEquals("général", swiped("général", "le", "fr").first())
    }
}
