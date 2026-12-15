package dev.pivisolutions.dictus.ui.models

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.model.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Swipe-to-delete on a downloaded model card (#311, audit row 6). */
@RunWith(RobolectricTestRunner::class)
class ModelCardSwipeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var selected = 0
    private var deleted = 0

    private fun setCard() {
        composeTestRule.setContent {
            DictusTheme {
                ModelCard(
                    model = ModelCatalog.findByKey("tiny")!!,
                    isDownloaded = true,
                    isActive = false,
                    canDelete = true,
                    onDownload = {},
                    onDelete = { deleted++ },
                    onRetry = {},
                    onSelect = { selected++ },
                )
            }
        }
    }

    // positionInRoot, not getBoundsInRoot: the bounds are clipped by the card's rounded outline
    private fun cardLeft(): Dp = with(composeTestRule.density) {
        composeTestRule.onNodeWithTag("model_card").fetchSemanticsNode().positionInRoot.x.toDp()
    }

    private fun assertDp(expected: Dp, actual: Dp) = assertEquals(expected.value, actual.value, 0.5f)

    // Gestures go to the root, which stays put: positions given on the card itself would be
    // re-mapped as it slides.
    private fun flickOpen() {
        // 30 dp past the touch slop in 60 ms: under half the reveal width, but fast
        composeTestRule.onRoot().performTouchInput {
            val travel = viewConfiguration.touchSlop + 30.dp.toPx()
            swipeLeft(startX = centerX, endX = centerX - travel, durationMillis = 60)
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `a fast short flick opens the card`() {
        setCard()
        flickOpen()
        assertDp(-DeleteRevealWidth, cardLeft())
    }

    @Test
    fun `a slow drag below half the reveal width snaps back`() {
        setCard()
        composeTestRule.onRoot().performTouchInput {
            down(center)
            moveBy(Offset(-viewConfiguration.touchSlop, 0f), delayMillis = 33)
            repeat(30) { moveBy(Offset(-1.dp.toPx(), 0f), delayMillis = 33) }
            // Hold still so the release carries no velocity
            moveBy(Offset.Zero, delayMillis = 300)
            up()
        }
        composeTestRule.waitForIdle()
        assertDp(0.dp, cardLeft())
    }

    @Test
    fun `the card follows the finger during the drag`() {
        setCard()
        composeTestRule.mainClock.autoAdvance = false
        val node = composeTestRule.onRoot()
        node.performTouchInput {
            down(center)
            moveBy(Offset(-20.dp.toPx(), 0f)) // past the touch slop
        }
        composeTestRule.mainClock.advanceTimeByFrame()
        val before = cardLeft()
        node.performTouchInput { moveBy(Offset(-15.dp.toPx(), 0f)) }
        // One frame later the card has moved exactly as far as the finger, no spring in between
        composeTestRule.mainClock.advanceTimeByFrame()
        assertDp(before - 15.dp, cardLeft())
        node.performTouchInput { up() }
    }

    @Test
    fun `past the open anchor the card moves a fifth of the finger, then settles open`() {
        setCard()
        val node = composeTestRule.onRoot()
        node.performTouchInput {
            down(center)
            moveBy(Offset(-viewConfiguration.touchSlop, 0f))
        }
        // 100 dp past the slop: the open anchor plus 20 dp of stretch
        node.performTouchInput { moveBy(Offset(-100.dp.toPx(), 0f)) }
        composeTestRule.waitForIdle()
        assertDp(-DeleteRevealWidth - 4.dp, cardLeft())
        val stretched = cardLeft()
        node.performTouchInput { moveBy(Offset(-50.dp.toPx(), 0f)) }
        composeTestRule.waitForIdle()
        assertDp(stretched - 10.dp, cardLeft())

        node.performTouchInput {
            moveBy(Offset.Zero, delayMillis = 300)
            up()
        }
        composeTestRule.waitForIdle()
        assertDp(-DeleteRevealWidth, cardLeft())
    }

    @Test
    fun `a tap on an open card closes it without selecting the model`() {
        setCard()
        flickOpen()
        composeTestRule.onNodeWithTag("model_card").performClick()
        composeTestRule.waitForIdle()
        assertDp(0.dp, cardLeft())
        assertEquals(0, selected)
    }

    @Test
    fun `Delete asks for deletion once and closes the card`() {
        setCard()
        flickOpen()
        composeTestRule.onNodeWithContentDescription("Delete").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, deleted)
        assertDp(0.dp, cardLeft())
    }
}
