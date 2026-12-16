package dev.pivisolutions.dictus.ime.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import androidx.compose.material3.MaterialTheme
import dev.pivisolutions.dictus.ime.R
import dev.pivisolutions.dictus.core.R as CoreR
import dev.pivisolutions.dictus.ime.haptics.HapticHelper
import dev.pivisolutions.dictus.ime.input.AutocorrectUndoOffer
import dev.pivisolutions.dictus.ime.input.DictationNotice
import dev.pivisolutions.dictus.ime.input.NextWordPredictionToken
import kotlin.math.PI

/**
 * The keyboard's single top bar (#139), iOS `ToolbarView.dictationBar`: ☰ on the left, one
 * centre slot, the mic pill on the right. The centre slot holds the dictation notice, the undo
 * pill, the suggestions or the Paste pill, by [ToolbarCentreSlot]'s priority; all but Paste take
 * ☰'s place.
 *
 * ☰ keeps the Android actions of the language control it replaces until #209 and #191 land: a
 * tap cycles Dictus's correction language, a hold opens Dictus Settings. The active language
 * stays on the space bar. With [keyboardPanelEnabled] (#191, debug switch) the tap opens the
 * keyboard panel instead, and while [isPanelOpen] the bar is iOS `ToolbarView.panelBar`: ✕ where ☰
 * sits, the gear at the other end, no centre slot and no mic.
 * While the keyboard offers a shared voice note ([menuHalo], #428) ☰ wears the mic's halo and its
 * tap opens the voice note reader instead (iOS `ToolbarView.hamburgerButton`, `ringed`). iOS gives
 * the tap to the reader always and moves the panel to a long press; Android keeps its ☰ tap, which
 * every user relies on, and gives it to the reader only while a note is waiting.
 * Mic pill ported from iOS `AnimatedMicButton(isPill: true, animatesIdleGlow: false)` (#239):
 * a 56x36 capsule inside the 66x46 `DictusHalo` glass ring, which stays still in the keyboard.
 * The ring sits 8dp from the bar's end, as ☰ does from its start (#358).
 *
 * Press motion ported from iOS `AnimatedMicButton` (#24). Recording and transcribing replace
 * this row with their own screens, so the pill only adds the press feedback.
 */
