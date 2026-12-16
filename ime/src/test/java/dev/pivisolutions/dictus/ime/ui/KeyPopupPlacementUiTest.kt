package dev.pivisolutions.dictus.ime.ui

import android.view.WindowManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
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
 * key at every screen density (#311 row 13): their bottom is the two key margins above the key's
 * top, as iOS draws its key popup. The margins are iOS's (#552): 5.5 dp upright, so 11 dp, and
 * 4 dp turned, so 8 dp; the drawn key is its row less both.
 */
@RunWith(RobolectricTestRunner::class)
class KeyPopupPlacementUiTest {
    @get:Rule val composeRule = createComposeRule()

    private var sizing = keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f)

    private fun pressE() {
        composeRule.setContent {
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

    private val density get() = composeRule.density.density

    /**
     * The gap in dp between the bottom of the popup window, [popupHeightPx] tall, and the top of
     * the held key. Read from the popup's window parameters: Robolectric does not move a popup's
     * content to its window position, so the content's own bounds start at y = 0.
     */
    private fun heldKey() = composeRule.onAllNodes(SemanticsMatcher.expectValue(KeyPressedSemantics, true))
        .fetchSemanticsNodes().single()

    private fun gapAboveKeyDp(popupHeightPx: Float): Float = gapAboveKeyPx(popupHeightPx) / density

    /** As [gapAboveKeyDp], in px. */
    private fun gapAboveKeyPx(popupHeightPx: Float): Float {
        val keyTop = heldKey().positionInWindow.y
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        val popup = ReflectionHelpers.getField<List<WindowManager.LayoutParams>>(global, "mParams")
            .last { it.type == WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL }
        return keyTop - (popup.y + popupHeightPx)
    }

    private fun previewGapDp(): Float {
        pressE()
        return gapAboveKeyDp(keyPopupHeight(sizing.rowHeight).value * density)
    }

    /** The strip is an accent cell and its two insets tall (#554). */
    private fun accentStripHeightPx(): Float =
        composeRule.onNodeWithText("é").fetchSemanticsNode().size.height + 2 * KEY_POPUP_INSET.value * density

    private fun accentStripGapDp(): Float {
        pressE()
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
        return gapAboveKeyDp(accentStripHeightPx())
    }

    @Test
    @Config(qualifiers = "mdpi")
    fun `preview bubble sits 11 dp above the key at mdpi`() {
        assertEquals(11f, previewGapDp(), 1f)
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    fun `preview bubble sits 11 dp above the key at xxhdpi`() {
        assertEquals(11f, previewGapDp(), 1f)
    }

    @Test
    @Config(qualifiers = "mdpi")
    fun `accent strip sits 11 dp above the key at mdpi`() {
        assertEquals(11f, accentStripGapDp(), 1f)
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    fun `accent strip sits 11 dp above the key at xxhdpi`() {
        assertEquals(11f, accentStripGapDp(), 1f)
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    fun `turned, the preview bubble and the accent strip sit 8 dp above the key`() {
        sizing = keyboardSizing(screenWidthDp = 830f, screenHeightDp = 393f, fontScale = 1f)
        assertEquals(8f, previewGapDp(), 1f)
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
        assertEquals(8f, gapAboveKeyDp(accentStripHeightPx()), 1f)
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    fun `upright, the drawn key is its row less 5,5 dp a side`() {
        pressE()
        assertEquals(sizing.rowHeightDp - 11f, heldKey().size.height / density, 1f)
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    fun `turned, the drawn key is its row less 4 dp a side`() {
        sizing = keyboardSizing(screenWidthDp = 830f, screenHeightDp = 393f, fontScale = 1f)
        pressE()
        assertEquals(sizing.rowHeightDp - 8f, heldKey().size.height / density, 1f)
    }

    // The popup's bottom is level with the bottom of the keys one row up, to the px: at mdpi each
    // 5.5 dp margin is drawn 6 px, so 12 px, not 11 dp rounded as one length (#558 review).
    @Test
    @Config(qualifiers = "mdpi")
    fun `at mdpi the preview bubble ends exactly two drawn margins above the key`() {
        pressE()
        assertEquals(12f, gapAboveKeyPx(keyPopupHeight(sizing.rowHeight).value * density), 0f)
    }

    @Test
    @Config(qualifiers = "mdpi")
    fun `at mdpi the accent strip ends exactly two drawn margins above the key`() {
        pressE()
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
        assertEquals(12f, gapAboveKeyPx(accentStripHeightPx()), 0f)
    }

    /** The bottom of the open popup window, in px, from its measured content. */
    private fun popupBottomPx(): Int {
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        val popup = ReflectionHelpers.getField<List<WindowManager.LayoutParams>>(global, "mParams")
            .last { it.type == WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL }
        return popup.y + composeRule.onAllNodes(isRoot()).fetchSemanticsNodes().last().size.height
    }

    // At 420 dpi a 12 dp inset is 31.5 px: the popups are placed by their measured height (#554),
    // two key margins of 5.5 dp each drawn 14 px (#552) above the key.
    @Test
    @Config(qualifiers = "w393dp-h830dp-420dpi")
    fun `preview and accent strip end exactly two key margins above the key at 420 dpi`() {
        pressE()
        val keyTop = composeRule.onAllNodes(SemanticsMatcher.expectValue(KeyPressedSemantics, true))
            .fetchSemanticsNodes().single().positionInWindow.y.roundToInt()
        val gap = 2 * (sizing.keyVerticalMarginDp * density).roundToInt()
        assertEquals("preview", keyTop - gap, popupBottomPx())
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
        assertEquals("accent strip", keyTop - gap, popupBottomPx())
    }
}
