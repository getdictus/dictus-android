package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.input.ReturnKeyStyle
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A tap on Return right under the apostrophe key, after « c », types the apostrophe (#443), on the
 * whole [KeyboardScreen], French AZERTY. Without [LocalApostropheReturnTaps] it stays Return.
 */
@RunWith(RobolectricTestRunner::class)
class ApostropheReturnTapUiTest {
    @get:Rule val composeRule = createComposeRule()

    private val pressed = mutableListOf<String>()
    private var textBeforeCursor = "c"

    private fun setKeyboard(withRule: Boolean) {
        val taps = ApostropheReturnTaps { textBeforeCursor }.takeIf { withRule }
        composeRule.setContent {
            CompositionLocalProvider(LocalApostropheReturnTaps provides taps) {
                DictusTheme {
                    KeyboardScreen(
                        onCommitText = { pressed += it },
                        onDeleteBackward = {},
                        onSendReturn = { pressed += "⏎" },
                        onFrenchAdaptiveKey = { pressed += "'" },
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** The drawn key that holds the node of [label]: the node's parent, the key's box. */
    private fun keyBounds(label: String, byDescription: Boolean = false): Rect {
        val node = if (byDescription) {
            composeRule.onNodeWithContentDescription(label, useUnmergedTree = true)
        } else {
            composeRule.onNodeWithText(label, useUnmergedTree = true)
        }
        return node.fetchSemanticsNode().parent!!.boundsInRoot
    }

    /** A point on Return, under the apostrophe's column, [below] px under Return's drawn top. */
    private fun borderTap(below: Float): Offset {
        val apostrophe = keyBounds("'")
        val returnKey = keyBounds(ReturnKeyStyle.NEWLINE.label(SupportedLanguage.FRENCH), byDescription = true)
        return Offset((maxOf(apostrophe.left, returnKey.left) + apostrophe.right) / 2, returnKey.top + below)
    }

    private fun tap(point: Offset) {
        composeRule.onRoot().performTouchInput {
            down(point)
            up()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `a tap at the top of Return under the apostrophe types the apostrophe after c`() {
        setKeyboard(withRule = true)
        tap(borderTap(below = 2f))
        assertEquals(listOf("'"), pressed)
    }

    @Test
    fun `the same tap types Return after bonjour`() {
        setKeyboard(withRule = true)
        textBeforeCursor = "bonjour"
        tap(borderTap(below = 2f))
        assertEquals(listOf("⏎"), pressed)
    }

    @Test
    fun `the middle of Return stays Return after c`() {
        setKeyboard(withRule = true)
        val returnKey = keyBounds(ReturnKeyStyle.NEWLINE.label(SupportedLanguage.FRENCH), byDescription = true)
        tap(returnKey.center)
        assertEquals(listOf("⏎"), pressed)
    }

    @Test
    fun `without the switch the tap at the border types Return after c`() {
        setKeyboard(withRule = false)
        tap(borderTap(below = 2f))
        assertEquals(listOf("⏎"), pressed)
    }
}
