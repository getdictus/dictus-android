package dev.pivisolutions.dictus.ime.ui

import android.graphics.Rect
import android.graphics.Region
import androidx.compose.ui.graphics.asAndroidPath
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * The drawn tail of a strip narrower than its key covers the key's rounded shoulders (#561
 * review): landscape « y » on a 1080 dp keyboard, a 104 dp key under a 68 dp strip, 8 dp below
 * it, 32 dp tall with 8 dp corners. In tenths of a dp, as a [Region] is read in whole units.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccentStripShoulderTest {

    private val drawn: Region by lazy {
        val path = outlinePath(
            accentStripOutline(
                stripLeft = 180f,
                stripWidth = 680f,
                stripHeight = 480f,
                keyLeft = 0f,
                keyWidth = 1040f,
                keyTop = 560f,
                keyBottom = 880f,
                wide = false,
                stripRadius = 100f,
                tailRadius = 120f,
                keyRadius = 80f,
            ),
        )
        Region().apply { setPath(path.asAndroidPath(), Region(Rect(-10, -10, 1100, 1000))) }
    }

    /** The key's outline: its top corners, quarter circles of 8 dp, and its straight sides below them. */
    private fun keyEdge(): List<Pair<Int, Int>> {
        val corners = (0..18).flatMap { step ->
            val angle = Math.toRadians(180.0 + step * 5)
            val x = 80 + 79 * Math.cos(angle)
            val y = 640 + 79 * Math.sin(angle)
            listOf(x.toInt() to y.toInt(), (1040 - x).toInt() to y.toInt())
        }
        val sides = (640..800 step 10).flatMap { y -> listOf(1 to y, 1039 to y) }
        return corners + sides
    }

    @Test fun `the tail covers the key's shoulders and sides`() {
        val uncovered = keyEdge().filterNot { (x, y) -> drawn.contains(x, y) }
        assertTrue("key edge outside the drawn outline at $uncovered", uncovered.isEmpty())
    }
}
