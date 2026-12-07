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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import dev.pivisolutions.dictus.ime.R
import dev.pivisolutions.dictus.ime.input.AutocorrectUndoOffer
import dev.pivisolutions.dictus.ime.input.NextWordPredictionToken
import kotlinx.coroutines.delay

enum class SuggestionPresentationMode {
    COMPLETION,
    PREDICTION,

    /** While swiping (#432): what the path reads as so far, alone and bold in the centre slot (iOS `swipePreview`). */
    SWIPE_PREVIEW,

    /** After a swipe (#432): its other readings in slot order, a tap puts one in the word's place (iOS `swipeAlternatives`). */
    SWIPE_ALTERNATIVES,
}

/**
 * Three suggestion slots with distinct completion and next-word prediction presentation. Drawn in
 * the keyboard toolbar's centre slot (#139), on the toolbar's background.
 *
 * After an autocorrection, slot 0 is the undo chip ([undoOffer], #276, iOS `SuggestionBarView`
 * `undoAvailable`) and the two others keep the first completions or predictions.
 *
 * [keepsTypedWord]: Space keeps the typed word, and the two other slots are corrections offered
 * for a tap only, so none is bold (iOS `.candidates`, #388).
 *
 * With [LocalSuggestionCapsules] on (#434), the bar is drawn as iOS 2.1's ([CapsuleSuggestionBar]):
 * the same slots and taps, the bold slot in a neutral capsule, the undo chip a blue capsule, and
 * the typed word in quotes beside corrections ([correctsTypedWord] or [keepsTypedWord], #458).
 */
