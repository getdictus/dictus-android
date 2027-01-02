package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.input.AutoCapSignal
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
 * What a held letter shows while a one-shot shift serves the finger before it (#614): its preview
 * and its accents have the case it types, whatever the keys behind show. And the letters that are
 * not a plain tap, an accent, the adaptive key and a swiped word, still use the shift up.
 */
@RunWith(RobolectricTestRunner::class)
class FirstLetterCapitalShownTest {
    @get:Rule val composeRule = createComposeRule()

    private val committed = mutableListOf<String>()
    private var signal by mutableStateOf(AutoCapSignal(shouldCapitalize = true, sequence = 1))

    private fun setKeyboard(swipes: SwipeTyping? = null) {
        composeRule.setContent {
            CompositionLocalProvider(LocalSwipeTyping provides swipes) {
                DictusTheme {
                    KeyboardScreen(
                        onCommitText = {
                            committed += it
                            decide(shouldCapitalize = false)
                        },
                        onDeleteBackward = {},
                        onSendReturn = {},
                        onFrenchAdaptiveKey = {
                            committed += "'"
                            decide(shouldCapitalize = false)
                        },
                        onSwipedWord = { readings, shifted, _ ->
                            committed += "${readings.first()} shifted=$shifted"
                            decide(shouldCapitalize = false)
                        },
                        autoCapSignal = signal,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun decide(shouldCapitalize: Boolean) {
        signal = AutoCapSignal(shouldCapitalize, signal.sequence + 1)
    }

    private fun centre(label: String): Offset =
        composeRule.onAllNodesWithText(label, useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot.center

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        composeRule.onAllNodes(isRoot()).onFirst().performTouchInput(block)
        composeRule.waitForIdle()
    }

    private fun hold() {
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()
    }

    private fun assertShown(label: String, count: Int) {
        composeRule.onAllNodesWithText(label, useUnmergedTree = true).assertCountEquals(count)
    }

    private fun assertTyped(vararg text: String) = composeRule.runOnIdle { assertEquals(text.toList(), committed) }

    @Test
    fun `the preview shows the case that will be typed`() {
        setKeyboard()
        val b = centre("B")
        val o = centre("O")
        touch { down(0, b) }
        assertShown("B", 2)
        touch { down(1, o) }
        // The keys still show capitals: the preview alone is lower case.
        assertShown("O", 1)
        assertShown("o", 1)
        touch { up(0) }
        touch { up(1) }
        assertTyped("B", "o")
    }

    @Test
    fun `the accents of a held capital stay capitals when shift drops`() {
        setKeyboard()
        val e = centre("E")
        touch { down(0, e) }
        hold()
        assertShown("É", 1)
        composeRule.runOnIdle { decide(shouldCapitalize = false) }
        composeRule.waitForIdle()
        assertShown("É", 1)
        assertShown("é", 0)
        touch { up(0) }
        assertTyped("E")
    }

    @Test
    fun `the accents of the second letter held are lower case`() {
        setKeyboard()
        val b = centre("B")
        val e = centre("E")
        touch { down(0, b) }
        touch { down(1, e) }
        hold()
        assertShown("é", 1)
        assertShown("É", 0)
        touch { up(0) }
        touch { up(1) }
        assertTyped("B", "e")
    }

    @Test
    fun `an accent picked for the first letter is a capital and uses the shift up`() {
        setKeyboard()
        val e = centre("E")
        val o = centre("O")
        touch { down(0, e) }
        hold()
        val strip = keyboardSizing(screenWidthDp = 393f, screenHeightDp = 830f, fontScale = 1f).rowHeight
        touch { moveBy(0, Offset(0f, -strip.toPx())) }
        touch { up(0) }
        touch { down(0, o); up(0) }
        assertTyped("Ë", "o")
    }

    @Test
    fun `the adaptive key uses the shift up`() {
        setKeyboard()
        val apostrophe = centre("'")
        val o = centre("O")
        touch { down(0, apostrophe); up(0) }
        touch { down(0, o); up(0) }
        assertTyped("'", "o")
    }

    @Test
    fun `a swiped word is given the shift and uses it up`() {
        val inline = Executor { }
        setKeyboard(
            SwipeTyping(
                openModel = { TypingModel.file(File("src/main/assets/spatial/$it.hextm"), it) },
                background = inline,
                main = inline,
            ).apply {
                language = { "fr" }
                allowsSwipes = { true }
                contextBefore = { null }
            },
        )
        val path = "MERCI".map { centre(it.toString()) }
        val o = centre("O")
        touch {
            down(0, path.first())
            for (i in 1..path.lastIndex) {
                for (step in 1..6) {
                    updatePointerTo(0, path[i - 1] + (path[i] - path[i - 1]) * (step / 6f))
                    move(delayMillis = 15)
                }
            }
            up(0)
        }
        touch { down(0, o); up(0) }
        assertTyped("merci shifted=true", "o")
    }
}
