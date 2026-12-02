package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Two thumbs on the letter keys (#443, the Android side of getdictus/dictus-ios#1098). Each key
 * runs its own gesture, so a letter is typed at most once per landing of its own finger. Without
 * [LocalIosTypingFixes], a key whose letter another finger's lift already typed restarts on the
 * next finger's landing, and an overlapping roll types it twice.
 *
 * Each sequence runs through the whole [KeyboardScreen], French AZERTY, as one multi-touch
 * gesture: `down(finger, key)`, `move(finger, by)`, `up(finger)`.
 */
@RunWith(RobolectricTestRunner::class)
class TwoThumbRollTest {
    @get:Rule val composeRule = createComposeRule()

    private val committed = mutableListOf<String>()
    private val centres = HashMap<String, Offset>()

    private fun setKeyboard(fingerOwned: Boolean) {
        composeRule.setContent {
            CompositionLocalProvider(LocalIosTypingFixes provides fingerOwned) {
                DictusTheme {
                    KeyboardScreen(
                        onCommitText = { committed += it },
                        onDeleteBackward = {},
                        onSendReturn = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun centre(key: String): Offset = centres.getOrPut(key) {
        val label = if (key == " ") "espace" else key
        composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
    }

    private fun typed(): String = composeRule.runOnIdle { committed.joinToString("") }

    private fun gesture(block: TouchInjectionScope.() -> Unit) {
        composeRule.onRoot().performTouchInput(block)
        composeRule.waitForIdle()
    }

    /** Types [text] with each finger landing before the previous one lifts, fingers taking turns. */
    private fun roll(text: String) {
        val keys = text.map { centre(it.toString()) }
        gesture {
            keys.forEachIndexed { index, key ->
                down(index % 3, key)
                if (index > 0) up((index - 1) % 3)
            }
            up(keys.lastIndex % 3)
        }
    }

    /** Types [text] one tap after another, one finger. */
    private fun taps(text: String) {
        val keys = text.map { centre(it.toString()) }
        gesture {
            keys.forEach { key ->
                down(0, key)
                up(0)
            }
        }
    }

    @Test
    fun `three overlapping fingers type each letter once`() {
        setKeyboard(fingerOwned = true)
        roll("ert")
        assertEquals("ert", typed())
    }

    @Test
    fun `without the switch three overlapping fingers type the middle letter twice`() {
        setKeyboard(fingerOwned = false)
        roll("ert")
        assertEquals("errt", typed())
    }

    @Test
    fun `an overlapping roll types each letter once`() {
        setKeyboard(fingerOwned = true)
        roll("une tres belle terre")
        assertEquals("une tres belle terre", typed())
    }

    @Test
    fun `the second thumb lifting first still types the letters in the order they were pressed`() {
        setKeyboard(fingerOwned = true)
        val e = centre("e")
        val r = centre("r")
        gesture {
            down(0, e)
            down(1, r)
            up(1)
            up(0)
        }
        assertEquals("er", typed())
    }

    @Test
    fun `the first thumb trembling while the second is down types each letter once`() {
        setKeyboard(fingerOwned = true)
        val e = centre("e")
        val r = centre("r")
        val t = centre("t")
        gesture {
            down(0, e)
            down(1, r)
            moveBy(0, Offset(1f, 1f))
            up(0)
            down(0, t)
            moveBy(1, Offset(1f, 0f))
            up(1)
            up(0)
        }
        assertEquals("ert", typed())
    }

    @Test
    fun `one finger tapping types every letter`() {
        setKeyboard(fingerOwned = true)
        taps("bonjour")
        assertEquals("bonjour", typed())
    }
}
