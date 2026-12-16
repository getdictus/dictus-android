package dev.pivisolutions.dictus.history

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pull down on History decides on release, on distance or velocity (#311 row 5). */
class HistoryPullToCloseTest {
    // Pixel 4 density: 2.75 px per dp.
    private val density = 2.75f

    /** Pulls [pullDp] down in 10 steps the list does not take, then releases at [velocityDpPerS]. */
    private fun closesAfter(pullDp: Float, velocityDpPerS: Float): Boolean {
        var closed = 0
        val pull = HistoryPullToClose(density) { closed++ }
        repeat(10) { pull.onPostScroll(Offset.Zero, Offset(0f, pullDp * density / 10), NestedScrollSource.UserInput) }
        pull.release(velocityDpPerS * density)
        return closed == 1
    }

    @Test
    fun `a slow pull past 96 dp closes on distance alone`() {
        assertTrue(closesAfter(pullDp = 120f, velocityDpPerS = 0f))
    }

    @Test
    fun `a fast short flick closes`() {
        assertTrue(closesAfter(pullDp = 40f, velocityDpPerS = 1500f))
    }

    @Test
    fun `a slow short pull does not close`() {
        assertFalse(closesAfter(pullDp = 60f, velocityDpPerS = 300f))
    }

    @Test
    fun `a flick shorter than 24 dp does not close`() {
        assertFalse(closesAfter(pullDp = 15f, velocityDpPerS = 3000f))
    }

    @Test
    fun `an upward release of a short pull does not close`() {
        assertFalse(closesAfter(pullDp = 40f, velocityDpPerS = -1500f))
    }

    @Test
    fun `a finger held past the threshold closes nothing until it lifts`() {
        var closed = 0
        val pull = HistoryPullToClose(density) { closed++ }
        repeat(20) { pull.onPostScroll(Offset.Zero, Offset(0f, 10f * density), NestedScrollSource.UserInput) }
        assertEquals(0, closed)
        pull.release(0f)
        assertEquals(1, closed)
    }

    @Test
    fun `an upward move during the pull starts the count over`() {
        var closed = 0
        val pull = HistoryPullToClose(density) { closed++ }
        pull.onPostScroll(Offset.Zero, Offset(0f, 90f * density), NestedScrollSource.UserInput)
        pull.onPostScroll(Offset(0f, -5f * density), Offset.Zero, NestedScrollSource.UserInput)
        pull.onPostScroll(Offset.Zero, Offset(0f, 20f * density), NestedScrollSource.UserInput)
        pull.release(0f)
        assertEquals(0, closed)
    }

    @Test
    fun `a fling the list makes on its own adds nothing to the pull`() {
        var closed = 0
        val pull = HistoryPullToClose(density) { closed++ }
        pull.onPostScroll(Offset.Zero, Offset(0f, 200f * density), NestedScrollSource.SideEffect)
        pull.release(0f)
        assertEquals(0, closed)
    }

    @Test
    fun `the states without a list decide the same way`() {
        var closed = 0
        val pull = HistoryPullToClose(density) { closed++ }
        repeat(4) { pull.drag(10f * density) }
        pull.release(1500f * density)
        repeat(4) { pull.drag(10f * density) }
        pull.release(300f * density)
        assertEquals(1, closed)
    }
}
