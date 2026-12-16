package dev.pivisolutions.dictus.ime.ui

import android.view.WindowManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.language.englishLanguageProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * The English « a » holds eleven accents, narrowed to fit a 360 px screen (#406). With the strip's
 * 12 dp insets (#554) the fitted width is fractional; each cell is drawn a whole number of px
 * wide. Read as laid out (`debug_accent_strip_hit_test`, #311), a finger just inside either edge
 * of a cell picks that cell. The default reading keeps #311's stale strip position until that
 * switch is decided. The strip, insets included, stays 4 px inside the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp-mdpi")
class AccentStripCellWidthUiTest {
    @get:Rule val composeRule = createComposeRule()

    private val committed = mutableListOf<String>()
    /** The open strip's outer left and right edges, in window px, each time it opened. */
    private val stripSpans = mutableListOf<Pair<Int, Int>>()
    private val accents = listOf("à", "á", "â", "ä", "ǎ", "æ", "ã", "å", "ā", "ă", "ą")

    /** Holds « a », slides to [at] cells from the drawn strip's left edge and lifts. */
    private fun holdSlideLift(at: Float): String {
        val before = composeRule.runOnIdle { committed.size }
        val key = composeRule.onNodeWithText("a", useUnmergedTree = true).fetchSemanticsNode().positionOnScreen
        composeRule.onNodeWithText("a", useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(700L)
        }
        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.waitForIdle()
        stripSpans += stripSpan()
        val first = composeRule.onNodeWithText(accents.first()).fetchSemanticsNode()
        val cell = first.size.width.toFloat()
        val target = Offset(first.positionOnScreen.x + at * cell, first.positionOnScreen.y + first.size.height / 2f)
        composeRule.onNodeWithText("a", useUnmergedTree = true).performTouchInput {
            val start = center
            val end = target - key
            for (step in 1..8) moveTo(start + (end - start) * (step / 8f))
            up()
        }
        composeRule.waitForIdle()
        return composeRule.runOnIdle { committed.drop(before).joinToString("") }
    }

    /** The popup window's left edge, from its window parameters, and its measured content width. */
    private fun stripSpan(): Pair<Int, Int> {
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        val popup = ReflectionHelpers.getField<List<WindowManager.LayoutParams>>(global, "mParams")
            .last { it.type == WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL }
        return popup.x to popup.x + composeRule.onAllNodes(isRoot()).fetchSemanticsNodes().last().size.width
    }

    @Test
    fun `a finger just inside either edge of a cell picks that cell`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAccentStripHitTest provides true) {
                DictusTheme {
                    KeyboardScreen(
                        onCommitText = { committed += it },
                        onDeleteBackward = {},
                        onSendReturn = {},
                        languageProfile = englishLanguageProfile,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val picks = accents.indices.flatMap { listOf(it + 0.05f, it + 0.95f) }.map { holdSlideLift(it) }
        for ((left, right) in stripSpans) {
            assertTrue("strip at $left..$right, outside 4..356", left >= 4 && right <= 356)
        }
        assertEquals(accents.flatMap { listOf(it, it) }, picks)
    }
}
