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
