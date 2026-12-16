package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The held « e » of the French AZERTY keyboard picks the accent drawn under the finger, and keeps
 * the end accent up to one cell past either end of its strip (#311). Its strip é è ê ë ę ė ē is
 * wider than the room left of the key, so it is drawn shifted right of centre.
 */
@RunWith(RobolectricTestRunner::class)
class AccentStripHitTestUiTest {
    @get:Rule val composeRule = createComposeRule()

    private val committed = mutableListOf<String>()
    private val accents = listOf("é", "è", "ê", "ë", "ę", "ė", "ē")

    private fun showKeyboard(hitTest: Boolean, iosTypingFixes: Boolean = false) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAccentStripHitTest provides hitTest,
                LocalIosTypingFixes provides iosTypingFixes,
            ) {
                DictusTheme {
                    KeyboardScreen(onCommitText = { committed += it }, onDeleteBackward = {}, onSendReturn = {})
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** The node showing [text]: a whole accent cell, which is clickable, or the key's label. */
    private fun screenBounds(text: String, unmerged: Boolean = false): Rect {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = unmerged).fetchSemanticsNode()
        return Rect(node.positionOnScreen, Size(node.size.width.toFloat(), node.size.height.toFloat()))
    }

    /**
     * Holds « e » until its strip opens, slides to [x] (in cells from the strip's left edge, 0.5 =
     * the middle of « é ») at the strip's height, and lifts there. Returns what was typed.
     */
    private fun holdSlideLift(x: Float): String {
        val before = composeRule.runOnIdle { committed.size }
        val key = screenBounds("e", unmerged = true)
        composeRule.onNodeWithText("e", useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(700L)
        }
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
        val first = screenBounds(accents.first())
        val last = screenBounds(accents.last())
        val cell = (last.right - first.left) / accents.size
        val target = Offset(first.left + x * cell, first.center.y)
        composeRule.onNodeWithText("e", useUnmergedTree = true).performTouchInput {
            // A slow slide: several moves, as a finger does, before the lift.
            val start = center
            val end = target - key.topLeft
            for (step in 1..8) moveTo(start + (end - start) * (step / 8f))
            up()
        }
        composeRule.waitForIdle()
        return composeRule.runOnIdle { committed.drop(before).joinToString("") }
    }

    @Test
    fun `each cell of the strip picks the accent drawn there`() {
        showKeyboard(hitTest = true)
        val typed = accents.indices.map { holdSlideLift(it + 0.5f) }
        assertEquals(accents, typed)
    }

    @Test
    fun `a finger near a cell's edges still picks that cell`() {
        showKeyboard(hitTest = true)
        val typed = listOf(1.1f, 1.9f, 5.1f, 5.9f).map { holdSlideLift(it) }
        assertEquals(listOf("è", "è", "ė", "ė"), typed)
    }

    @Test
    fun `up to one cell past either end keeps the end accent`() {
        showKeyboard(hitTest = true)
        val typed = listOf(-0.5f, -0.9f, accents.size + 0.5f, accents.size + 0.9f).map { holdSlideLift(it) }
        assertEquals(listOf("é", "é", "ē", "ē"), typed)
    }

    @Test
    fun `more than one cell past the end picks no accent and types the letter`() {
        showKeyboard(hitTest = true)
        assertEquals("e", holdSlideLift(accents.size + 1.5f))
    }

    @Test
    fun `sliding back onto the key still types the letter`() {
        showKeyboard(hitTest = true, iosTypingFixes = true)
        val before = composeRule.runOnIdle { committed.size }
        composeRule.onNodeWithText("e", useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(700L)
        }
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("e", useUnmergedTree = true).performTouchInput {
            moveBy(Offset(0f, -height * 1.2f))
            moveTo(center)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf("e"), composeRule.runOnIdle { committed.drop(before) })
    }
}
