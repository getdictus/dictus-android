package dev.pivisolutions.dictus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.ui.LargeScreen

/**
 * The app at a readable width on tablets and open foldables (#365).
 *
 * On a large screen ([LargeScreen.isLarge]) the app's content is at most
 * [LargeScreen.APP_MAX_WIDTH_DP] wide, centred, and the sides take [background]. On a phone
 * [content] is composed as it was, with no wrapper, so nothing on a phone moves.
 *
 * The smallest width, not the current width: a phone turned to landscape is 914 dp wide and keeps
 * its layout, as before. Rotation and folding change the configuration, so the bound follows.
 */
@Composable
fun BoundedAppWidth(background: Color, content: @Composable () -> Unit) {
    val maxWidthDp = LargeScreen.appMaxWidthDp(LocalConfiguration.current.smallestScreenWidthDp)
    if (maxWidthDp == null) {
        content()
        return
    }
    Box(
        modifier = Modifier.fillMaxSize().background(background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(modifier = Modifier.widthIn(max = maxWidthDp.dp).fillMaxWidth().fillMaxHeight()) {
            content()
        }
    }
}

/**
 * The widest a modal bottom sheet may be, for its `sheetMaxWidth` (#365).
 *
 * A `ModalBottomSheet` opens in its own window, outside [BoundedAppWidth], so it needs the bound
 * itself: [LargeScreen.APP_MAX_WIDTH_DP] on a large screen, under the app's column. On a phone it
 * is Material's default, [BottomSheetDefaults.SheetMaxWidth], so a phone's sheets do not change.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun boundedSheetMaxWidth(): Dp =
    LargeScreen.appMaxWidthDp(LocalConfiguration.current.smallestScreenWidthDp)?.dp
        ?: BottomSheetDefaults.SheetMaxWidth
