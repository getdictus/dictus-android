package dev.pivisolutions.dictus.ime.ui

import android.view.WindowManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * The preview bubble and the accent strip of a row's end keys stay on screen (#554), also in a
 * right-to-left layout, where Compose's Popup mirrors its x offset and the rows are mirrored.
 */
@RunWith(RobolectricTestRunner::class)
class KeyPopupScreenEdgeUiTest {
    @get:Rule val composeRule = createComposeRule()

    private fun hold(key: String, direction: LayoutDirection, accents: Boolean) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                DictusTheme {
                    KeyboardScreen(onCommitText = {}, onDeleteBackward = {}, onSendReturn = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(key, useUnmergedTree = true).performTouchInput { down(center) }
        composeRule.waitForIdle()
        if (accents) {
            composeRule.mainClock.advanceTimeBy(700L)
            composeRule.waitForIdle()
        }
    }

    /** The open popup's left and right edges in px, from its window parameters and content. */
    private fun popupSpan(): Pair<Int, Int> {
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        val popup = ReflectionHelpers.getField<List<WindowManager.LayoutParams>>(global, "mParams")
            .last { it.type == WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL }
        val width = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes().last().size.width
        return popup.x to popup.x + width
    }

    private fun assertOnScreen(key: String, direction: LayoutDirection, accents: Boolean) {
        hold(key, direction, accents)
        val screenWidth = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes().first().size.width
        val (left, right) = popupSpan()
        assertTrue("$key $direction accents=$accents: $left..$right in 0..$screenWidth", left >= 0 && right <= screenWidth)
    }

    @Test fun `preview of the first key stays on screen, left to right`() = assertOnScreen("a", LayoutDirection.Ltr, false)

    @Test fun `preview of the last key stays on screen, left to right`() = assertOnScreen("p", LayoutDirection.Ltr, false)

    @Test fun `preview of the first key stays on screen, right to left`() = assertOnScreen("a", LayoutDirection.Rtl, false)

    @Test fun `preview of the last key stays on screen, right to left`() = assertOnScreen("p", LayoutDirection.Rtl, false)

    @Test fun `accent strip of the first key stays on screen, right to left`() = assertOnScreen("a", LayoutDirection.Rtl, true)

    @Test fun `accent strip of the last key stays on screen, right to left`() = assertOnScreen("u", LayoutDirection.Rtl, true)

    // 420 dpi: the preview's nominal width is fractional in px; it is placed by its measured one.
    @Test @Config(qualifiers = "w393dp-h830dp-420dpi")
    fun `preview of the first key stays on screen at 420 dpi`() = assertOnScreen("a", LayoutDirection.Ltr, false)

    @Test @Config(qualifiers = "w393dp-h830dp-420dpi")
    fun `preview of the last key stays on screen at 420 dpi`() = assertOnScreen("p", LayoutDirection.Ltr, false)
}
