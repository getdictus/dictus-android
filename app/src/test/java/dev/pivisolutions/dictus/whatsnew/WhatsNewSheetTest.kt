package dev.pivisolutions.dictus.whatsnew

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.pivisolutions.dictus.core.releasenotes.ReleaseNotes
import dev.pivisolutions.dictus.core.theme.DictusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** What's new's two heights (#442, iOS `WhatsNewViewTests`), with the notes of 1.6.0 in French. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-w360dp-h800dp-xhdpi")
// Real text layout: the legacy mode measures text far shorter than a device and hides the overflow.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WhatsNewSheetTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val notes = ReleaseNotes.load(version = "1.6.0", language = "fr") { path ->
        generateSequence(File("").absoluteFile) { it.parentFile }
            .map { it.resolve("ReleaseNotes/$path") }
            .first { it.isFile }
            .readText()
    }!!

    private var shown = 0
    private var finished = 0

    private fun setSheet() = composeTestRule.setContent {
        DictusTheme { WhatsNewSheet(notes, onShown = { shown++ }, onFinish = { finished++ }) }
    }

    private val more = hasText("Plus dans cette version") and isHeading()

    @Test
    fun `at half height the three highlights fit above Continuer and nothing else shows`() {
        setSheet()

        composeTestRule.onNode(more).assertDoesNotExist()
        val button = composeTestRule.onNodeWithTag("whatsNew.continue").assertIsDisplayed().getUnclippedBoundsInRoot()
        val lastHighlight = composeTestRule.onNodeWithText(notes.highlights.last().text, substring = true)
            .getUnclippedBoundsInRoot()
        assertTrue("highlight ends at ${lastHighlight.bottom}, button at ${button.top}", lastHighlight.bottom <= button.top)
        assertEquals(1, shown)

        composeTestRule.onNodeWithTag("whatsNew.continue").performClick()
        assertEquals(1, finished)
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-xhdpi")
    fun `with larger text on a short phone the last highlight scrolls above Continuer at half height`() {
        RuntimeEnvironment.setFontScale(1.3f)
        setSheet()
        val lastHighlight = composeTestRule.onNodeWithText(notes.highlights.last().text, substring = true)
        val button = composeTestRule.onNodeWithTag("whatsNew.continue").getUnclippedBoundsInRoot()
        val before = lastHighlight.getUnclippedBoundsInRoot()
        assertTrue("the text must not fit: ends at ${before.bottom}, button at ${button.top}", before.bottom > button.top)

        // A finger moves the notes to their end, then the sheet; let go there, it falls back to half
        // height and the notes stay at their end.
        val distance = before.bottom - button.top + 60.dp
        composeTestRule.onNodeWithText(notes.title).performTouchInput {
            down(center)
            repeat(2) { moveBy(Offset(0f, -viewConfiguration.touchSlop)) }
            repeat(10) { moveBy(Offset(0f, -distance.toPx() / 10)) }
            advanceEventTime(500)
            up()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNode(more).assertDoesNotExist()
        val after = lastHighlight.getUnclippedBoundsInRoot()
        assertTrue("highlight ends at ${after.bottom}, button at ${button.top}", after.bottom <= button.top)
        assertEquals(button.top, composeTestRule.onNodeWithTag("whatsNew.continue").getUnclippedBoundsInRoot().top)
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-xhdpi")
    fun `a flick at half height carries the highlights to their end and leaves the sheet there`() {
        RuntimeEnvironment.setFontScale(1.3f)
        setSheet()
        val button = composeTestRule.onNodeWithTag("whatsNew.continue").getUnclippedBoundsInRoot()

        // Let go before the end: 60 dp past the touch slop, in four frames.
        composeTestRule.onNode(hasScrollAction()).performTouchInput {
            down(center)
            moveBy(Offset(0f, -viewConfiguration.touchSlop))
            repeat(4) { moveBy(Offset(0f, -15.dp.toPx())) }
            up()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNode(more).assertDoesNotExist()
        val lastHighlight = composeTestRule.onNodeWithText(notes.highlights.last().text, substring = true)
            .getUnclippedBoundsInRoot()
        assertTrue("highlight ends at ${lastHighlight.bottom}, button at ${button.top}", lastHighlight.bottom <= button.top)
        assertEquals(button.top, composeTestRule.onNodeWithTag("whatsNew.continue").getUnclippedBoundsInRoot().top)
    }

    @Test
    @Config(qualifiers = "fr-w1024dp-h600dp-land-xhdpi")
    fun `in a tall landscape window the sheet opens at full height too`() {
        setSheet()

        composeTestRule.onNode(more).assertExists()
        composeTestRule.onNodeWithTag("whatsNew.continue").assertIsDisplayed()
    }

    /** Draws frames until the sheet is recorded as seen, one second at most. */
    private fun drawUntilShown() = repeat(60) {
        if (shown == 0) composeTestRule.mainClock.advanceTimeByFrame()
    }

    @Test
    fun `the sheet is recorded as seen once it is on screen, not before its entrance`() {
        composeTestRule.mainClock.autoAdvance = false
        setSheet()

        drawUntilShown()

        assertEquals(1, shown)
        composeTestRule.onNodeWithTag("whatsNew.continue").assertIsDisplayed()
    }

    @Test
    fun `the sheet is not recorded as seen while the app is not in front`() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.STARTED
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                DictusTheme { WhatsNewSheet(notes, onShown = { shown++ }, onFinish = {}) }
            }
        }
        composeTestRule.onNodeWithTag("whatsNew.continue").assertIsDisplayed()
        assertEquals(0, shown)

        composeTestRule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        composeTestRule.waitForIdle()
        assertEquals(1, shown)
    }

    @Test
    fun `Continuer tapped during the entrance records the sheet as seen`() {
        composeTestRule.mainClock.autoAdvance = false
        setSheet()
        repeat(6) { composeTestRule.mainClock.advanceTimeByFrame() }

        composeTestRule.onNodeWithTag("whatsNew.continue").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(1, finished)
        assertTrue("recorded $shown times", shown > 0)
    }

    @Test
    fun `at full height every change follows the highlights above Continuer`() {
        setSheet()
        composeTestRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
            .performSemanticsAction(SemanticsActions.Expand)
        composeTestRule.waitForIdle()

        composeTestRule.onNode(more).assertExists()
        composeTestRule.onNodeWithText(notes.highlights.first().text, substring = true).assertExists()
        notes.changes.forEach { composeTestRule.onNodeWithText(it.text, substring = true).assertExists() }

        val lastChange = composeTestRule.onNodeWithText(notes.changes.last().text, substring = true)
            .performScrollTo().getUnclippedBoundsInRoot()
        val button = composeTestRule.onNodeWithTag("whatsNew.continue").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("last change ends at ${lastChange.bottom}, button at ${button.top}", lastChange.bottom <= button.top)
    }

    @Test
    fun `turning the phone with the sheet at half height restores it at full height`() {
        val restoration = StateRestorationTester(composeTestRule)
        var landscape = false
        restoration.setContent {
            val configuration = Configuration(LocalConfiguration.current)
            if (landscape) configuration.screenHeightDp = 360
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                DictusTheme { WhatsNewSheet(notes, onShown = {}, onFinish = {}) }
            }
        }
        composeTestRule.onNode(more).assertDoesNotExist()

        // Android recreates the activity: read when the content is composed again.
        landscape = true
        restoration.emulateSavedInstanceStateRestore()

        composeTestRule.onNode(more).assertExists()
    }

    @Test
    @Config(qualifiers = "fr-w800dp-h360dp-land-xhdpi")
    fun `in landscape the sheet opens at full height with every change`() {
        setSheet()

        composeTestRule.onNode(more).assertExists()
        composeTestRule.onNodeWithTag("whatsNew.continue").assertIsDisplayed()
    }
}
