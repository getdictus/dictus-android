package dev.pivisolutions.dictus.ime.spatial

import dev.pivisolutions.dictus.ime.language.englishLanguageProfile
import java.io.File
import java.text.Normalizer
import kotlin.math.ceil
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The swipe decoder (#432) on the models the keyboard ships, ported from iOS `SwipeDecoderTests`
 * (getdictus/dictus-ios develop 48acfa2c, DictusCore/Tests/DictusCoreTests/SwipeDecoderTests.swift,
 * #948), itself from Hex (MIT, Copyright (c) 2026 Christopher Langton). The English, French,
 * Spanish and German cases (#432 part 7), English reading its contractions as on iOS (#432 part 5);
 * the never-suggest hook comes later. The swipes are straight strokes through the key centres of
 * iOS's letter pages ([SwipeKeys]), as iOS draws them.
 */
class SwipeDecoderTest {
    private val en = englishDecoder()
    private val fr = SwipeDecoder(TypingModel.file(File("src/main/assets/spatial/fr.hextm"), "fr"))
    private val qwerty = SwipeKeys.letterPage("en")
    private val azerty = SwipeKeys.letterPage("fr")
    private val es = SwipeDecoder(TypingModel.file(File("src/main/assets/spatial/es.hextm"), "es"))
    private val de = SwipeDecoder(TypingModel.file(File("src/main/assets/spatial/de.hextm"), "de"))
    private val spanish = SwipeKeys.letterPage("es")
    private val qwertz = SwipeKeys.letterPage("de")

    private fun read(
        word: String,
        decoder: SwipeDecoder,
        keys: KeyGrid,
        after: String? = null,
        dx: Double = 0.0,
        dy: Double = 0.0,
    ): List<String> = decoder.decode(through(word, keys, dx, dy), null, keys, after).map { it.text }

    @Test
    fun `clean swipes read as their words`() {
        for (word in listOf("hello", "the", "keyboard", "world", "typing", "people", "because", "quick", "with", "you", "and")) {
            assertEquals(word, read(word, en, qwerty).first())
        }
    }

    /** A finger that runs low all the way (as taps land below the keys' centres), or low and to the left. */
    @Test
    fun `a swipe off the centres still reads`() {
        for ((dx, dy) in listOf(0.0 to qwerty.pitchY * 0.3, -qwerty.pitchX / 4 to qwerty.pitchY / 4)) {
            for (word in listOf("hello", "keyboard", "people", "world", "typing", "because", "quick")) {
                assertEquals("$word ($dx, $dy)", word, read(word, en, qwerty, dx = dx, dy = dy).first())
            }
        }
    }

    /** French on AZERTY: an accented letter is read on its base letter's key, and the apostrophe, which no swipe crosses, comes back for free. */
    @Test
    fun `french swipes read their words`() {
        for (word in listOf("bonjour", "merci", "maison", "aujourd'hui", "français", "déjà", "être")) {
            assertEquals(word, read(word, fr, azerty).first())
        }
        assertEquals("bonjour", read("bonjour", fr, azerty, dy = azerty.pitchY * 0.3).first())
    }

    /** One path, both readings: the accent is not on the path, only the word model tells them apart. */
    @Test
    fun `french accents are read beside their base letters`() {
        assertTrue(read("tres", fr, azerty).take(2).contains("très"))
        assertTrue(read("ete", fr, azerty).take(4).contains("été"))
    }

    /**
     * Spanish (Hex's `es.hextm`, unmodified) on QWERTY, which has no ñ key: the model gives ñ the
     * base n, so a swipe through n reads a word with ñ, and an accented vowel is read on its plain
     * key, as in French. iOS `testSpanishModelLoadsAndKnowsItsLetters`.
     */
    @Test
    fun `the spanish model loads and knows its letters`() {
        assertEquals("es", es.model.language)
        for (word in listOf("mañana", "año", "niño", "español", "está", "también", "pingüino")) {
            assertTrue(word, es.model.index(word) >= 0)
        }
        assertNull("Dictus's Spanish page has no ñ key", spanish.centres['ñ'])
    }

    /** iOS `testSpanishWordsWithÑAreReadThroughN`. */
    @Test
    fun `spanish words with ñ are read through n`() {
        // The path a-n-o is both "año" and "ano": the word model reads the commoner first.
        assertEquals("año", read("ano", es, spanish).first())
        for (word in listOf("mañana", "niño", "español", "hola", "gracias")) {
            assertEquals(word, read(word, es, spanish).first())
        }
        assertEquals("a path through n, not ñ", "mañana", read("manana", es, spanish).first())
    }

    /** iOS `testSpanishAccentsAreReadOnTheirBaseKeys`. */
    @Test
    fun `spanish accents are read on their base keys`() {
        for (word in listOf("también", "aquí", "después", "corazón")) {
            assertEquals(word, read(word, es, spanish).first())
        }
        assertEquals("a path through the plain e", "también", read("tambien", es, spanish).first())
        // "esta" and "está" draw one path, both common: only the word model and the word before tell them apart.
        assertTrue(read("esta", es, spanish).take(2).contains("está"))
    }

    /** German on QWERTZ, which has keys for ä ö ü and none for ß. iOS `testGermanModelLoadsAndKnowsItsLetters`. */
    @Test
    fun `the german model loads and knows its letters`() {
        assertEquals("de", de.model.language)
        for (word in listOf("straße", "groß", "weiß", "schön", "über", "mädchen", "haus", "gehen", "krankenversicherung")) {
            assertTrue(word, de.model.index(word) >= 0)
        }
        for (umlaut in listOf('ä', 'ö', 'ü')) assertNotNull("QWERTZ has an $umlaut key", qwertz.centres[umlaut])
        assertNull("no Dictus layout has an ß key", qwertz.centres['ß'])
        // The model gives ß the base s, so the decoder reads it on the s key.
        val sharp = de.model.code('ß')
        assertEquals('s', de.model.character(de.model.bases[sharp]))
    }

    /** ß is held on s and swiped through it: s-t-r-a-s-e reads "straße". iOS `testGermanßIsReadOnTheSKey`. */
    @Test
    fun `german ß is read on the s key`() {
        for (word in listOf("straße", "groß", "weiß", "heißt", "fuß")) {
            assertEquals(word, read(word, de, qwertz).first())
        }
        assertEquals("a path through s, not ß", "straße", read("strasse", de, qwertz).first())
    }

    /**
     * On QWERTZ an umlaut is swiped through its own key; on QWERTY, which German may use, through its
     * base letter's key. iOS `testGermanUmlautsAreReadOnTheirKeysOrTheirBaseKeys`.
     */
    @Test
    fun `german umlauts are read on their keys or their base keys`() {
        for (word in listOf("schön", "über", "mädchen", "für", "möglich", "grün", "gehen", "zeit")) {
            assertEquals("QWERTZ", word, read(word, de, qwertz).first())
        }
        assertNotEquals("through o, not ö", "schön", read("schon", de, qwertz).first())
        for (word in listOf("über", "für", "möglich", "grün")) {
            assertEquals("QWERTY", word, read(word, de, qwerty).first())
        }
        // m-a-d-c on QWERTY: the straight line from a to c already runs over d, so the path is also
        // the far commoner "machen", read first; "mädchen" waits in the bar.
        assertTrue(read("mädchen", de, qwerty).take(4).contains("mädchen"))
        // One path for "schon" and "schön" without an ö key: both common, both offered.
        assertTrue(read("schon", de, qwerty).take(4).contains("schön"))
    }

    /**
     * A long compound swipes like any word; one rarer than the model's words can't be read
     * ("geschwindigkeitsbegrenzung" is not in the list at all). iOS `testGermanCompoundsRead`.
     */
    @Test
    fun `german compounds read`() {
        for (word in listOf("krankenversicherung", "bundesregierung", "bundesverfassungsgericht", "selbstverständlichkeit")) {
            assertEquals(word, read(word, de, qwertz).first())
        }
        assertTrue(de.model.index("geschwindigkeitsbegrenzung") < 0)
    }

    @Test
    fun `the word before picks between words on one path`() {
        assertEquals(listOf("to", "too"), read("to", en, qwerty).take(2))
        assertEquals("too", read("too", en, qwerty, after = "far").first())
    }

    /**
     * A straight stroke runs over the letters between its ends: "tired" and "tied" draw one line from
     * i to e. Only where the finger slowed tells them apart.
     */
    @Test
    fun `a pause on a letter the stroke crosses reads it`() {
        fun read(word: String, pauses: Set<Int>): String? {
            val (points, times) = timed(word, qwerty, pauses)
            return en.decode(points, times, qwerty, null).firstOrNull()?.text
        }
        // The pauses are on the letters' keys in order (t i r e d: r is 2).
        assertEquals("tired", read("tired", setOf(2)))
        assertEquals("the same path, no pause on r", "tied", read("tired", emptySet()))
        assertEquals("tire", read("tire", setOf(2)))
        assertEquals("tie", read("tie", emptySet()))
        assertEquals("wire", read("wire", setOf(2)))
        assertEquals("write", read("write", setOf(1, 3)))
        assertEquals("greet", read("greet", setOf(1)))
        assertEquals("get", read("get", emptySet()))
    }

    /** A pause off the word's keys counts against it: p to t along the top row is "put" slowing on u, "pit" on i. */
    @Test
    fun `a pause off the word's keys counts against it`() {
        fun read(word: String, pauses: Set<Int>): List<String> {
            val (points, times) = timed(word, qwerty, pauses)
            return en.decode(points, times, qwerty, null).map { it.text }
        }
        assertEquals("put", read("put", setOf(1)).first())
        assertEquals("pit", read("pit", setOf(1)).first())
        assertTrue(read("pout", setOf(1, 2)).take(3).contains("pout"))
        assertTrue("no pause on o, no pout", !read("put", setOf(1)).take(3).contains("pout"))
        // Touches that all arrive at once (a test's, or no clock) read as before.
        val (points, _) = timed("pout", qwerty, setOf(1, 2))
        assertEquals(
            en.decode(points, null, qwerty, null).map { it.text },
            en.decode(points, DoubleArray(points.size), qwerty, null).map { it.text },
        )
    }

    @Test
    fun `a path too short reads as nothing`() {
        val h = qwerty.centres.getValue('h')
        assertTrue(en.decode(listOf(h, KeyPoint(h.x + 4, h.y)), null, qwerty, null).isEmpty())
        assertTrue(en.decode(listOf(h), null, qwerty, null).isEmpty())
    }

    /**
     * Google Books splits "don't" into "do n't", so the model barely counts it: the decoder reads
     * English's contractions as common words (iOS `testContractionsReadAsCommonWords`).
     */
    @Test
    fun `contractions read as common words`() {
        assertEquals("don't", read("dont", en, qwerty).first())
        assertEquals("I'm", read("im", en, qwerty).first())
    }

    /** iOS bench of #1050: "won't" read as "wont" on Hex's paths; with the swipe list it is offered (iOS `testASwipeThroughWontOffersWont`). */
    @Test
    fun `a swipe through wont offers won't`() {
        val readings = read("wont", englishDecoder(SwipeExtraWords.englishContractions), qwerty, after = "i")
        assertTrue("$readings", "won't" in readings.take(4))
    }

    /** Nothing is kept between swipes: a decoder reads the same after others. */
    @Test
    fun `a decoder keeps nothing between swipes`() {
        val first = read("keyboard", en, qwerty)
        for (word in listOf("hello", "world", "people", "because")) read(word, en, qwerty)
        assertEquals(first, read("keyboard", en, qwerty))
        assertNotEquals(emptyList<String>(), first)
    }

    internal companion object {
        /**
         * English's decoder as iOS's decoder tests build it (`decoder("en")`, SwipeDecoderTests.swift:49-67):
         * the model and the contractions English autocorrect knows, at a common contraction's
         * cost. The keyboard reads the longer swipe list ([SwipeExtraWords]), as [contractions] does.
         */
        fun englishDecoder(contractions: List<String> = autocorrectContractions()): SwipeDecoder {
            val model = TypingModel.file(File("src/main/assets/spatial/en.hextm"), "en")
            return SwipeDecoder(model).apply {
                extraWords = SwipeDecoder.ExtraWords().apply {
                    add(contractions, { SwipeDecoder.CONTRACTION_COST }, model, contractions = true)
                }
            }
        }

        /** iOS `SwipeDecoderTests.englishContractions()`: English autocorrect's contractions as you'd see them. */
        private fun autocorrectContractions(): List<String> =
            (englishLanguageProfile.overrides.values.filter { '\'' in it } + listOf("I'll", "it's", "we're"))
                .map { if (it.startsWith("i'")) "I" + it.drop(1) else it }.toSortedSet().toList()

        /** The centres of [word]'s keys (an accented letter on its base letter's key, an apostrophe on none), repeats run together. */
        private fun centres(word: String, keys: KeyGrid): List<KeyPoint> {
            val centres = ArrayList<KeyPoint>()
            for (letter in word.lowercase()) {
                if (letter == '\'') continue
                val base = if (letter == 'ß') 's' else Normalizer.normalize(letter.toString(), Normalizer.Form.NFD)[0]
                val centre = keys.centres[letter] ?: keys.centres[base] ?: continue
                if (centres.lastOrNull() != centre) centres.add(centre)
            }
            return centres
        }

        /** Through the centres of [word]'s keys, a point every [step] px, moved by ([dx], [dy]). */
        fun through(word: String, keys: KeyGrid, dx: Double = 0.0, dy: Double = 0.0, step: Double = 6.0): List<KeyPoint> {
            val centres = centres(word, keys)
            val first = centres.firstOrNull() ?: return emptyList()
            val points = arrayListOf(first)
            for ((a, b) in centres.zipWithNext()) {
                val count = maxOf(1, ceil(hypot(b.x - a.x, b.y - a.y) / step).toInt())
                for (i in 1..count) {
                    val t = i.toDouble() / count
                    points.add(KeyPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
                }
            }
            return points.map { KeyPoint(it.x + dx, it.y + dy) }
        }

        /**
         * Through [word]'s keys as [through] does, at an even 750 px a second, with the times (seconds):
         * the finger stays [pause] on the keys at [pauses] (indexes into the word's keys), sending
         * nothing meanwhile, as a still finger does.
         */
        fun timed(word: String, keys: KeyGrid, pauses: Set<Int>, pause: Double = 0.15): Pair<List<KeyPoint>, DoubleArray> {
            val centres = centres(word, keys)
            val first = centres.firstOrNull() ?: return emptyList<KeyPoint>() to DoubleArray(0)
            val points = arrayListOf(first)
            val times = arrayListOf(0.0)
            val step = 6.0
            val perStep = 0.008
            for ((index, pair) in centres.zipWithNext().withIndex()) {
                val (a, b) = pair
                val count = maxOf(1, ceil(hypot(b.x - a.x, b.y - a.y) / step).toInt())
                for (i in 1..count) {
                    val t = i.toDouble() / count
                    points.add(KeyPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
                    // The first point after a paused key comes only once the finger moves on.
                    times.add(times.last() + perStep + if (i == 1 && index in pauses) pause else 0.0)
                }
            }
            return points to times.toDoubleArray()
        }
    }
}
