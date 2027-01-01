package dev.pivisolutions.dictus.ime.ui

import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.model.KeyType
import dev.pivisolutions.dictus.ime.model.KeyboardLayer
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every point of the key grid types the nearest key, as on iOS (#400): the gaps between two keys
 * and two rows, the screen edge and a key's rounded corner, under the bottom row down to the
 * grid's bottom edge (#401), and above the top row (#557). AZERTY letters on the Pixel 4 screen.
 *
 * A key narrower or shorter than 48 dp already reaches past its drawing for a finger: Compose
 * gives it the minimum touch target. These taps sit where that does not reach, next to keys at
 * least 48 dp wide and tall (space, return, delete) and between two rows' keys.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h829dp-440dpi")
class KeyTouchAreaTest {
    @get:Rule val composeRule = createComposeRule()

    private val typed = mutableListOf<String>()
    private lateinit var density: Density
    private var gridWidth = 0f
    private var gridHeight = 0f

    @Before
    fun setKeyboard() {
        composeRule.setContent {
            density = LocalDensity.current
            DictusTheme {
                KeyboardView(
                    layer = KeyboardLayer.LETTERS,
                    isShifted = false,
                    layout = "azerty",
                    onKeyPress = { typed += if (it.type == KeyType.CHARACTER) it.output else it.type.name },
                    onAccentSelected = {},
                    modifier = Modifier
                        .testTag(GRID)
                        .onGloballyPositioned {
                            gridWidth = it.size.width.toFloat()
                            gridHeight = it.size.height.toFloat()
                        }
                        .height(LocalKeyboardSizing.current.keyAreaHeight),
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `a tap in the gap between two keys types the nearer one`() {
        tap(x = keyRight(BOTTOM, 2) + 1.dp.px, y = rowCentre(3))
        tap(x = keyLeft(BOTTOM, 3) - 1.dp.px, y = rowCentre(3))

        assertEquals(listOf("SPACE", "RETURN"), typed)
    }

    @Test
    fun `a tap in the gap between two rows types the nearer row`() {
        tap(x = keyCentre(LETTERS, 0), y = keyBottom(0) + 1.dp.px)
        tap(x = keyCentre(LETTERS, 0), y = keyTop(1) - 1.dp.px)

        assertEquals(listOf("a", "q"), typed)
    }

    @Test
    fun `a tap at the screen edge types the edge key`() {
        tap(x = gridWidth - 1.dp.px, y = rowCentre(2))

        assertEquals(listOf("DELETE"), typed)
    }

    @Test
    fun `a tap in a key's rounded corner types that key`() {
        tap(x = keyLeft(BOTTOM, 2) + 1.dp.px, y = keyTop(3) + 1.dp.px)

        assertEquals(listOf("SPACE"), typed)
    }

    // #557: the first cell reaches the grid's top, as iOS's.
    @Test
    fun `a tap above the top row, up to the grid's top edge, types that row's key`() {
        tap(x = keyCentre(LETTERS, 0), y = keyTop(0) - 1.dp.px)
        tap(x = keyCentre(LETTERS, 0), y = 1f)

        assertEquals(listOf("a", "a"), typed)
    }

    @Test
    fun `a tap on either side of the border between two rows types the nearer row`() {
        val border = (keyBottom(0) + keyTop(1)) / 2f
        tap(x = keyCentre(LETTERS, 0), y = border - 1.5f)
        tap(x = keyCentre(LETTERS, 0), y = border + 1.5f)

        assertEquals(listOf("a", "q"), typed)
    }

    @Test
    fun `a tap under the bottom row, down to the grid's bottom edge, types that key`() {
        tap(x = keyCentre(BOTTOM, 2), y = keyBottom(3) + 1.dp.px)
        tap(x = keyCentre(BOTTOM, 2), y = gridHeight - 1f)
        tap(x = keyCentre(BOTTOM, 3), y = gridHeight - 1f)

        assertEquals(listOf("SPACE", "SPACE", "RETURN"), typed)
    }

    private val androidx.compose.ui.unit.Dp.px: Float get() = value * density.density

    private val plane = keyboardSizing(393f, 829f, 1f).plane!!

    /** A row's keys in width units; every row totals 10. */
    private class Row(val units: List<Float>)

    /** A key slot one unit wide: the key and half a gap on each side, the slots 3.5 dp in from the sides. */
    private val slot get() = (gridWidth - 2 * 3.5f.dp.px) / 10f

    private fun keyLeft(row: Row, index: Int) = 6.5f.dp.px + row.units.take(index).sum() * slot
    private fun keyRight(row: Row, index: Int) = keyLeft(row, index) + row.units[index] * slot - 6.dp.px
    private fun keyCentre(row: Row, index: Int) = (keyLeft(row, index) + keyRight(row, index)) / 2f

    /** Rows sit on the grid's bottom, 3 dp under the last one's keys. */
    private fun keyBottom(row: Int) = gridHeight - 3.dp.px - (3 - row) * plane.rowPitchDp.dp.px
    private fun keyTop(row: Int) = keyBottom(row) - plane.keyHeightDp.dp.px
    private fun rowCentre(row: Int) = (keyTop(row) + keyBottom(row)) / 2f

    private fun tap(x: Float, y: Float) {
        composeRule.onNodeWithTag(GRID).performTouchInput { click(Offset(x, y)) }
        composeRule.waitForIdle()
    }

    private companion object {
        const val GRID = "grid"
        val LETTERS = Row(List(10) { 1f })
        /** 123, emoji, space, return. */
        val BOTTOM = Row(listOf(1.25f, 1.25f, 5.5f, 2f))
    }
}
