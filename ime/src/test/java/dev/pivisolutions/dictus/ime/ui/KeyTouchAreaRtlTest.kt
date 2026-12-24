package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.model.KeyboardLayer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The outer keys reach the screen edges, and nothing else, in both layout directions (#576). A
 * small phone turned has the widest strips, 72 dp on each side of the rows, and a right-to-left
 * system language mirrors the rows: the first key is then the one at the right.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w640dp-h360dp-land-xhdpi")
class KeyTouchAreaRtlTest {
    @get:Rule val composeRule = createComposeRule()

    private val typed = mutableListOf<String>()

    @Test fun `left to right, the side strips type the outer keys and the inner keys keep theirs`() =
        assertRow(LayoutDirection.Ltr, "azertyuiop".map(Char::toString))

    @Test fun `right to left, the side strips type the outer keys and the inner keys keep theirs`() =
        assertRow(LayoutDirection.Rtl, "poiuytreza".map(Char::toString))

    /** [keys]: the first row from the left of the screen. */
    private fun assertRow(direction: LayoutDirection, keys: List<String>) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides direction,
                LocalKeyboardSizing provides keyboardSizing(640f, 360f, 1f),
            ) {
                DictusTheme {
                    KeyboardView(
                        layer = KeyboardLayer.LETTERS,
                        isShifted = false,
                        layout = "azerty",
                        onKeyPress = { typed += it.output },
                        onAccentSelected = {},
                        modifier = Modifier.testTag(GRID),
                    )
                }
            }
        }

        // Each strip near the screen edge and near its key, then both halves of every key.
        val slot = (640f - 2 * SLOTS_START) / keys.size
        val taps = listOf(2f to keys.first(), 60f to keys.first()) +
            keys.flatMapIndexed { i, key ->
                listOf(SLOTS_START + (i + 0.1f) * slot to key, SLOTS_START + (i + 0.9f) * slot to key)
            } + listOf(580f to keys.last(), 638f to keys.last())
        // Everything a tap types, so one that types nothing, or twice, shows at its own place.
        val got = taps.map { (xDp, _) ->
            typed.clear()
            composeRule.onNodeWithTag(GRID).performTouchInput { click(Offset(xDp * density, 24f * density)) }
            composeRule.waitForIdle()
            "$xDp dp: $typed"
        }

        assertEquals(taps.map { (xDp, key) -> "$xDp dp: ${listOf(key)}" }, got)
    }

    private companion object {
        const val GRID = "grid"

        /** The 72 dp strip less half the 6 dp gap: where the first key's share of the row starts. */
        const val SLOTS_START = 69f
    }
}
