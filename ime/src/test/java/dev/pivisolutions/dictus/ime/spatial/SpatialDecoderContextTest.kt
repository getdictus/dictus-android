package dev.pivisolutions.dictus.ime.spatial

import dev.pivisolutions.dictus.ime.spatial.SpatialDecoderTest.Companion.azerty
import dev.pivisolutions.dictus.ime.spatial.SpatialDecoderTest.Companion.correct
import dev.pivisolutions.dictus.ime.spatial.SpatialDecoderTest.Companion.decoders
import dev.pivisolutions.dictus.ime.spatial.SpatialDecoderTest.Companion.grid
import dev.pivisolutions.dictus.ime.spatial.SpatialDecoderTest.Companion.taps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The word before against a closer key (#438), the cases of iOS `SpatialDecoderContextTests`
 * (getdictus/dictus-ios#1126) on the same French model and an AZERTY grid. The trie proposes
 * "vie" in both of Pierre's cases (iOS, 2026-11-28): b and v are neighbours.
 */
class SpatialDecoderContextTest {
    private companion object {
        /** The b on its left edge, next to v. */
        val bTowardV = mapOf(0 to (-0.45 to 0.0))

        /** The space bar's correction of [word] after [previous], the trie proposing [trie]. "bié"
         * is tapped b, i, e: the accent key keeps the vowel's tap. */
        fun fr(
            word: String,
            previous: String,
            trie: String?,
            isKnown: Boolean = false,
            offsets: Map<Int, Pair<Double, Double>> = emptyMap(),
            context: Boolean = true,
        ) = correct(word, previous, offsets, "fr", azerty, isKnown = isKnown, trie = trie, context = context)

        /**
         * The French letter centres of Dictus on the emulator (`dictus_api35`, Pixel 4 screen,
         * 1080 x 2280 at 440 dpi), in screen pixels, as `tools/keyboard-bench/run.sh --mode keys
         * --langs fr` read them on 2026-12-04 (`keys.tsv`).
         */
        val emulatorCentres = mapOf(
            'a' to (54.0 to 1632.0), 'z' to (162.0 to 1632.0), 'e' to (269.5 to 1632.0), 'r' to (377.5 to 1632.0),
            't' to (485.5 to 1632.0), 'y' to (594.0 to 1632.0), 'u' to (702.0 to 1632.0), 'i' to (809.5 to 1632.0),
            'o' to (917.5 to 1632.0), 'p' to (1025.5 to 1632.0),
            'q' to (54.0 to 1778.0), 's' to (162.0 to 1778.0), 'd' to (270.0 to 1778.0), 'f' to (377.5 to 1778.0),
            'g' to (486.0 to 1778.0), 'h' to (593.5 to 1778.0), 'j' to (702.0 to 1778.0), 'k' to (810.0 to 1778.0),
            'l' to (917.5 to 1778.0), 'm' to (1025.5 to 1778.0),
            'w' to (214.5 to 1924.0), 'x' to (322.5 to 1924.0), 'c' to (431.5 to 1924.0), 'v' to (540.5 to 1924.0),
            'b' to (649.5 to 1924.0), 'n' to (757.5 to 1924.0),
        ).mapValues { (_, p) -> KeyPoint(p.first, p.second) }

        /** The grid as the keyboard measures it (`KeyTouches.grid`): pitch from e to r, and e to d. */
        val emulatorGrid = emulatorCentres.let { c ->
            KeyGrid(c, c.getValue('r').x - c.getValue('e').x, c.getValue('d').y - c.getValue('e').y)
        }

        /** The space bar's correction of [word] on [emulatorGrid]: one tap per letter of [letters] on its key centre, nudged by [offsets]. */
        fun onEmulator(
            word: String,
            letters: String,
            previous: String,
            trie: String?,
            offsets: Map<Int, Pair<Double, Double>> = emptyMap(),
            context: Boolean = true,
        ): String? {
            val taps = letters.mapIndexed { i, c ->
                val centre = emulatorCentres.getValue(c)
                val (dx, dy) = offsets[i] ?: (0.0 to 0.0)
                KeyPoint(centre.x + dx * emulatorGrid.pitchX, centre.y + dy * emulatorGrid.pitchY)
            }
            return SpatialCorrection.correct(
                word, previous, taps, emulatorGrid, decoders.getValue("fr"),
                SpatialCorrection.Facts(isKnown = false, isLearned = false, trieCorrection = trie), context,
            )
        }
    }

    @Test
    fun `a follower the search cut comes in for the word before`() {
        // "bien" (a letter added) ties with "baie" and "bief" on the taps, and the search kept
        // five words before "j'aime" was read. "J'aime bien" is a frequent pair.
        assertEquals("bien", fr("bié", "J'aime", trie = "vie"))
        assertEquals("bien", fr("bié", "J'aime", trie = "vie", offsets = bTowardV))
    }

    @Test
    fun `a strong pair beats an unseen one on a closer key`() {
        // "vie" costs 2 nats less on these taps; "plutôt vie" is never seen, "plutôt bien" often.
        assertEquals("bien", fr("bir", "plutôt", trie = "vie", offsets = bTowardV))
    }

    @Test
    fun `a correct rare word stays`() {
        // "bio" is two edits from "bien", the likeliest word after "plutôt", and typed right.
        assertNull(fr("bio", "plutôt", trie = null, isKnown = true))
        assertNull(fr("vie", "la", trie = null, isKnown = true))
    }

    @Test
    fun `switch off is the decision of develop`() {
        // What develop writes on Pierre's cases: the decoder leaves "vie" to the trie.
        assertNull(fr("bié", "J'aime", trie = "vie", context = false))
        assertNull(fr("bir", "plutôt", trie = "vie", offsets = bTowardV, context = false))
    }

    @Test
    fun `on the emulator's keys the word before gives bien`() {
        // The taps the bench replays (`runs/fr-1109.tsv`) on the keys Dictus draws on the emulator.
        // Off, the decoder reads "vie" (a closer key) or leaves the trie's "vie".
        assertEquals("bien", onEmulator("bié", "bie", "J'aime", trie = null))
        assertEquals("vie", onEmulator("bié", "bie", "J'aime", trie = null, context = false))
        assertEquals("bien", onEmulator("bié", "bie", "J'aime", trie = "vie"))
        assertNull(onEmulator("bié", "bie", "J'aime", trie = "vie", context = false))
        assertEquals("bien", onEmulator("bir", "bir", "plutôt", trie = "vie", offsets = bTowardV))
        assertNull(onEmulator("bir", "bir", "plutôt", trie = "vie", offsets = bTowardV, context = false))
    }

    @Test
    fun `a trie correction the decoder cannot score stays the trie's, as on iOS`() {
        // Android's trie offers "air" for "plutôt bir": two edits on these taps (b is far from a),
        // so the decoder cannot score it and leaves the word to the trie, as iOS
        // `SpatialCorrection.swift:134` does. The bench writes "Plutôt air" with the switch on.
        assertNull(onEmulator("bir", "bir", "plutôt", trie = "air"))
        assertNull(onEmulator("bir", "bir", "plutôt", trie = "air", offsets = bTowardV))
    }

    @Test
    fun `no word before is Hex's decision`() {
        val decoder = decoders.getValue("fr")
        val grid = grid(azerty)
        val scored = taps("bir", grid, bTowardV).map { decoder.score(grid, it!!.x, it.y) }
        assertEquals(
            decoder.decide("bir", "bir", scored, -1, literalIsValid = false),
            decoder.decide("bir", "bir", scored, -1, literalIsValid = false, context = true),
        )
    }

    @Test
    fun `followers are the likeliest first`() {
        val model = decoders.getValue("fr").model
        val prev = model.index("plutôt")
        val followers = model.followers(prev, 32)
        assertEquals(32, followers.size)
        assertTrue(followers.map(model::text).contains("bien"))
        val costs = followers.map { model.pairCost(prev, it)!! }
        assertEquals(costs.sorted(), costs)
    }

    @Test
    fun `edit distance stops past its limit`() {
        assertEquals(2, editDistance("bir", "bien", 9))
        assertEquals(1, editDistance("bie", "bien", 9))
        assertEquals(3, editDistance("", "abc", 9))
        assertEquals(3, editDistance("abcdef", "uvwxyz", 2))
    }
}
