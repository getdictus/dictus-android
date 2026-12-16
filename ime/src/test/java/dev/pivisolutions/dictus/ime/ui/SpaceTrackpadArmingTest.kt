package dev.pivisolutions.dictus.ime.ui

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.center
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.model.KeyDefinition
import dev.pivisolutions.dictus.ime.model.KeyType
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The space bar arms the trackpad as iOS does (#311 row 2, `TrackpadCursor.startsTrackpad`):
 * held 350 ms, having slid no more than 10 dp from touch-down. A touch that slid further is a
 * tap and types its space on lift.
 */
@RunWith(RobolectricTestRunner::class)
class SpaceTrackpadArmingTest {
    @get:Rule val composeRule = createComposeRule()

    private var commits = 0
    private val activeStates = mutableListOf<Boolean>()

    @Before
    fun setUp() {
        // The test owns the clock: a hold lasts exactly what it says, not rounded to frames.
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            DictusTheme {
                KeyButton(
                    key = KeyDefinition(label = "space", type = KeyType.SPACE, widthMultiplier = 4f),
                    isShifted = false,
                    onPress = { commits++ },
                    onTrackpadActiveChange = activeStates::add,
                    // Wide as a real space bar, so a 12 dp slide stays on the key.
                    modifier = Modifier.width(200.dp).testTag(KEY_TAG),
                )
            }
        }
    }

    @Test
    fun `a still hold of 340 ms does not arm the trackpad`() {
        down()
        hold(340L)
        assertEquals(emptyList<Boolean>(), activeStates)
        up()
        composeRule.runOnIdle { assertEquals(1, commits) }
    }

    @Test
    fun `a still hold of 360 ms arms the trackpad`() {
        down()
        hold(360L)
        assertEquals(listOf(true), activeStates)
        up()
        composeRule.runOnIdle {
            assertEquals(listOf(true, false), activeStates)
            assertEquals(0, commits)
        }
    }

    @Test
    fun `a slide of 12 dp before the hold stays a tap and types one space`() {
        down()
        hold(200L)
        moveBy(12f)
        hold(200L)
        assertEquals(emptyList<Boolean>(), activeStates)
        up()
        composeRule.runOnIdle {
            assertEquals(emptyList<Boolean>(), activeStates)
            assertEquals(1, commits)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `a 12 dp sample batched into a move that ends at 8 dp still cancels the hold`() {
        down()
        hold(200L)
        val (px8, px12) = with(composeRule.density) { 8.dp.toPx() to 12.dp.toPx() }
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput {
            updatePointerTo(0, center + Offset(px8, 0f))
            moveWithHistory(listOf(-8L), listOf(center + Offset(px12, 0f)))
        }
        composeRule.waitForIdle()
        hold(200L)
        assertEquals(emptyList<Boolean>(), activeStates)
        up()
        composeRule.runOnIdle {
            assertEquals(emptyList<Boolean>(), activeStates)
            assertEquals(1, commits)
        }
    }

    @Test
    fun `a slide of 8 dp before the hold still arms the trackpad`() {
        down()
        hold(200L)
        moveBy(8f)
        hold(160L)
        assertEquals(listOf(true), activeStates)
        up()
        composeRule.runOnIdle {
            assertEquals(listOf(true, false), activeStates)
            assertEquals(0, commits)
        }
    }

    private fun down() {
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { down(center) }
    }

    private fun hold(millis: Long) {
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { advanceEventTime(millis) }
        composeRule.mainClock.advanceTimeBy(millis, ignoreFrameDuration = true)
        composeRule.waitForIdle()
    }

    private fun moveBy(dpX: Float) {
        val px = with(composeRule.density) { dpX.dp.toPx() }
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { moveTo(center + Offset(px, 0f)) }
        composeRule.waitForIdle()
    }

    private fun up() {
        composeRule.onNodeWithTag(KEY_TAG).performTouchInput { up() }
        composeRule.waitForIdle()
    }

    private companion object {
        const val KEY_TAG = "space-arming-key"
    }
}
