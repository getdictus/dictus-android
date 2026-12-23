package dev.pivisolutions.dictus.ime.ui

import android.view.Window
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import dev.pivisolutions.dictus.core.theme.applyDictusNavigationBar

/**
 * The strip under the keys, behind the navigation bar, on the keyboard's colour.
 *
 * The navigation bar draws over the bottom of the IME window: the keys stay above it (#127). With
 * gestures the bar is a 24 dp handle, but Android 13+ also draws the IME's ⌄ and ⌨ buttons there,
 * reported as a 48 dp caption bar (InputMethodService NavigationBarController.getImeCaptionBarHeight).
 *
 * Android 14 and below paint the bar itself, black unless told otherwise, over this strip: a black
 * band under a light keyboard (#339). [window], the keyboard's own, gets the same colour.
 */
@Composable
internal fun KeyboardNavigationBand(window: Window?) {
    val background = MaterialTheme.colorScheme.background
    // A window property, not something Compose draws: set once the colour is on screen.
    SideEffect { window?.applyDictusNavigationBar(background) }
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .windowInsetsBottomHeight(WindowInsets.navigationBars.union(WindowInsets.captionBar)),
    )
}
