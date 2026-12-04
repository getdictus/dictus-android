package dev.pivisolutions.dictus.ime.spatial

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The swipe trail (#432), as iOS `SwipeTrailView` draws it (getdictus/dictus-ios develop 48acfa2c,
 * DictusKeyboard/Views/SwipeTrailView.swift, #948): the last 0.45 s of the path, never less than its
 * last stretch, frozen and fading over 0.2 s once the finger lifts. iOS has no test of the trail;
 * these follow its `redraw`, `fade` and `clear`.
 */
class SwipeTrailTest {
    private fun p(x: Int) = KeyPoint(x.toDouble(), 0.0)
    private fun xs(points: List<KeyPoint>) = points.map { it.x.toInt() }

    /** A finger moving right one pixel every 50 ms from t = 0. */
    private fun moving(trail: SwipeTrail, until: Long) {
        trail.begin(listOf(p(0)), 0)
        for (t in 50L..until step 50) trail.add(p(t.toInt() / 50), t)
    }

    @Test
    fun `the trail shows the last 0,45 s and reaches back to it`() {
        val trail = SwipeTrail()
        moving(trail, until = 1000)
        // Older than 0.45 s at t = 1000: t = 0..500. The newest of them, t = 500, stays.
        assertEquals((10..20).toList(), xs(trail.path(1000)))
    }

    @Test
    fun `a finger held still keeps its last stretch`() {
        val trail = SwipeTrail()
        moving(trail, until = 200)
        trail.tick(5000)
        assertEquals(SwipeTrail.Phase.DRAWING, trail.phase)
        assertEquals(listOf(3, 4), xs(trail.path(5000)))
    }

    @Test
    fun `nothing is drawn under two points`() {
        val trail = SwipeTrail()
        trail.begin(listOf(p(0)), 0)
        assertTrue(trail.path(0).isEmpty())
        trail.add(p(1), 10)
        assertEquals(listOf(0, 1), xs(trail.path(10)))
    }

    @Test
    fun `on lift the path freezes and fades over 0,2 s`() {
        val trail = SwipeTrail()
        moving(trail, until = 1000)
        trail.fade(1000)
        assertEquals(SwipeTrail.Phase.FADING, trail.phase)
        assertEquals(1f, trail.alpha(1000), 0f)
        assertEquals(0.5f, trail.alpha(1100), 0.001f)
        assertEquals("the tail no longer shortens", (10..20).toList(), xs(trail.path(1150)))
        trail.add(p(99), 1150)
        assertEquals("a point after the lift is not drawn", (10..20).toList(), xs(trail.path(1150)))
        trail.tick(1199)
        assertEquals(SwipeTrail.Phase.FADING, trail.phase)
        trail.tick(1200)
        assertEquals(SwipeTrail.Phase.HIDDEN, trail.phase)
        assertEquals(0f, trail.alpha(1200), 0f)
        assertTrue(trail.path(1200).isEmpty())
    }

    @Test
    fun `a lift where the finger rested fades the last stretch`() {
        val trail = SwipeTrail()
        trail.begin(listOf(p(0)), 0)
        trail.add(p(10), 100)
        trail.add(p(10), 900)
        trail.fade(900)
        assertEquals(listOf(0, 10), xs(trail.path(900)))
    }

    @Test
    fun `a new swipe during the fade starts a fresh trail`() {
        val trail = SwipeTrail()
        moving(trail, until = 300)
        trail.fade(300)
        trail.begin(listOf(p(50), p(60)), 350)
        assertEquals(SwipeTrail.Phase.DRAWING, trail.phase)
        assertEquals(1f, trail.alpha(350), 0f)
        assertEquals(listOf(50, 60), xs(trail.path(350)))
    }

    @Test
    fun `a cancelled touch clears at once`() {
        val trail = SwipeTrail()
        moving(trail, until = 300)
        trail.clear()
        assertEquals(SwipeTrail.Phase.HIDDEN, trail.phase)
        assertTrue(trail.path(300).isEmpty())
    }

    @Test
    fun `a stroke draws only once it is a swipe, from its first point`() {
        val keys = SpatialDecoderTest.grid(SpatialDecoderTest.qwerty)
        val decoder = SwipeDecoder(TypingModel.file(File("src/main/assets/spatial/en.hextm"), "en"))
        val trail = SwipeTrail()
        val stroke = SwipeTyping.Stroke("q", keys, decoder, trail)
        val start = keys.centres.getValue('q')
        val step = keys.pitchX / 2
        for (i in 0..2) stroke.add(KeyPoint(start.x + i * step, start.y), i * 10L)
        assertEquals("a slide of a key draws nothing", SwipeTrail.Phase.HIDDEN, trail.phase)
        stroke.add(KeyPoint(start.x + 3 * step, start.y), 30)
        assertTrue(stroke.isSwipe)
        assertEquals(SwipeTrail.Phase.DRAWING, trail.phase)
        assertEquals(4, trail.path(30).size)
        stroke.add(KeyPoint(start.x + 4 * step, start.y), 40)
        assertEquals(5, trail.path(40).size)
        stroke.lift()
        assertEquals(SwipeTrail.Phase.FADING, trail.phase)
    }

    @Test
    fun `a cancelled swipe clears its trail, a touch that never swiped leaves it alone`() {
        val keys = SpatialDecoderTest.grid(SpatialDecoderTest.qwerty)
        val decoder = SwipeDecoder(TypingModel.file(File("src/main/assets/spatial/en.hextm"), "en"))
        val trail = SwipeTrail()
        moving(trail, until = 300)
        trail.fade(300)
        val tap = SwipeTyping.Stroke("q", keys, decoder, trail)
        tap.add(keys.centres.getValue('q'), 310)
        tap.cancel()
        assertEquals("another key's tap does not cut the fade short", SwipeTrail.Phase.FADING, trail.phase)
        val swipe = SwipeTyping.Stroke("q", keys, decoder, trail)
        swipe.add(keys.centres.getValue('q'), 320)
        swipe.add(keys.centres.getValue('t'), 330)
        swipe.cancel()
        assertEquals(SwipeTrail.Phase.HIDDEN, trail.phase)
    }
}
