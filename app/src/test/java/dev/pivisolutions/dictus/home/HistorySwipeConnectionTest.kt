package dev.pivisolutions.dictus.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Home swipe that opens history decides on release, on distance or velocity (#311 row 4). */
class HistorySwipeConnectionTest {
    // Pixel 4 density: 2.75 px per dp.
    private val density = 2.75f

    /** Drags [dragDp] upward in 10 steps the content does not take, then releases at [velocityDpPerS]. */
    private fun opensHistoryAfter(dragDp: Float, velocityDpPerS: Float): Boolean {
        var opened = 0
        val connection = HistorySwipeConnection(density) { opened++ }
        runTest {
            repeat(10) {
                connection.onPostScroll(Offset.Zero, Offset(0f, -dragDp * density / 10), NestedScrollSource.UserInput)
            }
            connection.onPreFling(Velocity(0f, -velocityDpPerS * density))
        }
        return opened == 1
    }

    @Test
    fun `a slow drag past 60 dp opens history on distance alone`() {
        assertTrue(opensHistoryAfter(dragDp = 80f, velocityDpPerS = 0f))
    }

    @Test
    fun `a fast short flick opens history`() {
        assertTrue(opensHistoryAfter(dragDp = 40f, velocityDpPerS = 1500f))
    }

    @Test
    fun `a slow short drag does not open history`() {
        assertFalse(opensHistoryAfter(dragDp = 40f, velocityDpPerS = 20f))
    }

    @Test
    fun `a flick shorter than 20 dp does not open history`() {
        assertFalse(opensHistoryAfter(dragDp = 15f, velocityDpPerS = 3000f))
    }

    @Test
    fun `a downward release does not open history`() {
        assertFalse(opensHistoryAfter(dragDp = 40f, velocityDpPerS = -1500f))
    }

    @Test
    fun `a downward move during the drag starts the count over`() {
        var opened = 0
        val connection = HistorySwipeConnection(density) { opened++ }
        runTest {
            connection.onPostScroll(Offset.Zero, Offset(0f, -50f * density), NestedScrollSource.UserInput)
            connection.onPostScroll(Offset.Zero, Offset(0f, 5f * density), NestedScrollSource.UserInput)
            connection.onPostScroll(Offset.Zero, Offset(0f, -15f * density), NestedScrollSource.UserInput)
            connection.onPreFling(Velocity(0f, -1500f * density))
        }
        assertEquals(0, opened)
    }
}
