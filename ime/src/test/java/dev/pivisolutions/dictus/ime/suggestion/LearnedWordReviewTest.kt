package dev.pivisolutions.dictus.ime.suggestion

import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * The order and the doubts of the « Mots appris » screen (#564), port of iOS
 * `LearnedWordReviewTests` (getdictus/dictus-ios develop 1577e239).
 *
 * Left out: the four tests on capitals past the first letter and on the count and written form of a
 * word, which Android does not store.
 */
class LearnedWordReviewTest {

    private val lexicon = LearnedWordReview.Lexicon(
        commonWords = mapOf(
            "marche" to 12_581, "manche" to 1_770, "mèche" to 1_148, "bonjour" to 41_413,
            "pourquoi" to 30_000, "maintenant" to 28_000, "aujourd'hui" to 9_000,
            "code" to 3_476, "ira" to 11_233, "trace" to 3_223, "trône" to 1_323,
        ),
        knownWords = listOf(
            "marche", "manche", "mèche", "bonjour", "pourquoi", "maintenant", "aujourd'hui",
            "code", "ira", "trace", "trône", "mdr", "notion", "théo",
        ),
    )

    private fun review(vararg learned: String) = LearnedWordReview.entries(learned.toList(), lexicon)

    private fun near(word: String) = review(word).single().nearWord

    // Doubtful

    @Test
    fun `a word one change from a common word is doubtful and shows the more common one`() {
        // marche and manche are both one change away.
        assertEquals(listOf(LearnedWordReview.Entry("maeche", "marche")), review("maeche"))
    }

    @Test
    fun `swapped neighbouring letters count as one change`() = assertEquals("pourquoi", near("pourquio"))

    @Test
    fun `an apostrophe in the common word is not a change`() = assertEquals("aujourd'hui", near("aujourdui"))

    @Test
    fun `the nearest common word is shown even when a farther one was meant`() = assertEquals("trace", near("troce"))

    @Test
    fun `two changes are allowed from eight letters and not below`() {
        assertEquals("maintenant", near("mintenat"))
        assertNull(near("boyjoux"))
    }

    // Not doubtful

    @Test
    fun `a word far from every common word is not doubtful`() {
        assertEquals(listOf(null, null), review("grokbot", "kubernetes").map { it.nearWord })
    }

    @Test
    fun `a word a dictionary knows is not doubtful`() {
        assertEquals(listOf(null, null), review("mdr", "notion").map { it.nearWord })
    }

    @Test
    fun `a short word is not doubtful`() = assertNull(near("jira"))

    @Test
    fun `without a lexicon nothing is doubtful`() {
        assertEquals(listOf(LearnedWordReview.Entry("maeche", null)), LearnedWordReview.entries(listOf("maeche"), null))
    }

    // Order

    @Test
    fun `doubtful words come first, then every word in alphabetical order`() {
        assertEquals(
            listOf("boujour", "maeche", "abricotier", "dictus", "elodie", "élodie", "zorglub"),
            review("zorglub", "élodie", "boujour", "maeche", "abricotier", "elodie", "dictus").map { it.word },
        )
    }

    @Test
    fun `the order does not depend on the set's order`() {
        val learned = (0 until 200).map { "mot$it" } + listOf("maeche", "boujour")
        val first = review(*learned.toTypedArray())
        repeat(5) { assertEquals(first, review(*learned.shuffled().toTypedArray())) }
    }

    @Test
    fun `no learned word gives an empty list`() = assertEquals(emptyList<LearnedWordReview.Entry>(), review())

    // The shipped dictionaries

    @Test
    fun `the slang the keyboard keeps is known though no dictionary lists it`() {
        val small = LearnedWordReview.Lexicon(mapOf("chelon" to 900), listOf("chelon"))
        assertEquals("chelon", small.nearestCommonWord("chelou"))
        assertNull(shipped(SupportedLanguage.FRENCH).nearestCommonWord("chelou"))
    }

    @Test
    fun `no lexicon when the keyboard language's dictionary cannot be read`() {
        assertNull(LearnedWordsLexicon.load(SupportedLanguage.FRENCH) { ByteArray(0) })
        // Another language missing only makes fewer words known.
        assertNotNull(
            LearnedWordsLexicon.load(SupportedLanguage.FRENCH) { name ->
                if (name.startsWith("fr")) asset(name) else throw IOException(name)
            },
        )
    }

    /** The table of iOS's PR #1291 on a French keyboard: the same answer for every word. */
    @Test
    fun `on the shipped French dictionary the doubts are iOS's`() {
        assertNear(
            SupportedLanguage.FRENCH,
            "maeche" to "marche", "troce" to "trace", "vraimant" to "vraiment", "pourquio" to "pourquoi",
            "boujour" to "bonjour", "mainetant" to "maintenant", "aujourdui" to "aujourd'hui",
            // Names, brands and slang flagged by mistake, on iOS too.
            "océane" to "océan", "rayan" to "rayon", "ilyes" to "îles", "soline" to "solide",
            "bouygues" to "bougies", "airtable" to "agréable", "zapier" to "papier",
            "ouesh" to "ouest",
            // iOS only when it was learned all lowercase; « XCode » is not flagged there.
            "xcode" to "code",
        )
    }

    /** Measured with iOS's lists and this rule (script in the PR): what differs is marked. */
    @Test
    fun `on the other shipped dictionaries`() {
        assertNear(
            SupportedLanguage.ENGLISH,
            "océane" to "ocean", "rayan" to "ryan", "airtable" to "portable", "xcode" to "code",
        )
        assertNear(
            SupportedLanguage.SPANISH,
            "océane" to "océano", "figma" to "firma",
            "troce" to "trece", // iOS: not doubtful
            "rayan" to "hayan", // iOS: vayan
            // iOS also has maëlle → muelle
        )
        assertNear(
            SupportedLanguage.GERMAN,
            "zapier" to "papier", "xcode" to "code", "figma" to "firma", "cringe" to "bringe",
            "maeche" to "manche", // iOS: mache
            // iOS also has rayan → ryan
        )
    }

    /** A thousand learned words. Prints the time; asserts only the result. */
    @Test
    fun `a thousand learned words against the shipped dictionary`() {
        val start = System.nanoTime()
        val lexicon = shipped(SupportedLanguage.FRENCH)
        val loaded = System.nanoTime()
        val entries = LearnedWordReview.entries((0 until 998).map { "grokword$it" } + listOf("maeche", "boujour"), lexicon)
        println("MEASURE lexicon=${(loaded - start) / 1_000_000} ms, 1000 words=${(System.nanoTime() - loaded) / 1_000_000} ms")

        assertEquals(1000, entries.size)
        assertEquals(listOf("boujour", "maeche"), entries.take(2).map { it.word })
    }

    /** Every word of the table that is not in [expected] must not be doubtful. */
    private fun assertNear(language: SupportedLanguage, vararg expected: Pair<String, String>) {
        val lexicon = shipped(language)
        val doubts = table.mapNotNull { word -> lexicon.nearestCommonWord(word)?.let { word to it } }
        assertEquals(expected.toMap(), doubts.toMap())
    }

    private val table = (
        "maeche troce vraimant pourquio boujour mainetant aujourdui océane rayan ilyes soline bouygues " +
            "airtable zapier ouesh xcode grokbot dictus wisprflow kubernetes chatgpt swiftui testflight " +
            "parakeet whisperkit openbot pivii figma cringe boloss chelou daronne maëlle kylian mdr stp " +
            "tkt askip pivi sncf titus jira"
        ).split(" ")

    private fun shipped(language: SupportedLanguage) = requireNotNull(LearnedWordsLexicon.load(language, ::asset))

    private fun asset(name: String): ByteArray = File("../trie/src/main/assets/$name").readBytes()
}
