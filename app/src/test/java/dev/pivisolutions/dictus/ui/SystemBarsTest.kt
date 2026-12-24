package dev.pivisolutions.dictus.ui

import android.app.Activity
import android.view.Window
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.systemBarsNeedDarkIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** The system bars follow the Dictus theme, not Android's day / night mode (#526). */
@RunWith(AndroidJUnit4::class)
class SystemBarsTest {

    private fun window(): Window = Robolectric.buildActivity(Activity::class.java).setup().get().window

    @Test
    fun `light theme background needs dark icons`() {
        assertTrue(systemBarsNeedDarkIcons(DictusColors.LightBackground))
    }

    @Test
    fun `dark theme background needs light icons`() {
        assertFalse(systemBarsNeedDarkIcons(DictusColors.Background))
    }

    @Test
    @Config(sdk = [35])
    fun `Android 15 light theme sets dark icons over a transparent navigation bar`() {
        val window = window()
        @Suppress("DEPRECATION")
        val statusColorBefore = window.statusBarColor

        window.applyDictusSystemBars(DictusColors.LightBackground)

        val controller = WindowCompat.getInsetsController(window, window.decorView)
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)
        assertFalse(window.isNavigationBarContrastEnforced)
        @Suppress("DEPRECATION")
        assertEquals(android.graphics.Color.TRANSPARENT, window.navigationBarColor)
        @Suppress("DEPRECATION")
        assertEquals(statusColorBefore, window.statusBarColor)
    }

    @Test
    @Config(sdk = [35])
    fun `switching back to the dark theme restores light icons`() {
        val window = window()
        window.applyDictusSystemBars(DictusColors.LightBackground)

        window.applyDictusSystemBars(DictusColors.Background)

        val controller = WindowCompat.getInsetsController(window, window.decorView)
        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)
    }

    @Test
    // SDK 30, below Android 15, as the other Robolectric tests here: no extra android-all download.
    @Config(sdk = [30])
    fun `below Android 15 both bars are painted with the theme background`() {
        val window = window()

        window.applyDictusSystemBars(DictusColors.LightBackground)

        val controller = WindowCompat.getInsetsController(window, window.decorView)
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)
        @Suppress("DEPRECATION")
        assertEquals(DictusColors.LightBackground.toArgb(), window.statusBarColor)
        @Suppress("DEPRECATION")
        assertEquals(DictusColors.LightBackground.toArgb(), window.navigationBarColor)
    }
}
