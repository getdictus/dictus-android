package dev.pivisolutions.dictus.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The app's width on the #339 audit profiles (#365): whole on a phone in both orientations,
 * 600 dp and centred on the open foldable and the tablets. Modal sheets, in their own window,
 * keep Material's default on a phone and get the same 600 dp on a large screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
class BoundedAppWidthTest {

    @get:Rule val composeRule = createComposeRule()

    private fun contentBounds(): Pair<Float, Float> {
        composeRule.setContent {
            BoundedAppWidth(background = Color.Black) {
                Box(modifier = Modifier.fillMaxSize().testTag("content"))
            }
        }
        val bounds = composeRule.onNodeWithTag("content").getUnclippedBoundsInRoot()
        return bounds.left.value to (bounds.right - bounds.left).value
    }

    @Config(sdk = [33], qualifiers = "sw411dp-w411dp-h914dp-port")
    @Test fun `a phone in portrait keeps the whole width`() {
        assertEquals(0f to 411f, contentBounds())
    }

    @Config(sdk = [33], qualifiers = "sw411dp-w914dp-h411dp-land")
    @Test fun `a phone in landscape keeps the whole width`() {
        assertEquals(0f to 914f, contentBounds())
    }

    @Config(sdk = [33], qualifiers = "sw673dp-w673dp-h841dp-port")
    @Test fun `the open foldable gets 600 dp in the middle`() {
        val (left, width) = contentBounds()
        assertEquals(600f, width, 0.5f)
        assertEquals((673f - 600f) / 2f, left, 0.5f)
    }

    @Config(sdk = [33], qualifiers = "sw800dp-w1280dp-h800dp-land")
    @Test fun `a tablet in landscape gets 600 dp in the middle`() {
        val (left, width) = contentBounds()
        assertEquals(600f, width, 0.5f)
        assertEquals((1280f - 600f) / 2f, left, 0.5f)
    }

    private fun sheetMaxWidth(): Dp {
        var width = Dp.Unspecified
        composeRule.setContent { width = boundedSheetMaxWidth() }
        composeRule.waitForIdle()
        return width
    }

    @Config(sdk = [33], qualifiers = "sw411dp-w914dp-h411dp-land")
    @Test fun `a phone's sheets keep Material's default width`() {
        assertEquals(BottomSheetDefaults.SheetMaxWidth, sheetMaxWidth())
    }

    @Config(sdk = [33], qualifiers = "sw673dp-w673dp-h841dp-port")
    @Test fun `the open foldable's sheets are 600 dp at most`() {
        assertEquals(600.dp, sheetMaxWidth())
    }

    @Config(sdk = [33], qualifiers = "sw800dp-w1280dp-h800dp-land")
    @Test fun `a tablet's sheets are 600 dp at most`() {
        assertEquals(600.dp, sheetMaxWidth())
    }
}
