package dev.pivisolutions.dictus.ime.ui

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.center
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.haptics.HapticHelper
import dev.pivisolutions.dictus.ime.model.KeyDefinition
import dev.pivisolutions.dictus.ime.model.KeyType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The space-bar trackpad asks for no haptic when it arms nor while the cursor moves, as iOS
 * (#311 row 7): the spacebar hold in `KeyboardView` starts the trackpad without feedback and
 * `DictusKeyboardBridge.didMoveCursor` fires none, after the space bar's own touch-down tick.
 */
@RunWith(RobolectricTestRunner::class)
class SpaceTrackpadHapticTest {
    @get:Rule val composeRule = createComposeRule()

    private val view = HapticRecordingView(ApplicationProvider.getApplicationContext())
    private val moves = mutableListOf<Int>()
    private val activeStates = mutableListOf<Boolean>()

    @After
    fun restoreHaptics() {
        HapticHelper.isEnabled = true
    }

    @Test
    fun `arming the trackpad asks for no haptic after the touch-down tick`() {
        armTrackpad()

        composeRule.runOnIdle {
            assertEquals(listOf(true), activeStates)
            assertEquals(TOUCH_DOWN_HAPTICS, view.haptics)
        }
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { up() }
        composeRule.runOnIdle { assertEquals(TOUCH_DOWN_HAPTICS, view.haptics) }
    }

    @Test
    fun `a quick tap asks for one tick`() {
        setKey()
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { click(center) }

        composeRule.runOnIdle {
            assertEquals(emptyList<Boolean>(), activeStates)
            assertEquals(TOUCH_DOWN_HAPTICS, view.haptics)
        }
    }

    @Test
    fun `a move of three steps in one pointer event asks for no haptic`() {
        armTrackpad()
        val armed = view.haptics.toList()
        assertEquals(TOUCH_DOWN_HAPTICS, armed)

        // 8 dp per step at density 1: 28 px is three steps in a single event.
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { moveTo(center + Offset(28f, 0f)) }

        composeRule.runOnIdle {
            assertEquals(listOf(3), moves)
            assertEquals(armed, view.haptics)
        }
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { up() }
    }

    @Test
    fun `a move under one step asks for no haptic`() {
        armTrackpad()
        val armed = view.haptics.toList()

        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { moveTo(center + Offset(4f, 0f)) }

        composeRule.runOnIdle {
            assertEquals(emptyList<Int>(), moves)
            assertEquals(armed, view.haptics)
        }
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { up() }
    }

    @Test
    fun `haptics off asks for no haptic during the whole trackpad gesture`() {
        HapticHelper.isEnabled = false
        armTrackpad()

        composeRule.onNodeWithTag(KEY_TAG).performTouchInput {
            moveTo(center + Offset(28f, 0f))
            up()
        }

        composeRule.runOnIdle {
            assertEquals(listOf(3), moves)
            assertEquals(emptyList<Int>(), view.haptics)
        }
    }

    /** Holds the space bar past the 350 ms arming delay. */
    private fun armTrackpad() {
        setKey()
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput {
            down(center)
            advanceEventTime(360L)
        }
        composeRule.mainClock.advanceTimeBy(360L)
        composeRule.waitForIdle()
    }

    private fun setKey() {
        composeRule.setContent {
            CompositionLocalProvider(LocalView provides view) {
                DictusTheme {
                    KeyButton(
                        key = KeyDefinition(label = "space", type = KeyType.SPACE, widthMultiplier = 4f),
                        isShifted = false,
                        onPress = {},
                        onTrackpadMove = moves::add,
                        onTrackpadActiveChange = activeStates::add,
                        modifier = Modifier.testTag(KEY_TAG),
                    )
                }
            }
        }
    }

    /** Records every haptic the key asks of its view, instead of buzzing. */
    private class HapticRecordingView(context: Context) : View(context) {
        val haptics = mutableListOf<Int>()

        override fun performHapticFeedback(feedbackConstant: Int): Boolean {
            haptics += feedbackConstant
            return true
        }
    }

    private companion object {
        const val KEY_TAG = "trackpad-haptic-key"
        val TOUCH_DOWN_HAPTICS = listOf(HapticFeedbackConstants.KEYBOARD_TAP)
    }
}
