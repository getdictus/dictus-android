package dev.pivisolutions.dictus.ime.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A letter held until its accents show, then released without picking one, is typed (#443, the
 * Android side of getdictus/dictus-ios#1097). French AZERTY, whole keyboard: « e » opens
 * é è ê ë ę ė ē centred on the key, so « ë » sits right above it.
 */
@RunWith(RobolectricTestRunner::class)
class HeldLetterReleaseTest {
    @get:Rule val composeRule = createComposeRule()

    private val committed = mutableListOf<String>()
    private val rowPx = keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f).rowHeight

    private fun holdE() {
        composeRule.setContent {
            DictusTheme {
                KeyboardScreen(onCommitText = { committed += it }, onDeleteBackward = {}, onSendReturn = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("e", useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(700L)
        }
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
        // The accent strip is open.
        composeRule.onAllNodesWithText("é").assertCountEquals(1)
    }

    /** Moves the held finger by [rows] row pitches down and [keys] key widths right, then lifts it. */
    private fun releaseAfter(rows: Float, keys: Float = 0f) {
        composeRule.onNodeWithText("e", useUnmergedTree = true).performTouchInput {
            val pitch = rowPx.toPx()
            moveBy(Offset(keys * 0.9f * pitch, rows * pitch))
            up()
        }
        composeRule.waitForIdle()
    }

    private fun typed() = composeRule.runOnIdle { committed.toList() }

    @Test
    fun `a letter held past its accents and released in place is typed`() {
        holdE()
        releaseAfter(rows = 0f)
        assertEquals(listOf("e"), typed())
    }

    @Test
    fun `a letter held past its accents and released lower on its key is typed`() {
        holdE()
        releaseAfter(rows = 0.3f)
        assertEquals(listOf("e"), typed())
    }

    @Test
    fun `a letter held past its accents and released two rows lower is typed`() {
        holdE()
        releaseAfter(rows = 2f)
        assertEquals(listOf("e"), typed())
    }

    @Test
    fun `the accent right above the key is still picked by sliding up onto it`() {
        holdE()
        releaseAfter(rows = -1f)
        assertEquals(listOf("ë"), typed())
    }

    @Test
    fun `an accent is still picked by sliding along the key row`() {
        holdE()
        releaseAfter(rows = 0f, keys = -2f)
        assertEquals(listOf("è"), typed())
    }
}
