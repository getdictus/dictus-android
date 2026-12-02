package dev.pivisolutions.dictus.ime.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.ime.R
import dev.pivisolutions.dictus.ime.input.AutocorrectUndoOffer
import kotlinx.coroutines.delay

/**
 * The suggestion bar of iOS 2.1 (#434, iOS #502): the word Space writes in a neutral capsule
 * rather than in bold, the undo chip a blue capsule of the same height. Off unless its debug
 * switch is on in a debuggable build ([dev.pivisolutions.dictus.core.preferences.PreferenceKeys.DEBUG_SUGGESTION_CAPSULES]).
 */
val LocalSuggestionCapsules = staticCompositionLocalOf { false }

/** What a slot of the capsule bar sits in: nothing, the neutral capsule, or the undo capsule. */
internal enum class CapsuleKind { NONE, PENDING, UNDO }

/**
 * The capsule of each slot, iOS `SuggestionBarView.capsuleKind(at:)`: the slot Space writes
 * ([pendingSlot], the bar's bold slot) gets the neutral one, the undo chip (slot 0 while
 * [undoOffer] is set) the blue one. Predictions and kept-word corrections are tap-only, unmarked.
 */
internal fun capsuleKinds(pendingSlot: Int?, undoOffer: AutocorrectUndoOffer?): List<CapsuleKind> =
    List(3) { index ->
        when {
            undoOffer != null && index == 0 -> CapsuleKind.UNDO
            index == pendingSlot -> CapsuleKind.PENDING
            else -> CapsuleKind.NONE
        }
    }

/**
 * Whether the divider before slot [index] is drawn: not beside a capsule, as Apple's. It keeps its
 * place either way, so nothing moves when a capsule comes or goes (iOS `capsuleBar`).
 */
internal fun capsuleDividerShown(kinds: List<CapsuleKind>, index: Int): Boolean =
    kinds[index - 1] == CapsuleKind.NONE && kinds[index] == CapsuleKind.NONE

/**
 * iOS `SuggestionBarView.capsuleBar`, display only: the same [slots], taps and 36 dp row as the
 * classic bar. Words are 17 sp regular in a muted ink, shrinking to 15 sp before « … »; dividers
 * 1 × 24 dp; capsules 36 dp tall, as wide as their slot, round ends.
 */
@Composable
internal fun CapsuleSuggestionBar(
    slots: List<String>,
    pendingSlot: Int?,
    undoOffer: AutocorrectUndoOffer?,
    onSlotTap: (Int, String) -> Unit,
    onUndoAutocorrect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val inks = capsuleInks(MaterialTheme.colorScheme.background.luminance() < 0.5f)
    val kinds = capsuleKinds(pendingSlot, undoOffer)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(CAPSULE_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        slots.forEachIndexed { index, text ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(24.dp)
                        .alpha(if (capsuleDividerShown(kinds, index)) 1f else 0f)
                        .background(inks.divider)
                        .testTag("suggestion_divider_$index"),
                )
            }
            if (kinds[index] == CapsuleKind.UNDO && undoOffer != null) {
                CapsuleUndoChip(undoOffer, onUndoAutocorrect, Modifier.weight(1f))
            } else {
                val pending = kinds[index] == CapsuleKind.PENDING && text.isNotEmpty()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(CAPSULE_HEIGHT)
                        .then(
                            if (pending) {
                                Modifier
                                    .clip(CircleShape)
                                    .background(inks.pendingFill)
                                    .testTag("suggestion_capsule_$index")
                            } else {
                                Modifier
                            },
                        )
                        .then(
                            if (text.isNotEmpty()) {
                                Modifier.clickable(role = Role.Button) { onSlotTap(index, text) }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = if (pending) 10.dp else 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (text.isNotEmpty()) {
                        CapsuleText(text, if (pending) inks.pendingWord else inks.word)
                    }
                }
            }
        }
    }
}

