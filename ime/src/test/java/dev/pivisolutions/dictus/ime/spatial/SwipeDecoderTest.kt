package dev.pivisolutions.dictus.ime.spatial

import dev.pivisolutions.dictus.ime.language.englishLanguageProfile
import java.io.File
import java.text.Normalizer
import kotlin.math.ceil
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The swipe decoder (#432) on the models the keyboard ships, ported from iOS `SwipeDecoderTests`
 * (getdictus/dictus-ios develop 48acfa2c, DictusCore/Tests/DictusCoreTests/SwipeDecoderTests.swift,
 * #948), itself from Hex (MIT, Copyright (c) 2026 Christopher Langton). The English and French
 * cases, English reading its contractions as on iOS (#432 part 5); Spanish, German and the
 * never-suggest hook come with later parts. The swipes are straight strokes through the key
 * centres of iOS's letter pages ([SwipeKeys]), as iOS draws them.
 */
class SwipeDecoderTest {
    private val en = englishDecoder()
    private val fr = SwipeDecoder(TypingModel.file(File("src/main/assets/spatial/fr.hextm"), "fr"))
    private val qwerty = SwipeKeys.letterPage("en")
    private val azerty = SwipeKeys.letterPage("fr")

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