@Composable
fun SuggestionBar(
    currentWord: String,
    suggestions: List<String>,
    onSuggestionSelected: (String, NextWordPredictionToken?) -> Unit,
    onCurrentWordSelected: () -> Unit,
    modifier: Modifier = Modifier,
    mode: SuggestionPresentationMode = SuggestionPresentationMode.COMPLETION,
    predictionToken: NextWordPredictionToken? = null,
    undoOffer: AutocorrectUndoOffer? = null,
    onUndoAutocorrect: () -> Unit = {},
    keepsTypedWord: Boolean = false,
    correctsTypedWord: Boolean = false,
) {
    val capsules = LocalSuggestionCapsules.current
    val bold = boldSlot(mode, undoOffer, keepsTypedWord, suggestions.size)
    val slots = suggestionSlots(currentWord, suggestions, mode, undoOffer)
    val onSlotTap: (Int, String) -> Unit = { index, text ->
        if (mode == SuggestionPresentationMode.SWIPE_PREVIEW) {
            // The word so far goes in on lift; a tap on it does nothing, as on iOS.
        } else if (undoOffer == null && mode == SuggestionPresentationMode.COMPLETION && index == 0) {
            onCurrentWordSelected()
        } else {
            onSuggestionSelected(text, predictionToken.takeIf { mode == SuggestionPresentationMode.PREDICTION })
        }
    }

    if (capsules) {
        val shown = if (typedWordQuoted(mode, undoOffer, keepsTypedWord, correctsTypedWord)) {
            quoteTypedWord(slots)
        } else {
            slots
        }
        // A swipe's other readings are offered for a tap only: none sits in the capsule (iOS `capsuleKind`).
        val pending = bold.takeIf { mode != SuggestionPresentationMode.SWIPE_ALTERNATIVES }
        CapsuleSuggestionBar(shown, pendingSlot = pending, undoOffer, onSlotTap, onUndoAutocorrect, modifier)
        return
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        slots.forEachIndexed { index, text ->
            if (undoOffer != null && index == 0) {
                AutocorrectUndoChip(undoOffer, onUndoAutocorrect, Modifier.weight(1f))
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .then(
                            if (text.isNotEmpty() && mode != SuggestionPresentationMode.SWIPE_PREVIEW) {
                                Modifier.clickable(role = Role.Button) { onSlotTap(index, text) }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (text.isNotEmpty()) {
                        SuggestionText(
                            text = text,
                            fontWeight = if (index == bold) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
            // The word so far stands alone, without dividers beside it (iOS shows it as the only word).
            if (index < 2 && mode != SuggestionPresentationMode.SWIPE_PREVIEW) SlotDivider()
        }
    }
}

/**
 * The slot drawn bold, the word Space writes: the first completion or correction, or none when an
 * undo chip, predictions, or corrections Space does not apply fill the bar. A swipe's word so far
 * and its likeliest other reading sit bold in the centre slot, as iOS draws them (#432); a swipe's
 * only other reading ([suggestionCount] 1) is centred but not bold, as iOS's slot 0.
 */
internal fun boldSlot(
    mode: SuggestionPresentationMode,
    undoOffer: AutocorrectUndoOffer?,
    keepsTypedWord: Boolean,
    suggestionCount: Int = 0,
): Int? = when (mode) {
    SuggestionPresentationMode.COMPLETION -> if (undoOffer == null && !keepsTypedWord) 1 else null
    SuggestionPresentationMode.PREDICTION -> null
    SuggestionPresentationMode.SWIPE_PREVIEW -> 1
    SuggestionPresentationMode.SWIPE_ALTERNATIVES -> if (suggestionCount >= 2) 1 else null
}

/**
 * Whether slot 0, the typed word, is drawn in quotes: beside corrections, whether Space applies
 * one ([correctsTypedWord]) or keeps the word ([keepsTypedWord]), iOS `SuggestionBarView.displayText`
 * in `.corrections` and `.candidates` (#458). It reads "keep what I typed".
 */
internal fun typedWordQuoted(
    mode: SuggestionPresentationMode,
    undoOffer: AutocorrectUndoOffer?,
    keepsTypedWord: Boolean,
    correctsTypedWord: Boolean,
): Boolean = undoOffer == null && mode == SuggestionPresentationMode.COMPLETION && (keepsTypedWord || correctsTypedWord)

/** [slots] with slot 0 in “ ”, as drawn only: a tap on it still writes the typed word, unquoted. */
internal fun quoteTypedWord(slots: List<String>): List<String> =
    slots.mapIndexed { index, text -> if (index == 0 && text.isNotEmpty()) "\u201C$text\u201D" else text }

/** The three slot texts, "" for an empty slot; slot 0 is the undo chip when [undoOffer] is set. */
internal fun suggestionSlots(
    currentWord: String,
    suggestions: List<String>,
    mode: SuggestionPresentationMode,
    undoOffer: AutocorrectUndoOffer?,
): List<String> = when {
    undoOffer != null -> listOf(undoOffer.original) + suggestions.take(2)
    mode == SuggestionPresentationMode.COMPLETION -> listOf(currentWord) + suggestions.take(2)
    mode == SuggestionPresentationMode.SWIPE_PREVIEW -> listOf("", suggestions.firstOrNull().orEmpty())
    // A swipe's only other reading stands in the middle of the bar, as iOS lays out a lone word.
    mode == SuggestionPresentationMode.SWIPE_ALTERNATIVES && suggestions.size == 1 -> listOf("", suggestions[0])
    else -> suggestions.take(3)
}.let { it + List(3 - it.size) { "" } }

/**
 * A suggestion on one line. With a large font, a word too wide for its slot is drawn smaller,
 * down to its size at the default font, before it is cut with « … » (#350): the slots are a third
 * of the bar each, and at 1.3× « Bonjours » became « Bonjou… » on a 341 dp screen. LatinIME
 * likewise squeezes a suggestion (`MIN_TEXT_XSCALE`) before it ellipsizes it.
 */
@Composable
private fun SuggestionText(text: String, fontWeight: FontWeight) {
    val style = LocalTextStyle.current.copy(
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = SUGGESTION_FONT_SIZE,
        fontWeight = fontWeight,
    )
    val measurer = rememberTextMeasurer()
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val available = constraints.maxWidth
        val scale = remember(text, style, measurer, available, fontScale) {
            suggestionTextScale(available, fontScale) { scale ->
                measurer.measure(
                    text,
                    style.copy(fontSize = SUGGESTION_FONT_SIZE * scale),
                    maxLines = 1,
                    softWrap = false,
                ).size.width
            }
        }
        Text(
            text = text,
            style = style.copy(fontSize = SUGGESTION_FONT_SIZE * scale),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The size factor of a suggestion in a slot [available] px wide, given its width at a factor
 * ([widthAt]): 1 when it fits, otherwise the largest factor that fits, but never below its size
 * at the default font (1 / [fontScale]) times [minScale]; past that floor the text is ellipsized.
 * At the default font and a [minScale] of 1 it is always 1 (#350); the capsule bar shrinks a word
 * to 15/17 first, as iOS does (#434).
 *
 * Text width does not scale exactly with the font size (glyph positions are rounded), so each
 * candidate is measured rather than derived from the full-size width.
 */
internal fun suggestionTextScale(
    available: Int,
    fontScale: Float,
    minScale: Float = 1f,
    widthAt: (Float) -> Int,
): Float {
    val floor = minOf(1f, 1f / fontScale) * minScale
    val fullWidth = widthAt(1f)
    if (fullWidth <= available || floor >= 1f) return 1f
    var scale = maxOf(floor, available.toFloat() / fullWidth)
    while (scale > floor && widthAt(scale) > available) {
        scale = maxOf(floor, scale - SCALE_STEP)
    }
    return scale
}

private const val SCALE_STEP = 0.02f

private val SUGGESTION_FONT_SIZE = 14.sp

@Composable
private fun SlotDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(20.dp)
            .background(LocalDictusColors.current.borderSubtle),
    )
}

/**
 * The typed word and the U-turn arrow on an accent-tinted rounded rectangle, iOS
 * `SuggestionBarView.undoChip(word:)`. It pulses when a correction is applied, the only feedback
 * of a correction since it plays no haptic (iOS #224): an instant rise to 0.35 and a 1.05 scale,
 * then a 0.45 s ease back to the resting 0.12 tint (`triggerUndoPulse`).
 */
@Composable
private fun AutocorrectUndoChip(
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
            .height(36.dp)
            .clickable(onClick = onUndoAutocorrect)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onUndoAutocorrect(); true }
            }
            .padding(horizontal = 4.dp, vertical = 3.dp)
            .graphicsLayer {
                val scale = 1f + (UNDO_PULSE_SCALE - 1f) * pulse.value
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(8.dp))
            .background(
                DictusColors.Accent.copy(
                    alpha = UNDO_REST_ALPHA + (UNDO_PULSE_ALPHA - UNDO_REST_ALPHA) * pulse.value,
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_undo),
                contentDescription = null,
                tint = DictusColors.Accent,
                // SF arrow.uturn.backward at 12 pt semibold.
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = offer.original,
                color = DictusColors.Accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// iOS SuggestionBarView.undoChip and triggerUndoPulse.
internal const val UNDO_REST_ALPHA = 0.12f
internal const val UNDO_PULSE_ALPHA = 0.35f
internal const val UNDO_PULSE_SCALE = 1.05f
internal const val UNDO_PULSE_HOLD_MS = 80L
internal const val UNDO_PULSE_EASE_MS = 450