/** A word of the capsule bar: 17 sp regular on one line, shrunk to 15 sp before « … ». */
@Composable
private fun CapsuleText(text: String, color: Color) {
    val style = LocalTextStyle.current.copy(
        color = color,
        fontSize = CAPSULE_FONT_SIZE,
        fontWeight = FontWeight.Normal,
    )
    val measurer = rememberTextMeasurer()
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val available = constraints.maxWidth
        val scale = remember(text, style, measurer, available, fontScale) {
            suggestionTextScale(available, fontScale, CAPSULE_MIN_SCALE) { scale ->
                measurer.measure(
                    text,
                    style.copy(fontSize = CAPSULE_FONT_SIZE * scale),
                    maxLines = 1,
                    softWrap = false,
                ).size.width
            }
        }
        Text(
            text = text,
            style = style.copy(fontSize = CAPSULE_FONT_SIZE * scale),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * iOS `SuggestionBarView.capsuleUndoChip(word:)`: the arrow and the typed word in the accent, on an
 * accent capsule as tall as the neutral one and as wide as its slot. Its pulse is the classic
 * chip's (instant rise to 0.35 and 1.05, 0.45 s ease back to 0.12).
 */
@Composable
private fun CapsuleUndoChip(
    offer: AutocorrectUndoOffer,
    onUndoAutocorrect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.ime_undo_autocorrect_description, offer.original)
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(offer.serial) {
        pulse.snapTo(1f)
        delay(UNDO_PULSE_HOLD_MS)
        pulse.animateTo(0f, tween(UNDO_PULSE_EASE_MS, easing = LinearOutSlowInEasing))
    }
    Box(
        modifier = modifier
            .height(CAPSULE_HEIGHT)
            .clickable(onClick = onUndoAutocorrect)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                testTag = "suggestion_undo_capsule"
                onClick { onUndoAutocorrect(); true }
            }
            .graphicsLayer {
                val scale = 1f + (UNDO_PULSE_SCALE - 1f) * pulse.value
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(
                DictusColors.Accent.copy(
                    alpha = UNDO_REST_ALPHA + (UNDO_PULSE_ALPHA - UNDO_REST_ALPHA) * pulse.value,
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_undo),
                contentDescription = null,
                tint = DictusColors.Accent,
                // SF arrow.uturn.backward at 13 pt medium; the classic chip draws 12 pt at 14 dp.
                modifier = Modifier.size(15.dp),
            )
            Box(modifier = Modifier.weight(1f, fill = false)) {
                CapsuleText(offer.original, DictusColors.Accent)
            }
        }
    }
}

/** The capsule bar's colours, light or dark. */
internal data class CapsuleInks(
    val word: Color,
    val divider: Color,
    val pendingFill: Color,
    val pendingWord: Color,
)

/**
 * iOS `SuggestionBarView` `wordInk`, `dividerInk`, `pendingFill`, `pendingInk` (Hex's translucent
 * inks for Apple's bar), with one change in light: the capsule is opaque white. iOS draws it white
 * at 33 %, ten levels above its platter (226 → 236); over Android's lighter one (#F2F2F7) that
 * would be four levels, invisible, where opaque white is thirteen.
 */
internal fun capsuleInks(dark: Boolean): CapsuleInks = if (dark) {
    CapsuleInks(
        word = Color.White.copy(alpha = 0.58f),
        divider = Color.White.copy(alpha = 0.075f),
        pendingFill = Color.White.copy(alpha = 0.37f),
        pendingWord = Color.White,
    )
} else {
    CapsuleInks(
        word = Color.Black.copy(alpha = 0.67f),
        divider = Color.Black.copy(alpha = 0.066f),
        pendingFill = Color.White,
        pendingWord = Color.Black.copy(alpha = 0.81f),
    )
}

/** iOS `CapsuleMetrics.capsuleHeight`: the slot's tap target and the mic pill's height. */
private val CAPSULE_HEIGHT = 36.dp

/** iOS `CapsuleMetrics.fontSize` and `minimumScale`. */
private val CAPSULE_FONT_SIZE = 17.sp
private const val CAPSULE_MIN_SCALE = 15f / 17f
