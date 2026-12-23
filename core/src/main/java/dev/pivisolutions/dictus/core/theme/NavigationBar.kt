package dev.pivisolutions.dictus.core.theme

import android.os.Build
import android.view.Window
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat

/**
 * Whether the system bars need dark icons over [background], the screen colour of the Dictus
 * theme: dark icons on a light screen, light icons on a dark one (#526).
 */
fun systemBarsNeedDarkIcons(background: Color): Boolean = background.luminance() > 0.5f

/**
 * Sets the navigation bar of this window from the Dictus theme: the app's (#526) and the
 * keyboard's (#339), which each have their own.
 *
 * Android 15+: transparent with no scrim, so what the window draws behind the buttons shows.
 * Below 15 the bar is opaque and black by default, so it is painted with [background].
 */
fun Window.applyDictusNavigationBar(background: Color) {
    WindowCompat.getInsetsController(this, decorView).isAppearanceLightNavigationBars =
        systemBarsNeedDarkIcons(background)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        isNavigationBarContrastEnforced = false
        @Suppress("DEPRECATION")
        navigationBarColor = android.graphics.Color.TRANSPARENT
    } else {
        @Suppress("DEPRECATION")
        navigationBarColor = background.toArgb()
    }
}
