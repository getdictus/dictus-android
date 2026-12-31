package dev.pivisolutions.dictus.ime.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The room around a key popup's content, on each side: iOS lays the preview letter and the accent
 * options out inside its bubble inset by `popupCornerRadius`, 12 pt (getdictus/dictus-ios develop,
 * Theme.swift:138, KeyOverlayView.swift:26-53).
 */
internal val KEY_POPUP_INSET = 12.dp

/** The smallest a popup option gets, iOS's 24 pt floor. */
private val KEY_POPUP_MIN_OPTION_HEIGHT = 24.dp

/**
 * The height of one popup option, the preview letter or an accent, in a page of rows [rowHeight]
 * tall (#554): 60 % of the row less the bubble's two insets, at least 24 dp, as iOS
 * `longpressKeySize` (KeyboardView.swift:621-623). Phone rows (40 to 64 dp) all give the floor.
 */
internal fun keyPopupOptionHeight(rowHeight: Dp): Dp =
    maxOf(KEY_POPUP_MIN_OPTION_HEIGHT, (rowHeight - KEY_POPUP_INSET * 2) * 0.6f)

/** The height of a key popup bubble of one row of options: the option and its two insets. */
internal fun keyPopupHeight(rowHeight: Dp): Dp = keyPopupOptionHeight(rowHeight) + KEY_POPUP_INSET * 2

/**
 * The width of the preview bubble over a key drawn [keyWidth] wide: the key's cell, the key and
 * half the gap ([keyGap]) on each side, and the two insets, as iOS sizes its bubble from the key cell
 * (KeyOverlayView.swift:26-53, KeyboardView.swift `applyOverlayConstraints`).
 */
internal fun keyPreviewWidth(keyWidth: Dp, keyGap: Dp): Dp = keyWidth + keyGap + KEY_POPUP_INSET * 2
