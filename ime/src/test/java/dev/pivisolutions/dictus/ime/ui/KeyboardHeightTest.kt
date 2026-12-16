package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The keyboard's total height never changes (#139), as iOS: grid + 52 (KeyboardViewController
 * computeKeyboardHeight), and no state touches the declared height (applyLayout, #166). The height
 * itself comes from [LocalKeyboardSizing] (#127): each test runs at the default (Pixel 4, portrait)
 * and at a phone in landscape.
 */
@RunWith(RobolectricTestRunner::class)
class KeyboardHeightTest {
    @get:Rule val composeRule = createComposeRule()

    private val landscape = keyboardSizing(screenWidthDp = 830f, screenHeightDp = 393f, fontScale = 1f)
    private var sizing = keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f)
    private val expected: Dp get() = sizing.totalHeight

    private fun content(body: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(LocalKeyboardSizing provides sizing) { DictusTheme { body() } }
    }

    private fun rootHeight(): Dp = composeRule.onRoot().getUnclippedBoundsInRoot().height

    private fun assertDp(message: String, expected: Dp, actual: Dp) =
        assertEquals(message, expected.value, actual.value, 0.5f)

    @Test fun `keys are the toolbar plus the key grid`() {
        content { KeyboardScreen({}, {}, onSendReturn = {}) }

        assertDp("keyboard", 52.dp + sizing.keyAreaHeight, rootHeight())
        // The bottom row's labels sit in the middle of the fourth row.
        val label = composeRule.onNodeWithText("123").getUnclippedBoundsInRoot()
        assertDp("fourth row centre", 52.dp + 2.dp + sizing.rowHeight * 3.5f, (label.top + label.bottom) / 2)
    }

    // #346: the old 264 dp key area held 196 dp of keys and left 68 dp of blank band under the
    // space row. Only the grid's 2 dp and the key's margin may sit below it; the IME adds the
    // navigation bar inset under the keyboard.
    @Test fun `the space row ends the keyboard`() {
        assertNoBandUnderSpaceRow()
    }

    @Test fun `in landscape the space row ends the keyboard`() {
        sizing = landscape
        assertNoBandUnderSpaceRow()
    }

    // The Pixel 4 report (#127): in landscape the old 316 dp left 77 dp of the screen to the app.
    @Test fun `in landscape every state shrinks to the same height`() {
        sizing = landscape
        content { KeyboardScreen({}, {}, onSendReturn = {}) }

        assertDp("keyboard", 216.dp, rootHeight())
    }

    @Test fun `in landscape recording fits the timer under a shorter waveform`() {
        sizing = landscape
        setRecording()

        assertDp("recording", 216.dp, rootHeight())
        composeRule.onNodeWithText("00:00").assertIsDisplayed()
    }

    @Test fun `in landscape transcribing keeps the keyboard height`() {
        sizing = landscape
        content { TranscribingScreen() }

        assertDp("transcribing", 216.dp, rootHeight())
    }

    // iOS KeyboardRootView: the emoji picker is the area below the toolbar.
    @Test fun `emoji keeps the keyboard height and the toolbar above it`() {
        content { KeyboardScreen({}, {}, onSendReturn = {}, isEmojiPickerOpen = true) }

        assertDp("emoji", expected, rootHeight())
        composeRule.onNodeWithContentDescription("Microphone").assertExists()
        composeRule.onNodeWithContentDescription("Keyboard menu").assertExists()
        composeRule.onNodeWithText("ABC").assertExists()
    }

    @Test fun `recording keeps the keyboard height`() {
        setRecording()

        assertDp("recording", expected, rootHeight())
    }

    @Test fun `transcribing keeps the keyboard height`() {
        content { TranscribingScreen() }

        assertDp("transcribing", expected, rootHeight())
    }

    // iOS RecordingOverlay.topBar: 10 + 36 + 6, so the pills do not move when recording starts.
    // Both bars put their pills 10dp from the top and 8dp from the sides, the mic's halo
    // counted on the right (#358).
    @Test fun `toolbar pills sit 10dp from the top and 8dp from the sides`() {
        content { KeyboardScreen({}, {}, onSendReturn = {}) }
        val width = composeRule.onRoot().getUnclippedBoundsInRoot().right

        val mic = bounds("Microphone")
        assertDp("mic top", 10.dp, mic.top)
        assertDp("mic height", 36.dp, mic.bottom - mic.top)
        assertDp("mic right", width - 8.dp - MIC_HALO_OUTSET, mic.right)
        // ☰'s node is its 44dp touch target, centred on the 36dp capsule.
        val menu = bounds("Keyboard menu")
        assertDp("menu centre", 28.dp, (menu.top + menu.bottom) / 2)
        assertDp("menu left", 8.dp, menu.left)
    }

    @Test fun `recording pills sit where the toolbar's menu and mic sit`() {
        setRecording()
        val width = composeRule.onRoot().getUnclippedBoundsInRoot().right

        val confirm = bounds("Finish dictation")
        assertDp("confirm top", 10.dp, confirm.top)
        assertDp("confirm height", 36.dp, confirm.bottom - confirm.top)
        assertDp("confirm right", width - 8.dp - MIC_HALO_OUTSET, confirm.right)
        val cancel = bounds("Cancel dictation")
        assertDp("cancel centre", 28.dp, (cancel.top + cancel.bottom) / 2)
        assertDp("cancel left", 8.dp, cancel.left)
    }

    // #135: the number row, asked for, adds a fifth row of the same height in portrait.
    @Test fun `the number row puts the digits above the letters and grows the keyboard by one row`() {
        sizing = keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f, numberRow = true)
        content { KeyboardScreen({}, {}, onSendReturn = {}) }

        assertDp("keyboard", 52.dp + sizing.rowHeight * 5 + 4.dp, rootHeight())
        val one = composeRule.onNodeWithText("1").getUnclippedBoundsInRoot()
        assertDp("digits in the first row", 52.dp + 2.dp + sizing.rowHeight * 0.5f, (one.top + one.bottom) / 2)
        val a = composeRule.onNodeWithText("a").getUnclippedBoundsInRoot()
        assertDp("letters one row lower", 52.dp + 2.dp + sizing.rowHeight * 1.5f, (a.top + a.bottom) / 2)
        assertNoBandUnderSpaceRow(alreadySet = true)
    }

    // iOS keeps the keyboard's height on 123: its four rows fill the five-row grid.
    @Test fun `with the number row the 123 page keeps the keyboard's height`() {
        sizing = keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f, numberRow = true)
        content { KeyboardScreen({}, {}, onSendReturn = {}) }
        composeRule.onNodeWithText("123", useUnmergedTree = true).performTouchInput { click() }
        composeRule.waitForIdle()

        assertDp("keyboard", expected, rootHeight())
        composeRule.onNodeWithText("#+=").assertExists()
        // Four rows of 66.25 dp each round to whole pixels, and so does the 5.5 dp key margin (6 px):
        // at this test's density of 1, up to 1.5 dp more under the space row than the grid's 2 dp
        // and the margin (under a pixel on a phone).
        val space = composeRule.onNodeWithText("espace").onParent().getUnclippedBoundsInRoot()
        val band = (rootHeight() - space.bottom).value
        val margin = 2f + sizing.keyVerticalMarginDp
        assertTrue("band under the space row $band", band in margin - 0.01f..margin + 1.5f + 0.01f)
    }

    @Test fun `in landscape the number row is not drawn`() {
        sizing = keyboardSizing(screenWidthDp = 830f, screenHeightDp = 393f, fontScale = 1f, numberRow = true)
        content { KeyboardScreen({}, {}, onSendReturn = {}) }

        assertDp("keyboard", 216.dp, rootHeight())
        composeRule.onNodeWithText("1").assertDoesNotExist()
    }

    @Test fun `with the number row off the letters page has no digits`() {
        content { KeyboardScreen({}, {}, onSendReturn = {}) }

        composeRule.onNodeWithText("1").assertDoesNotExist()
    }

    private fun setRecording() {
        content {
            RecordingScreen(
                elapsedMs = 0L,
                energy = emptyList(),
                onCancel = {},
                onConfirm = {},
                onSwitchKeyboard = {},
                onMicTap = {},
            )
        }
    }

    private fun assertNoBandUnderSpaceRow(alreadySet: Boolean = false) {
        if (!alreadySet) content { KeyboardScreen({}, {}, onSendReturn = {}) }

        // The label's parent is the key's visible capsule, inside its vertical margin (#552).
        val space = composeRule.onNodeWithText("espace").onParent().getUnclippedBoundsInRoot()
        assertDp("band under the space row", 2.dp + sizing.keyVerticalMargin, rootHeight() - space.bottom)
    }

    private fun bounds(description: String): DpRect =
        composeRule.onNodeWithContentDescription(description).getUnclippedBoundsInRoot()
}