@Composable
fun KeyboardToolbar(
    onCycleLanguage: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onMicTap: () -> Unit = {},
    isRecording: Boolean = false,
    isTranscribing: Boolean = false,
    isMicEnabled: Boolean = true,
    currentWord: String = "",
    suggestions: List<String> = emptyList(),
    suggestionMode: SuggestionPresentationMode = SuggestionPresentationMode.COMPLETION,
    keepsTypedWord: Boolean = false,
    correctsTypedWord: Boolean = false,
    isCompletionPending: Boolean = false,
    onSuggestionSelected: (String, NextWordPredictionToken?) -> Unit = { _, _ -> },
    onCurrentWordSelected: () -> Unit = {},
    predictionToken: NextWordPredictionToken? = null,
    isDictationUndoAvailable: Boolean = false,
    onUndoDictation: () -> Unit = {},
    dictationNotice: DictationNotice.Message? = null,
    onRequestMicrophone: () -> Unit = {},
    isAppDictationInProgress: Boolean = false,
    autocorrectUndo: AutocorrectUndoOffer? = null,
    onUndoAutocorrect: () -> Unit = {},
    offersPaste: Boolean = false,
    onPaste: () -> Unit = {},
    offersPasteTranscription: Boolean = false,
    onPasteTranscription: () -> Unit = {},
    keyboardPanelEnabled: Boolean = false,
    isPanelOpen: Boolean = false,
    onPanelToggle: () -> Unit = {},
    menuHalo: Boolean = false,
    onOpenVoiceNotes: () -> Unit = {},
) {
    if (isPanelOpen) {
        KeyboardPanelBar(onClose = onPanelToggle, onOpenSettings = onOpenSettings, modifier = modifier)
        return
    }
    val view = LocalView.current
    // The gesture handler below outlives recompositions: it reads the latest switch and actions
    // here, so a switch read from the DataStore after the first touch still takes effect.
    val menuTap by rememberUpdatedState(
        when {
            menuHalo -> onOpenVoiceNotes
            keyboardPanelEnabled -> onPanelToggle
            else -> onCycleLanguage
        },
    )
    val menuLongPress by rememberUpdatedState(onOpenSettings)
    val micInteraction = remember { MutableInteractionSource() }
    val isMicPressed by micInteraction.collectIsPressedAsState()
    val pressProgress = animateFloatAsState(
        targetValue = if (isMicPressed) 1f else 0f,
        animationSpec = MicPressSpring,
        label = "micPress",
    )
    // The haptic lands on touch-down (#24); the tap itself still waits for the release.
    LaunchedEffect(micInteraction) {
        micInteraction.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press) HapticHelper.performMicHaptic(view)
        }
    }
    // iOS fill and halo per status (AnimatedMicButton buttonFillColor / ringEffect).
    val activeMicColor = when {
        isRecording -> DictusColors.Recording
        isTranscribing -> DictusColors.AccentHighlight.copy(alpha = 0.5f)
        else -> DictusColors.Accent
    }
    // Greyed during an app dictation (#248).
    val micColor = if (isMicEnabled) activeMicColor else activeMicColor.copy(alpha = 0.35f)
    val haloStroke = when {
        isRecording -> DictusColors.Recording.copy(alpha = 0.5f)
        isTranscribing -> DictusColors.Accent.copy(alpha = 0.4f)
        // 0.45: the iOS keyboard's still glow, midpoint of the app's 0.3-0.6 breathing.
        else -> DictusColors.Accent.copy(alpha = 0.45f)
    }
    val haloStrokeWidth = if (isRecording) 3.dp else 2.dp
    val haloFill = keyboardGlass().fill
    // Resolved here: the semantics block below is not composable.
    val menuDescription = stringResource(R.string.ime_menu_description)
    val cycleLanguageLabel = stringResource(R.string.ime_language_key_cycle_action)
    val openVoiceNotesLabel = stringResource(R.string.ime_voice_note_open_reader)
    val openSettingsLabel = stringResource(R.string.ime_language_key_settings_action)

    val centreSlot = ToolbarCentreSlot.resolve(
        notice = dictationNotice,
        appDictationInProgress = isAppDictationInProgress,
        offersDictationUndo = isDictationUndoAvailable,
        hasSuggestions = ToolbarCentreSlot.hasSuggestions(
            suggestions,
            autocorrectUndo,
            pendingWord = ToolbarCentreSlot.pendingWord(isCompletionPending, suggestionMode, currentWord),
        ),
        offersPaste = offersPaste,
        offersPasteTranscription = offersPasteTranscription,
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TOOLBAR_HEIGHT)
            .background(MaterialTheme.colorScheme.background)
            // iOS pushes the content down 4 pt so the mic halo clears the bar's top edge.
            .padding(start = 8.dp, end = 8.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!centreSlot.evictsHamburger) {
            // ☰, iOS barIcon: a glass capsule the mic pill's size, in a 44dp-tall touch target.
            // One down haptic, then mutually exclusive tap/long-press actions.
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(44.dp)
                    .semantics {
                        contentDescription = menuDescription
                        // The panel's tap has no custom label: TalkBack reads « Menu du clavier ».
                        onClick(
                            when {
                                menuHalo -> openVoiceNotesLabel
                                keyboardPanelEnabled -> null
                                else -> cycleLanguageLabel
                            },
                        ) {
                            HapticHelper.performKeyHaptic(view)
                            menuTap()
                            true
                        }
                        onLongClick(openSettingsLabel) {
                            HapticHelper.performKeyHaptic(view)
                            onOpenSettings()
                            true
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                HapticHelper.performKeyHaptic(view)
                                tryAwaitRelease()
                            },
                            onTap = { menuTap() },
                            onLongPress = { menuLongPress() },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(36.dp)
                        .then(
                            // iOS `DictusHalo` at the mic's resting 0.45, 2 pt: a note is waiting.
                            if (menuHalo) {
                                Modifier.drawBehind {
                                    val stroke = 2.dp.toPx()
                                    val inset = MENU_HALO_OUTSET.toPx() - stroke / 2
                                    val halo = CircleShape.createOutline(
                                        Size(size.width + 2 * inset, size.height + 2 * inset),
                                        layoutDirection,
                                        this,
                                    )
                                    translate(-inset, -inset) {
                                        drawOutline(halo, DictusColors.Accent.copy(alpha = 0.45f), style = Stroke(stroke))
                                    }
                                }
                            } else {
                                Modifier
                            },
                        )
                        .clip(CircleShape)
                        .keyboardGlass(CircleShape)
                        .testTag("ime_menu"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_menu),
                        contentDescription = null,
                        // The three lines in the halo's blue, iOS: « notes are here » even where the ring reads faintly.
                        tint = if (menuHalo) DictusColors.Accent else keyboardGlass().iconSecondary,
                        // SF line.3.horizontal at 17 pt, as iOS draws it.
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        when (centreSlot) {
            is ToolbarCentreSlot.Error -> when (centreSlot.notice) {
                DictationNotice.Message.NoWordsDetected -> DictationNoticeText(CoreR.string.dictation_no_words_detected)
                DictationNotice.Message.Failed -> DictationNoticeText(CoreR.string.dictation_failed)
                DictationNotice.Message.CallHoldsMicrophone -> DictationNoticeText(CoreR.string.dictation_call_holds_microphone)
                DictationNotice.Message.MicrophoneRefused -> {
                    DictationNoticeText(R.string.ime_mic_refused_notice)
                    ToolbarAccentPill(
                        text = stringResource(R.string.ime_mic_refused_action),
                        description = stringResource(R.string.ime_mic_refused_action),
                        onClick = onRequestMicrophone,
                    )
                }
            }
            ToolbarCentreSlot.AppDictationInProgress -> DictationNoticeText(R.string.ime_app_dictation_in_progress)
            ToolbarCentreSlot.PasteTranscription -> {
                // iOS `ToolbarView.pasteTranscriptionPill` (develop 4a34f34, l. 326-329 and 933-957):
                // centred in the slot, the undo's tokens, SF doc.on.clipboard. It never shows the text.
                Spacer(modifier = Modifier.weight(1f))
                ToolbarAccentPill(
                    text = stringResource(R.string.ime_paste_transcription),
                    description = stringResource(R.string.ime_paste_transcription_description),
                    iconRes = R.drawable.ic_paste,
                    onClick = onPasteTranscription,
                )
                Spacer(modifier = Modifier.weight(1f))
            }
            ToolbarCentreSlot.DictationUndo -> {
                // iOS `ToolbarView.dictationUndoButton`, with SF arrow.uturn.backward at 13 pt semibold.
                ToolbarAccentPill(
                    text = stringResource(R.string.ime_undo_dictation),
                    description = stringResource(R.string.ime_undo_dictation_description),
                    iconRes = R.drawable.ic_undo,
                    onClick = onUndoDictation,
                )
                Spacer(modifier = Modifier.weight(1f))
            }
            ToolbarCentreSlot.Suggestions -> SuggestionBar(
                currentWord = currentWord,
                suggestions = suggestions,
                mode = suggestionMode,
                keepsTypedWord = keepsTypedWord,
                correctsTypedWord = correctsTypedWord,
                onSuggestionSelected = onSuggestionSelected,
                predictionToken = predictionToken,
                onCurrentWordSelected = onCurrentWordSelected,
                undoOffer = autocorrectUndo,
                onUndoAutocorrect = onUndoAutocorrect,
                modifier = Modifier.weight(1f),
            )
            ToolbarCentreSlot.Paste -> {
                // iOS `ToolbarView.pasteButton` (#634) is the system UIPasteControl, icon and title;
                // Android has no such control, so it is the bar's own pill, as the undo.
                ToolbarAccentPill(
                    text = stringResource(R.string.ime_paste),
                    description = stringResource(R.string.ime_paste_description),
                    iconRes = R.drawable.ic_paste,
                    onClick = onPaste,
                )
                Spacer(modifier = Modifier.weight(1f))
            }
            ToolbarCentreSlot.Empty -> Spacer(modifier = Modifier.weight(1f))
        }

        // Mic pill (right): the halo draws 5dp around it, inside the bar's 52dp. iOS counts the
        // ring in the button's frame; here it is drawn outside the pill, so the end padding makes
        // room for it and the ring keeps ☰'s 8dp to the edge (#358), instead of 3dp.
        Box(
            modifier = Modifier
                .padding(end = MIC_HALO_OUTSET)
                .width(56.dp)
                .height(36.dp)
                .graphicsLayer {
                    val progress = pressProgress.value
                    val scale = 1f - (1f - MIC_PRESSED_SCALE) * progress
                    scaleX = scale
                    scaleY = scale
                    alpha = 1f - (1f - MIC_PRESSED_ALPHA) * progress
                }
                .drawBehind {
                    // Stroke inside the 66x46 ring so it stays clear of the bar's edges and the keys.
                    val stroke = haloStrokeWidth.toPx()
                    val inset = MIC_HALO_OUTSET.toPx() - stroke / 2
                    val halo = CircleShape.createOutline(
                        Size(size.width + 2 * inset, size.height + 2 * inset),
                        layoutDirection,
                        this,
                    )
                    translate(-inset, -inset) {
                        drawOutline(halo, haloFill)
                        drawOutline(halo, haloStroke, style = Stroke(stroke))
                    }
                }
                .clip(CircleShape)
                .background(micColor)
                .clickable(
                    interactionSource = micInteraction,
                    // iOS GlassPressStyle replaces the Material ripple on this pill.
                    indication = null,
                    enabled = isMicEnabled,
                ) {
                    onMicTap()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_mic),
                // The disabled mic says why, as the suggestion bar does (#252).
                contentDescription = if (isMicEnabled) {
                    stringResource(R.string.mic_button_description)
                } else {
                    stringResource(R.string.mic_button_app_dictation_description)
                },
                tint = Color.White,
                // 20dp draws the glyph 16dp tall, as SF mic.fill at 14 pt in the iOS pill.
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * iOS `ToolbarView.panelBar` (#191): ✕ on the left, at ☰'s place and size so ☰ becomes ✕ with no
 * geometry change, the gear at the right end. Same 52dp as the bar it replaces.
 *
 * No « Dictus Pro » pill: iOS shows it only while the paywall is visible, and
 * `PremiumFlags.PAYWALL_VISIBLE` is false on Android until Play Billing (#5).
 */
@Composable
private fun KeyboardPanelBar(
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TOOLBAR_HEIGHT)
            .background(MaterialTheme.colorScheme.background)
            .padding(start = 8.dp, end = 8.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelBarIcon(
            iconRes = R.drawable.ic_close,
            description = stringResource(R.string.ime_panel_close),
            width = 56.dp,
            onClick = onClose,
        )
        Spacer(modifier = Modifier.weight(1f))
        PanelBarIcon(
            iconRes = R.drawable.ic_settings,
            description = stringResource(R.string.ime_panel_open_dictus),
            width = 36.dp,
            onClick = onOpenSettings,
        )
    }
}

/**
 * iOS `barIcon`: a glass shape 36dp tall, a capsule [width] wide (the ✕, the mic pill's size) or a
 * circle (the gear), inside a touch target at least 44dp on each axis.
 */
@Composable
internal fun PanelBarIcon(
    @DrawableRes iconRes: Int,
    description: String,
    width: Dp,
    onClick: () -> Unit,
    tint: Color = keyboardGlass().iconSecondary,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Box(
        modifier = modifier
            .width(maxOf(width, 44.dp))
            .height(44.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                HapticHelper.performKeyHaptic(view)
                onClick()
            }
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick {
                    HapticHelper.performKeyHaptic(view)
                    onClick()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(width)
                .height(36.dp)
                .clip(CircleShape)
                .keyboardGlass(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The bar's one-tap action, an accent-tinted capsule 36dp tall in a 44dp touch target. */
@Composable
private fun ToolbarAccentPill(
    text: String,
    description: String,
    onClick: () -> Unit,
    @DrawableRes iconRes: Int? = null,
) {
    val view = LocalView.current
    Box(
        modifier = Modifier
            .height(44.dp)
            .clickable {
                HapticHelper.performKeyHaptic(view)
                onClick()
            }
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onClick(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(CircleShape)
                .background(DictusColors.Accent.copy(alpha = 0.12f))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = DictusColors.Accent,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = text,
                color = DictusColors.Accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/**
 * A dictation that inserted nothing (#153, #182) or an app dictation in progress (#248).
 * Grey for a failure too, like the iOS toolbar: a red line right after the red recording
 * overlay reads as an alarm. Two lines, as iOS allows, because the failure sentence is an
 * instruction that one line would cut. A polite live region so TalkBack users hear it too.
 */
@Composable
private fun RowScope.DictationNoticeText(@StringRes text: Int) {
    Text(
        text = stringResource(text),
        color = LocalDictusColors.current.textSecondary,
        fontSize = 13.sp,
        lineHeight = 15.sp,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .weight(1f)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 4.dp),
    )
}

// iOS ToolbarView.toolbarHeight.
internal val TOOLBAR_HEIGHT = 52.dp

// The ☰ halo sits 3dp off the capsule, inside the bar's 8dp start margin.
private val MENU_HALO_OUTSET = 3.dp

// How far the mic's halo reaches past the pill: the 66x46 ring around the 56x36 pill.
internal val MIC_HALO_OUTSET = 5.dp

// iOS GlassPressStyle(pressedScale: 0.88, pressedOpacity: 0.85) as AnimatedMicButton uses it.
private const val MIC_PRESSED_SCALE = 0.88f
private const val MIC_PRESSED_ALPHA = 0.85f

// SwiftUI .spring(response: 0.3, dampingFraction: 0.6): stiffness = (2π / response)², mass 1.
private val MicPressSpring = spring<Float>(
    dampingRatio = 0.6f,
    stiffness = ((2 * PI / 0.3) * (2 * PI / 0.3)).toFloat(),
)

