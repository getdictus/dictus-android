package dev.pivisolutions.dictus.ime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.core.theme.ThemeMode

/**
 * The keyboard's toolbar and key area at [maxWidthDp], centred, on a large screen (#365,
 * [KeyboardSizing.maxWidthDp]); the sides take the keyboard's background, so the IME window still
 * spans the screen as Android lays it out. With [maxWidthDp] null (a phone) [content] is composed
 * as it was, with no wrapper, so nothing on a phone moves.
 */
@Composable
internal fun BoundedKeyboardWidth(
    maxWidthDp: Int?,
    themeMode: ThemeMode,
    iosLightKeyboard: Boolean,
    content: @Composable () -> Unit,
) {
    if (maxWidthDp == null) {
        content()
        return
    }
    DictusTheme(themeMode = themeMode, iosLightKeyboard = iosLightKeyboard) {
        Box(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(modifier = Modifier.widthIn(max = maxWidthDp.dp).fillMaxWidth()) {
                content()
            }
        }
    }
}
