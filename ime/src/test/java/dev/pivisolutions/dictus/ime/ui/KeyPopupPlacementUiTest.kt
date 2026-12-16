package dev.pivisolutions.dictus.ime.ui

import android.view.WindowManager
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import kotlin.math.roundToInt

/**
 * The preview bubble and the accent strip of a held « e » sit the same distance in dp above the
 * key at every screen density (#311 row 13): their bottom is the two key margins (4 dp) above the
 * key's top, as iOS draws its key popup.
 */
@RunWith(RobolectricTestRunner::class)
class KeyPopupPlacementUiTest {
    @get:Rule val composeRule = createComposeRule()

    private fun pressE() {
        composeRule.setContent {
            DictusTheme {
                KeyboardScreen(onCommitText = {}, onDeleteBackward = {}, onSendReturn = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("e", useUnmergedTree = true).performTouchInput { down(center) }
        composeRule.waitForIdle()
    }

    private val density get() = composeRule.density.density

    /**
     * The gap in dp between the bottom of the popup window, [popupHeightPx] tall, and the top of
     * the held key. Read from the popup's window parameters: Robolectric does not move a popup's
     * content to its window position, so the content's own bounds start at y = 0.
     */
    private fun gapAboveKeyDp(popupHeightPx: Float): Float {
        val keyTop = composeRule.onAllNodes(SemanticsMatcher.expectValue(KeyPressedSemantics, true))
            .fetchSemanticsNodes().single().positionInWindow.y
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        val popup = ReflectionHelpers.getField<List<WindowManager.LayoutParams>>(global, "mParams")
            .last { it.type == WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL }
        return (keyTop - (popup.y + popupHeightPx)) / density
    }

    /** The held key's row: the drawn key and its two vertical margins. */
    private fun rowHeightDp(): Float =
        composeRule.onAllNodes(SemanticsMatcher.expectValue(KeyPressedSemantics, true))
            .fetchSemanticsNodes().single().size.height / density + 2 * KEY_VERTICAL_PADDING.value

    private fun previewGapDp(): Float {
        pressE()
        return gapAboveKeyDp(keyPopupHeight(rowHeightDp().dp).value * density)
    }

    private fun accentStripGapDp(): Float {
        pressE()
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
        // The strip is an accent cell and its two insets tall.
        val cell = composeRule.onNodeWithText("é").fetchSemanticsNode().size.height.toFloat()
        return gapAboveKeyDp(cell + 2 * KEY_POPUP_INSET.value * density)
    }

    @Test
    @Config(qualifiers = "mdpi")
    fun `preview bubble sits 4 dp above the key at mdpi`() {
        assertEquals(4f, previewGapDp(), 1f)
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    fun `preview bubble sits 4 dp above the key at xxhdpi`() {
        assertEquals(4f, previewGapDp(), 1f)
    }

    @Test
    @Config(qualifiers = "mdpi")
    fun `accent strip sits 4 dp above the key at mdpi`() {
        assertEquals(4f, accentStripGapDp(), 1f)
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    fun `accent strip sits 4 dp above the key at xxhdpi`() {
        assertEquals(4f, accentStripGapDp(), 1f)
    }

    /** The bottom of the open popup window, in px, from its measured content. */
    private fun popupBottomPx(): Int {
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        val popup = ReflectionHelpers.getField<List<WindowManager.LayoutParams>>(global, "mParams")
            .last { it.type == WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL }
        return popup.y + composeRule.onAllNodes(isRoot()).fetchSemanticsNodes().last().size.height
    }

    // At 420 dpi a 12 dp inset is 31.5 px: the popups are placed by their measured height (#554).
    @Test
    @Config(qualifiers = "w393dp-h830dp-420dpi")
    fun `preview and accent strip end exactly two key margins above the key at 420 dpi`() {
        pressE()
        val keyTop = composeRule.onAllNodes(SemanticsMatcher.expectValue(KeyPressedSemantics, true))
            .fetchSemanticsNodes().single().positionInWindow.y.roundToInt()
        val gap = (KEY_VERTICAL_PADDING * 2).value * density
        assertEquals("preview", keyTop - gap.roundToInt(), popupBottomPx())
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
        assertEquals("accent strip", keyTop - gap.roundToInt(), popupBottomPx())
    }
}
