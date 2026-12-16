package dev.pivisolutions.dictus.ime.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The emoji search's mini keyboard keeps develop's key margin (#552): its keys have no touch area
 * past their drawing (`KeyTouchArea.NONE`), so the letter rows' 5.5 dp margin would shrink what
 * they answer to. In the Pixel 4's 216 dp key area the picker squeezes the space bar's cell to
 * about 23 dp: drawn 2 dp in, the key reaches 9.5 dp each side of its centre; 5.5 dp in, only 6.
 * A tap 8 dp above or below the centre types a space.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h829dp-440dpi")
class EmojiSearchKeyTouchTest {
    @get:Rule val composeRule = createComposeRule()

    private fun openSearch() {
        composeRule.setContent {
            DictusTheme {
                EmojiPickerScreen(
                    onEmojiSelected = {},
                    onReturnToKeyboard = {},
                    onDeleteBackward = {},
                    keyboardLayout = "azerty",
                    languageCode = "fr",
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Search emoji").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Search Emoji").assertExists()
    }

    private fun tapSpace(dyDp: Float) {
        composeRule.onNodeWithText("space", useUnmergedTree = true).performTouchInput {
            click(Offset(centerX, centerY + dyDp.dp.toPx()))
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `a tap 8 dp above the space bar's centre types a space`() {
        openSearch()
        tapSpace(-8f)
        // A space in the search text replaces the placeholder.
        composeRule.onNodeWithText("Search Emoji").assertDoesNotExist()
    }

    @Test
    fun `a tap 8 dp below the space bar's centre types a space`() {
        openSearch()
        tapSpace(8f)
        composeRule.onNodeWithText("Search Emoji").assertDoesNotExist()
    }
}
