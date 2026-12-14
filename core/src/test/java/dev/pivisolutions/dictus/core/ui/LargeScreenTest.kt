package dev.pivisolutions.dictus.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bounded-width rule of #365, on the smallest widths of the #339 audit profiles
 * (docs/device-profiles.md).
 */
class LargeScreenTest {

    // Smallest widths: petit55 and budget65 360, police 341, fold-ferme 336, std61 and grand67 411,
    // ratio21 392.
    private val phones = listOf(360, 341, 336, 411, 392)

    // fold-ouvert 673, tab8 and tab11 800.
    private val largeScreens = listOf(673, 800)

    @Test fun `the threshold is Android's sw600dp`() {
        assertFalse(LargeScreen.isLarge(599))
        assertTrue(LargeScreen.isLarge(600))
    }

    @Test fun `every phone profile keeps the whole width`() {
        for (sw in phones) {
            assertFalse("sw$sw", LargeScreen.isLarge(sw))
            assertNull("app at sw$sw", LargeScreen.appMaxWidthDp(sw))
            assertNull("keyboard at sw$sw", LargeScreen.keyboardMaxWidthDp(sw))
        }
    }

    @Test fun `the open foldable and the tablets are capped at 600 dp`() {
        for (sw in largeScreens) {
            assertTrue("sw$sw", LargeScreen.isLarge(sw))
            assertEquals("app at sw$sw", 600, LargeScreen.appMaxWidthDp(sw))
            assertEquals("keyboard at sw$sw", 600, LargeScreen.keyboardMaxWidthDp(sw))
        }
    }

    @Test fun `the keyboard sits under the app's column`() {
        assertEquals(LargeScreen.APP_MAX_WIDTH_DP, LargeScreen.KEYBOARD_MAX_WIDTH_DP)
    }
}
