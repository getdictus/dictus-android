package dev.pivisolutions.dictus.ime.ui

import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.performTouchInput
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.model.KeyboardLayer
import dev.pivisolutions.dictus.ime.spatial.LocalSwipeTyping
import dev.pivisolutions.dictus.ime.spatial.SwipeTyping
import dev.pivisolutions.dictus.ime.spatial.TypingModel
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * #479: a swipe's path holds the finger's real samples only. The m-e-r-c-i swipe of #479 goes
 * through a French keyboard with swipe typing on, from the touch events to the word read.
 *
 * The platform is played by the test, as Android plays it: when the touch asked for unbuffered
 * dispatch, each real sample comes in its own event; otherwise the move to `e` comes batched, and
 * its current sample is the one the input consumer resamples at the frame, extrapolated 7 ms past
 * `e` along the m-to-e move (the `-109,149@22` of #479). Robolectric does not resample, so the
 * test reads whether the key asked (`View.AttachInfo.mUnbufferedDispatchRequested`) and delivers
 * accordingly.
 */
@RunWith(RobolectricTestRunner::class)
class SwipeRealSamplesUiTest {
    @get:Rule val composeRule = createComposeRule()

    private val inline = Executor { }

    @OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
    @Test
    fun `a fast m-e-r-c-i swipe reads merci from its real samples`() {
        val typing = SwipeTyping(
            openModel = { TypingModel.file(File("src/main/assets/spatial/$it.hextm"), it) },
            background = inline,
            main = inline,
        ).apply {
            language = { "fr" }
            allowsSwipes = { true }
            contextBefore = { null }
        }
        var readings: List<String> = emptyList()
        lateinit var root: View
        composeRule.setContent {
            root = LocalView.current
            CompositionLocalProvider(LocalSwipeTyping provides typing) {
                DictusTheme {
                    Box(Modifier.testTag(KEYBOARD)) {
                        KeyboardView(
                            layer = KeyboardLayer.LETTERS,
                            isShifted = false,
                            layout = "azerty",
                            onKeyPress = {},
                            onAccentSelected = {},
                            onSwipedWord = { readings = it },
                        )
                    }
                }
            }
        }
        // The key preview pops up in a window of its own: touches go to the keyboard's node, in its coordinates.
        val keyboard = composeRule.onNodeWithTag(KEYBOARD)
        val origin = keyboard.fetchSemanticsNode().boundsInRoot.topLeft
        fun centre(letter: String): Offset =
            composeRule.onNodeWithText(letter, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center - origin
        val m = centre("m")
        val e = centre("e")
        val r = centre("r")
        val c = centre("c")
        val i = centre("i")
        // The sample the input consumer extrapolates 7 ms past e, the m-to-e move taking 15 ms.
        val extrapolated = e + (e - m) * (7f / 15f)

        keyboard.performTouchInput { down(m) }
        val unbuffered = unbufferedDispatchRequested(root)
        keyboard.performTouchInput {
            if (unbuffered) {
                moveTo(e, delayMillis = 15)
            } else {
                updatePointerTo(0, extrapolated)
                moveWithHistory(listOf(-7L), listOf(e), delayMillis = 22)
            }
            moveTo(r, delayMillis = 17)
            moveTo(c, delayMillis = 15)
            moveTo(i, delayMillis = 16)
            moveTo(i, delayMillis = 17)
            up()
        }
        composeRule.waitForIdle()

        println("SWIPE479 unbuffered=$unbuffered readings=$readings")
        assertEquals("the swipe's path is the finger's, read as on iOS", "merci", readings.firstOrNull())
    }

    private companion object {
        const val KEYBOARD = "keyboard"
    }

    /** Whether a view of this window asked for the current touch to be dispatched unbatched. */
    private fun unbufferedDispatchRequested(view: View): Boolean {
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(view)
            ?: return false
        return attachInfo.javaClass.getDeclaredField("mUnbufferedDispatchRequested")
            .apply { isAccessible = true }.getBoolean(attachInfo)
    }
}
