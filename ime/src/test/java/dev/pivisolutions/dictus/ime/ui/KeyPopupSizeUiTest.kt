package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The preview bubble and the accent strip of a held « e » take their height from the keyboard's
 * rows (#554), as iOS: an option is 60 % of the row less two 12 dp insets, at least 24 dp, and
 * the bubble adds the insets around it. The preview is the key cell plus the insets wide.
 */
@RunWith(RobolectricTestRunner::class)
class KeyPopupSizeUiTest {
    @get:Rule val composeRule = createComposeRule()

    private val density get() = composeRule.density.density

    private fun pressE(rowHeightDp: Float?) {
        composeRule.setContent {
            val sizing = rowHeightDp?.let { KeyboardSizing(rowHeightDp = it, labelFontScale = 1f) }
                ?: LocalKeyboardSizing.current
            CompositionLocalProvider(LocalKeyboardSizing provides sizing) {
                DictusTheme {
                    KeyboardScreen(onCommitText = {}, onDeleteBackward = {}, onSendReturn = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("e", useUnmergedTree = true).performTouchInput { down(center) }
        composeRule.waitForIdle()
    }

    private fun openAccents() {
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
    }

    /** The open popup's window content, in dp. */
    private fun popupSizeDp(): Pair<Float, Float> {
        val size: IntSize = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes().last().size
        return size.width / density to size.height / density
    }

    /** The preview's bubble, without the tail that runs down onto the key (#553), in dp. */
    private fun previewBubbleSizeDp(): Pair<Float, Float> {
        val size: IntSize = composeRule.onNodeWithTag(KEY_PREVIEW_BUBBLE_TAG, useUnmergedTree = true).fetchSemanticsNode().size
        return size.width / density to size.height / density
    }

    private fun heldKeyWidthDp(): Float =
        composeRule.onAllNodes(SemanticsMatcher.expectValue(KeyPressedSemantics, true))
            .fetchSemanticsNodes().single().size.width / density

    @Test fun `preview bubble is 48 dp tall on a phone row, the key cell and insets wide`() {
        pressE(rowHeightDp = null)
        val (width, height) = previewBubbleSizeDp()
        assertEquals(48f, height, 1f)
        assertEquals(heldKeyWidthDp() + 6f + 24f, width, 1f)
    }

    @Test fun `preview bubble grows with a taller row`() {
        pressE(rowHeightDp = 100f)
        assertEquals(69.6f, previewBubbleSizeDp().second, 1f)
    }

    @Test fun `accent strip is one 24 dp option and its insets tall on a phone row`() {
        pressE(rowHeightDp = null)
        openAccents()
        assertEquals(24f, composeRule.onNodeWithText("é").fetchSemanticsNode().size.height / density, 1f)
        assertEquals(48f, popupSizeDp().second, 1f)
    }

    @Test fun `accent strip grows with a taller row`() {
        pressE(rowHeightDp = 100f)
        openAccents()
        assertEquals(45.6f, composeRule.onNodeWithText("é").fetchSemanticsNode().size.height / density, 1f)
        assertEquals(69.6f, popupSizeDp().second, 1f)
    }
}
