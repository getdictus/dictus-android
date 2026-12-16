package dev.pivisolutions.dictus.ime.ui

import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.center
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.haptics.HapticHelper
import dev.pivisolutions.dictus.ime.model.KeyDefinition
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Holding a letter until its accent strip opens is felt, as on iOS (`KeyboardView.longpress(
 * didCreateOverlayContentView:)`), and moving between accents is not, as on iOS (#311).
 */
@RunWith(RobolectricTestRunner::class)
class AccentStripHapticUiTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val played = mutableListOf<Int>()
    private val picked = mutableListOf<String>()
    private val accents = listOf("é", "è", "ê", "ë")
    private val liveAccents = mutableStateOf<List<String>?>(accents)

    @Before
    fun showKey() {
        // The key plays its haptics on this view, attached to the window so the strip can open.
        val view = object : View(composeRule.activity) {
            override fun performHapticFeedback(feedbackConstant: Int): Boolean {
                played += feedbackConstant
                return true
            }
        }
        composeRule.setContent {
            // The strip's own hit test (#542), so the slide picks the accent drawn under the finger.
            CompositionLocalProvider(LocalView provides view, LocalAccentStripHitTest provides true) {
                DictusTheme {
                    KeyButton(
                        key = KeyDefinition(label = "e"),
                        isShifted = false,
                        onPress = {},
                        accentChars = liveAccents.value,
                        onAccentSelected = { picked += it },
                        modifier = Modifier.testTag(KEY_TAG),
                    )
                }
            }
        }
        composeRule.runOnUiThread {
            composeRule.activity.addContentView(view, ViewGroup.LayoutParams(0, 0))
        }
        composeRule.waitForIdle()
    }

    @After
    fun restoreSetting() {
        HapticHelper.isEnabled = true
    }

    private fun holdUntilStripOpens() {
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput {
            down(center)
            advanceEventTime(450L)
        }
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()
    }

    /** Slides from the key across the first three accents, in small moves, then lifts on « ê ». */
    private fun slideAcrossThreeAccentsAndLift() {
        val key = composeRule.onNodeWithTag(KEY_TAG).fetchSemanticsNode().positionOnScreen
        val targets = accents.take(3).map { accent ->
            val cell = composeRule.onNodeWithText(accent).fetchSemanticsNode()
            cell.positionOnScreen + Offset(cell.size.width / 2f, cell.size.height / 2f) - key
        }
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput {
            var from = center
            for (target in targets) {
                for (step in 1..4) moveTo(from + (target - from) * (step / 4f))
                from = target
            }
            up()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `opening the accent strip plays one long-press haptic`() {
        holdUntilStripOpens()

        composeRule.runOnIdle {
            assertEquals(listOf(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.LONG_PRESS), played)
        }
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { up() }
    }

    @Test
    fun `sliding across three accents plays no further haptic, as on iOS`() {
        holdUntilStripOpens()
        slideAcrossThreeAccentsAndLift()

        composeRule.runOnIdle {
            assertEquals(listOf("ê"), picked)
            assertEquals(listOf(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.LONG_PRESS), played)
        }
    }

    @Test
    fun `a tap plays no long-press haptic`() {
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput {
            down(center)
            up()
        }
        composeRule.mainClock.advanceTimeBy(450L)

        composeRule.runOnIdle { assertEquals(listOf(HapticFeedbackConstants.KEYBOARD_TAP), played) }
    }

    @Test
    fun `accents emptied during the hold open no strip and play no long-press haptic`() {
        // The French adaptive key loses its variants when the editor selects text mid-hold.
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { down(center) }
        composeRule.runOnIdle { liveAccents.value = null }
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { advanceEventTime(450L) }
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(accents.first()).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(listOf(HapticFeedbackConstants.KEYBOARD_TAP), played) }
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { up() }
    }

    @Test
    fun `haptics off plays nothing when the strip opens or the finger slides`() {
        HapticHelper.isEnabled = false

        holdUntilStripOpens()
        slideAcrossThreeAccentsAndLift()

        composeRule.runOnIdle {
            assertEquals(listOf("ê"), picked)
            assertEquals(emptyList<Int>(), played)
        }
    }

    private companion object {
        const val KEY_TAG = "accent-haptic-key"
    }
}
