package dev.pivisolutions.dictus.ime.ui

import dev.pivisolutions.dictus.ime.input.DeleteSwipeMove
import dev.pivisolutions.dictus.ime.input.DeleteWordSwipe
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.ime.input.ReturnKeyRole
import dev.pivisolutions.dictus.ime.model.KeyDefinition
import dev.pivisolutions.dictus.ime.model.KeyType
import dev.pivisolutions.dictus.ime.language.LongPressAccents
import dev.pivisolutions.dictus.ime.model.FrenchAdaptiveKey

/**
 * Renders a single horizontal row of keyboard keys.
 *
 * Each key receives a weight proportional to its widthMultiplier so that
 * wider keys (shift, space, delete) take up more horizontal space. A [KeyType.SPACER] only
 * takes its share of the width: nothing is drawn there and a touch on it does nothing.
 *
 * [cell] is the row's place in the grid ([KeyboardSizing.rowCells]); null for a row alone, which
 * gets an even row.
 */
@Composable
fun KeyRow(
    keys: List<KeyDefinition>,
    isShifted: Boolean,
    isCapsLock: Boolean = false,
    onKeyPress: (KeyDefinition) -> Unit,
    onDeleteWord: () -> Unit = {},
    onDeleteSwipeMove: (DeleteSwipeMove) -> DeleteWordSwipe.Change? = { null },
    onDeleteSwipeEnd: () -> Unit = {},
    onAccentSelected: (String) -> Unit,
    longPressAccents: Map<Char, List<String>> = emptyMap(),
    onKeySound: (KeyType) -> Unit = {},
    labelsVisible: Boolean = true,
    onTrackpadActiveChange: (Boolean) -> Unit = {},
    onTrackpadMove: (Int) -> Unit = {},
    onTrackpadMoveRows: (Int) -> Unit = {},
    frenchAdaptiveKeyState: FrenchAdaptiveKey.State = FrenchAdaptiveKey.DEFAULT,
    onFrenchAdaptiveVariant: (String) -> Unit = {},
    cell: KeyCell? = null,
    returnKeyRole: ReturnKeyRole = ReturnKeyRole.NEWLINE,
    onSwipedWord: (readings: List<String>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val sizing = LocalKeyboardSizing.current
    val rowCell = cell ?: with(density) {
        KeyCell.even(sizing.rowHeight.roundToPx(), sizing.keyVerticalMargin.roundToPx())
    }
    // On the key plane the row's width is shared between key slots, each half a gap wider than its
    // key on both sides, as iOS: keys of the same width are then in the same column on every row.
    // The even grid shares what its gaps leave. The gap is split in whole px, as [keyTouchArea].
    val onPlane = sizing.plane != null
    val gapPx = if (onPlane) with(density) { sizing.keyGap.roundToPx() } else 0
    val slotStart = with(density) { (gapPx / 2).toDp() }
    val slotEnd = with(density) { (gapPx - gapPx / 2).toDp() }
    val side = with(density) { sizing.sideInset.roundToPx().toDp() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = side - slotStart, end = side - slotEnd),
        horizontalArrangement = Arrangement.spacedBy(if (onPlane) 0.dp else sizing.keyGap),
    ) {
        keys.forEachIndexed { keyIndex, key ->
            if (key.type == KeyType.SPACER) {
                Spacer(modifier = Modifier.weight(key.widthMultiplier))
                return@forEachIndexed
            }
            val renderedKey = if (key.type == KeyType.ACCENT_ADAPTIVE) {
                key.copy(
                    label = frenchAdaptiveKeyState.label,
                    output = frenchAdaptiveKeyState.label,
                    accents = frenchAdaptiveKeyState.variants.takeIf { it.isNotEmpty() },
                )
            } else {
                key
            }
            val displayChar = when (renderedKey.type) {
                KeyType.CHARACTER -> {
                    val baseChar = renderedKey.output.firstOrNull()
                    if (baseChar != null) {
                        if (isShifted) baseChar.uppercaseChar() else baseChar.lowercaseChar()
                    } else {
                        null
                    }
                }
                else -> null
            }
            val accentChars = renderedKey.accents ?: displayChar?.let { character ->
                longPressAccents[character.lowercaseChar()]?.map { accent ->
                    if (character.isUpperCase()) LongPressAccents.shifted(accent) else accent
                }
            }

            KeyButton(
                key = renderedKey,
                isShifted = isShifted,
                isCapsLock = isCapsLock,
                onPress = { onKeyPress(renderedKey) },
                onDeleteWord = onDeleteWord,
                onDeleteSwipeMove = onDeleteSwipeMove,
                onDeleteSwipeEnd = onDeleteSwipeEnd,
                accentChars = accentChars,
                onAccentSelected = if (renderedKey.type == KeyType.ACCENT_ADAPTIVE) {
                    onFrenchAdaptiveVariant
                } else {
                    onAccentSelected
                },
                onSound = onKeySound,
                labelsVisible = labelsVisible,
                onTrackpadActiveChange = onTrackpadActiveChange,
                onTrackpadMove = onTrackpadMove,
                onTrackpadMoveRows = onTrackpadMoveRows,
                touchArea = keyTouchArea(
                    density, keyIndex, keys.size, rowCell, sizing.sideInset, sizing.keyGap, layoutDirection,
                ),
                cell = rowCell,
                keyGap = sizing.keyGap,
                returnKeyRole = returnKeyRole,
                onSwipedWord = onSwipedWord,
                modifier = Modifier.weight(key.widthMultiplier).padding(start = slotStart, end = slotEnd),
            )
        }
    }
}
