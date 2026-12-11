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
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.core.theme.DmSans
import dev.pivisolutions.dictus.ime.model.KeyDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The font the keys are drawn in (#135): the number row's digits in the system font, every other
 * key in the theme's DM Sans, as before.
 */
@RunWith(RobolectricTestRunner::class)
class NumberRowFontTest {
    @get:Rule val composeRule = createComposeRule()

    private fun keyboard(numberRow: Boolean) = composeRule.setContent {
        val sizing = keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f, numberRow = numberRow)
        CompositionLocalProvider(LocalKeyboardSizing provides sizing) {
            DictusTheme { KeyboardScreen({}, {}, onSendReturn = {}) }
        }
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

    @Test fun `on the 123 page a held digit's bubble keeps DM Sans with the number row on`() {
        keyboard(numberRow = true)
        composeRule.onNodeWithText("123", useUnmergedTree = true).performTouchInput { click() }
        composeRule.waitForIdle()

        val fonts = fontsWhileHeld("0")
        assertEquals("the key and its bubble", 2, fonts.size)
        fonts.forEach { assertEquals(DmSans, it) }
    }

    @Test fun `with the number row its digits are in the system font and the letters in DM Sans`() {
        keyboard(numberRow = true)

        for (digit in listOf("1", "5", "0")) assertEquals(digit, FontFamily.Default, fontOf(digit))
        assertEquals("a", DmSans, fontOf("a"))
        assertEquals("123", DmSans, fontOf("123"))
    }

    @Test fun `the 123 page keeps DM Sans with the number row on`() {
        keyboard(numberRow = true)
        composeRule.onNodeWithText("123", useUnmergedTree = true).performTouchInput { click() }
        composeRule.waitForIdle()

        for (digit in listOf("1", "0")) assertEquals(digit, DmSans, fontOf(digit))
        assertEquals("@", DmSans, fontOf("@"))
    }

    @Test fun `with the number row off every key keeps DM Sans`() {
        keyboard(numberRow = false)

        for (label in listOf("a", "z", "m", "123")) assertEquals(label, DmSans, fontOf(label))
    }

    @Test fun `only a key asking for the system font gets one`() {
        assertEquals(FontFamily.Default, keyLabelFontFamily(KeyDefinition("0", systemFont = true)))
        assertNull(keyLabelFontFamily(KeyDefinition("0")))
        assertNull(keyLabelFontFamily(KeyDefinition("A", output = "a")))
    }
}
