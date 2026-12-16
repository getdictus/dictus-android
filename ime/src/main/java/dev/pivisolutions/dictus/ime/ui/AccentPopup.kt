package dev.pivisolutions.dictus.ime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors

/**
 * Accent strip content shown above a long-pressed key.
 *
 * This composable only renders the strip. Positioning is handled by the caller so
 * the popup can stay anchored to the pressed key. The cells, [cellHeight] tall, sit
 * [KEY_POPUP_INSET] inside the strip on each side, as iOS draws its options (#554);
 * [cellsModifier] applies to their row, where the finger is read.
 */
@Composable
fun AccentPopup(
    accents: List<String>,
    highlightedIndex: Int?,
    cellWidth: Dp,
    cellHeight: Dp,
    onAccentSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    cellsModifier: Modifier = Modifier,
) {
    if (accents.isEmpty()) return

    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .shadow(elevation = 8.dp, shape = shape)
            .clip(shape)
            .background(LocalDictusColors.current.keyBackground)
            .padding(KEY_POPUP_INSET),
    ) {
        Row(modifier = cellsModifier) {
            accents.forEachIndexed { index, accent ->
                Box(
                    modifier = Modifier
                        .size(width = cellWidth, height = cellHeight)
                        .background(
                            if (highlightedIndex == index) {
                                DictusColors.AccentHighlight.copy(alpha = 0.35f)
                            } else {
                                LocalDictusColors.current.keyBackground
                            }
                        )
                        .clickable { onAccentSelected(accent) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = accent,
                        color = LocalDictusColors.current.keyLabel,
                        fontSize = 22.sp,
                        fontFamily = keyLabelFontFamily(accent),
                        // A 24 dp cell is shorter than the glyph's line: it overflows into the inset.
                        modifier = Modifier.wrapContentHeight(unbounded = true),
                    )
                }
            }
        }
    }
}
