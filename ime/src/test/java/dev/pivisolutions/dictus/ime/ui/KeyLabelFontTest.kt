package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.core.theme.DmSans
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The font the keys are drawn in (#135, #501): every digit in the system font, on the number row
 * and the 123 page, on the key and in its bubble; letters, symbols and page keys in DM Sans.
 */
@RunWith(RobolectricTestRunner::class)
class KeyLabelFontTest {
    @get:Rule val composeRule = createComposeRule()

    private fun keyboard(numberRow: Boolean) = composeRule.setContent {
        val sizing = keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f, numberRow = numberRow)
        CompositionLocalProvider(LocalKeyboardSizing provides sizing) {
            DictusTheme { KeyboardScreen({}, {}, onSendReturn = {}) }
        }
    }

    private fun openNumbersPage() {
        composeRule.onNodeWithText("123", useUnmergedTree = true).performTouchInput { click() }
        composeRule.waitForIdle()
    }

    /** The font a label was laid out with, as Compose resolved it. */
    private fun fontOf(label: String, index: Int = 0): FontFamily? {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onAllNodesWithText(label)[index].fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single().layoutInput.style.fontFamily
    }

    /** Holds [label]'s key down and returns the fonts of every node then showing it: the key and its bubble. */
    private fun fontsWhileHeld(label: String, index: Int = 0): List<FontFamily?> {
        composeRule.onAllNodesWithText(label, useUnmergedTree = true)[index].performTouchInput { down(center) }
        composeRule.waitForIdle()
        val nodes = composeRule.onAllNodesWithText(label).fetchSemanticsNodes()
        return nodes.indices.map { fontOf(label, it) }
    }

    @Test fun `with the number row a held digit's bubble is in the system font too`() {
        keyboard(numberRow = true)

        val fonts = fontsWhileHeld("0")
        assertEquals("the key and its bubble", 2, fonts.size)
        fonts.forEach { assertEquals(FontFamily.Default, it) }
    }

    @Test fun `a held letter's bubble keeps DM Sans with the number row on`() {
        keyboard(numberRow = true)

        val fonts = fontsWhileHeld("a")
        assertEquals("the key and its bubble", 2, fonts.size)
        fonts.forEach { assertEquals(DmSans, it) }
    }

    @Test fun `on the 123 page a held digit's bubble is in the system font`() {
        keyboard(numberRow = false)
        openNumbersPage()

        val fonts = fontsWhileHeld("0")
        assertEquals("the key and its bubble", 2, fonts.size)
        fonts.forEach { assertEquals(FontFamily.Default, it) }
    }

    @Test fun `on the 123 page a held symbol's bubble keeps DM Sans`() {
        keyboard(numberRow = false)
        openNumbersPage()

        val fonts = fontsWhileHeld("@")
        assertEquals("the key and its bubble", 2, fonts.size)
        fonts.forEach { assertEquals(DmSans, it) }
    }

    @Test fun `with the number row its digits are in the system font and the letters in DM Sans`() {
        keyboard(numberRow = true)

        for (digit in listOf("1", "5", "0")) assertEquals(digit, FontFamily.Default, fontOf(digit))
        assertEquals("a", DmSans, fontOf("a"))
        assertEquals("123", DmSans, fontOf("123"))
    }

    @Test fun `the 123 page draws its digits in the system font and its symbols in DM Sans`() {
        keyboard(numberRow = false)
        openNumbersPage()

        for (digit in listOf("1", "5", "0")) assertEquals(digit, FontFamily.Default, fontOf(digit))
        for (label in listOf("@", "-", "#+=", "ABC")) assertEquals(label, DmSans, fontOf(label))
    }

    @Test fun `with the number row off every key keeps DM Sans`() {
        keyboard(numberRow = false)

        for (label in listOf("a", "z", "m", "123")) assertEquals(label, DmSans, fontOf(label))
    }

    @Test fun `a digit is in the system font and a letter in DM Sans`() {
        for (digit in '0'..'9') assertEquals("$digit", FontFamily.Default, keyLabelFontFamily("$digit"))
        for (label in listOf("O", "o", "a", "l", "I", "@", "€", "123", "#+=", "")) {
            assertNull(label, keyLabelFontFamily(label))
        }
    }

    @Test fun `an accent strip draws a digit in the system font and a letter in DM Sans`() {
        composeRule.setContent {
            DictusTheme { AccentPopup(listOf("0", "é"), highlightedIndex = null, cellWidth = 40.dp, cellHeight = 24.dp, onAccentSelected = {}) }
        }

        assertEquals(FontFamily.Default, fontOf("0"))
        assertEquals(DmSans, fontOf("é"))
    }
}
