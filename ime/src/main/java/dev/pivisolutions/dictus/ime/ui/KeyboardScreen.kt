package dev.pivisolutions.dictus.ime.ui

import dev.pivisolutions.dictus.ime.input.DeleteSwipeMove
import dev.pivisolutions.dictus.ime.input.DeleteWordSwipe
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.core.theme.ThemeMode
import dev.pivisolutions.dictus.ime.model.KeyDefinition
import dev.pivisolutions.dictus.ime.model.KeyboardLayer
import dev.pivisolutions.dictus.ime.model.KeyType
import dev.pivisolutions.dictus.ime.model.ShiftState
import dev.pivisolutions.dictus.ime.model.SymbolsRun
import dev.pivisolutions.dictus.ime.input.AutocorrectUndoOffer
import dev.pivisolutions.dictus.ime.input.AutoCapSignal
import dev.pivisolutions.dictus.ime.model.FrenchAdaptiveKey
import dev.pivisolutions.dictus.ime.input.DictationNotice
import dev.pivisolutions.dictus.ime.input.NextWordPredictionToken
import dev.pivisolutions.dictus.ime.input.ReturnKeyStyle
import dev.pivisolutions.dictus.ime.language.KeyboardLayout
import dev.pivisolutions.dictus.ime.language.KeyboardPanelState
import dev.pivisolutions.dictus.ime.language.LanguageProfile
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.language.frenchLanguageProfile
import timber.log.Timber

/**
 * Root composable for the Dictus keyboard.
 *
 * Manages all keyboard state (layer, shift, caps lock) and
 * routes key press events to the appropriate InputConnection callbacks
 * provided by DictusImeService.
 *
 * Total height: 52.dp (toolbar) + the key area (keys or emoji picker), in every state (#139): like
 * iOS, no state changes the keyboard's height. Both come from [LocalKeyboardSizing] (#127).
 *
 * The emoji picker state is hoisted to DictusImeService so that back key
 * dismissal can be handled via onKeyDown override (BackHandler does not work
 * in IME context).
 */
@Composable
fun KeyboardScreen(
    onCommitText: (String) -> Unit,
    onDeleteBackward: () -> Unit,
    onDeleteWordBackward: () -> Unit = onDeleteBackward,
    onDeleteSwipeMove: (DeleteSwipeMove) -> DeleteWordSwipe.Change? = { null },
    onDeleteSwipeEnd: () -> Unit = {},
    onSendReturn: () -> Unit,
    languageProfile: LanguageProfile = frenchLanguageProfile,
    onCycleLanguage: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onMicTap: () -> Unit = {},
    // False only during an app dictation (#248); never tied to a model load (#247).
    isMicEnabled: Boolean = true,
    isEmojiPickerOpen: Boolean = false,
    onEmojiToggle: () -> Unit = {},
    onEmojiSelected: (String) -> Unit = {},
    currentWord: String = "",
    suggestions: List<String> = emptyList(),
    suggestionMode: SuggestionPresentationMode = SuggestionPresentationMode.COMPLETION,
    keepsTypedWord: Boolean = false,
    correctsTypedWord: Boolean = false,
    isCompletionPending: Boolean = false,
    onSuggestionSelected: (String, NextWordPredictionToken?) -> Unit = { _, _ -> },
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
    onCurrentWordSelected: () -> Unit = {},
    themeMode: ThemeMode = ThemeMode.DARK,
    onKeySound: (KeyType) -> Unit = {},
    onMoveCursor: (Int) -> Unit = {},
    // The trackpad went up (negative) or down by rows (#567).
    onMoveCursorRows: (Int) -> Unit = {},
    // The space bar armed (true) or released (false) the trackpad.
    onTrackpadActiveChange: (Boolean) -> Unit = {},
    keyboardLayout: String = "azerty",  // NEW — AZERTY/QWERTY from DataStore
    frenchAdaptiveKeyState: FrenchAdaptiveKey.State = FrenchAdaptiveKey.DEFAULT,
    onFrenchAdaptiveKey: () -> Unit = {},
    onFrenchAdaptiveVariant: (String) -> Unit = {},
    autoCapSignal: AutoCapSignal? = null,
    // Bumped by the service each time the keyboard is hidden, so the next opening starts afresh.
    keyboardSession: Int = 0,
    returnKeyStyle: ReturnKeyStyle = ReturnKeyStyle.NEWLINE,
    // A swipe read [readings], best first (#432): the best goes in with the shift as the finger lifted.
    onSwipedWord: (readings: List<String>, shifted: Boolean, capsLock: Boolean) -> Unit = { _, _, _ -> },
    // The keyboard panel (#191): a tap on ☰ opens it only with its debug switch on.
    keyboardPanelEnabled: Boolean = false,
    isPanelOpen: Boolean = false,
    onPanelToggle: () -> Unit = {},
    panelState: KeyboardPanelState = KeyboardPanelState(emptyList()),
    onSelectPanelLanguage: (SupportedLanguage) -> Unit = {},
    onSelectPanelLayout: (KeyboardLayout, SupportedLanguage) -> Unit = { _, _ -> },
    // A shared voice note is waiting (#428): ☰ glows and its tap opens the reader.
    menuHalo: Boolean = false,
    onOpenVoiceNotes: () -> Unit = {},
) {
    // Keyboard state — the keyboard always opens on letters (#288, no "open on 123" setting).
    var currentLayer by remember { mutableStateOf(KeyboardLayer.LETTERS) }
    var shiftState by remember { mutableStateOf(ShiftState()) }
    // A space that ends a run of symbols returns to letters (#286).
    var symbolsRun by remember { mutableStateOf(SymbolsRun()) }
    val isShifted = shiftState.isShifted
    val isCapsLock = shiftState.isCapsLock
    var isTrackpadActive by remember { mutableStateOf(false) }
    // keyboardLayout comes from DataStore via DictusImeService.
    // remember(keyboardLayout) resets the state when the preference changes in Settings,
    // so the user sees the new layout immediately without restarting the keyboard.
    var currentLayout by remember(keyboardLayout) { mutableStateOf(keyboardLayout) }

    // Track last tap time for double-tap shift detection
    var lastShiftTapTime by remember { mutableStateOf(0L) }

    // The service re-evaluates autocapitalization after every editor change (#213). The effect
    // runs after the key handler, so a letter's one-shot unshift happens before the new decision.
    LaunchedEffect(autoCapSignal) {
        autoCapSignal?.let { shiftState = shiftState.afterAutoCapCheck(it.shouldCapitalize) }
    }

    // Each opening (hide/show, field change) starts on letters, never on 123 or #+= (#291).
    LaunchedEffect(keyboardSession) {
        currentLayer = KeyboardLayer.LETTERS
        symbolsRun = symbolsRun.afterKeyboardShown()
    }

    DictusTheme(themeMode = themeMode, iosLightKeyboard = LocalLightKeyboardIosColors.current) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            // Single toolbar (52.dp, #139): ☰, centre slot, mic.
            KeyboardToolbar(
                onCycleLanguage = onCycleLanguage,
                onOpenSettings = onOpenSettings,
                onMicTap = onMicTap,
                isRecording = false,
                isMicEnabled = isMicEnabled,
                currentWord = currentWord,
                suggestions = suggestions,
                suggestionMode = suggestionMode,
                keepsTypedWord = keepsTypedWord,
                correctsTypedWord = correctsTypedWord,
                isCompletionPending = isCompletionPending,
                onSuggestionSelected = onSuggestionSelected,
                onCurrentWordSelected = onCurrentWordSelected,
                predictionToken = predictionToken,
                isDictationUndoAvailable = isDictationUndoAvailable,
                onUndoDictation = onUndoDictation,
                dictationNotice = dictationNotice,
                onRequestMicrophone = onRequestMicrophone,
                isAppDictationInProgress = isAppDictationInProgress,
                autocorrectUndo = autocorrectUndo,
                onUndoAutocorrect = onUndoAutocorrect,
                offersPaste = offersPaste,
                onPaste = onPaste,
                offersPasteTranscription = offersPasteTranscription,
                onPasteTranscription = onPasteTranscription,
                keyboardPanelEnabled = keyboardPanelEnabled,
                isPanelOpen = isPanelOpen,
                onPanelToggle = onPanelToggle,
                menuHalo = menuHalo,
                onOpenVoiceNotes = onOpenVoiceNotes,
            )

            // Emoji picker in the key area, under the toolbar, as iOS KeyboardRootView
            // (#139): the keyboard's height never changes.
            if (isEmojiPickerOpen) {
                EmojiPickerScreen(
                    onEmojiSelected = { emoji ->
                        onEmojiSelected(emoji)
                        // Stay in emoji picker for rapid emoji entry (don't auto-dismiss)
                    },
                    onReturnToKeyboard = onEmojiToggle,
                    onDeleteBackward = onDeleteBackward,
                    keyboardLayout = currentLayout,
                    languageCode = languageProfile.code,
                    onKeySound = onKeySound,
                )
            } else if (isPanelOpen) {
                // The keyboard panel in the key area, at its height (#191, iOS KeyboardAreaMode.panel).
                KeyboardPanel(
                    state = panelState,
                    onSelectLanguage = onSelectPanelLanguage,
                    onSelectLayout = onSelectPanelLayout,
                )
            } else {
                // Four rows of LocalKeyboardSizing's height, five with the number row (#135), plus
                // the grid's 2 + 2 dp (#127).
                KeyboardView(
                    layer = currentLayer,
                    isShifted = isShifted,
                    isCapsLock = isCapsLock,
                    layout = currentLayout,
                    languageProfile = languageProfile,
                    onDeleteWord = onDeleteWordBackward,
                    onDeleteSwipeMove = onDeleteSwipeMove,
                    onDeleteSwipeEnd = onDeleteSwipeEnd,
                    onKeySound = onKeySound,
                    labelsVisible = !isTrackpadActive,
                    onTrackpadActiveChange = {
                        isTrackpadActive = it
                        onTrackpadActiveChange(it)
                    },
                    onTrackpadMove = onMoveCursor,
                    onTrackpadMoveRows = onMoveCursorRows,
                    frenchAdaptiveKeyState = frenchAdaptiveKeyState,
                    returnKeyStyle = returnKeyStyle,
                    onKeyPress = { key ->
                        handleKeyPress(
                            key = key,
                            isShifted = isShifted,
                            currentLayer = currentLayer,
                            lastShiftTapTime = lastShiftTapTime,
                            onCommitText = onCommitText,
                            onDeleteBackward = onDeleteBackward,
                            onSendReturn = onSendReturn,
                            onEmojiToggle = onEmojiToggle,
                            onFrenchAdaptiveKey = onFrenchAdaptiveKey,
                            onShiftTapped = { isDoubleTap, tapTime ->
                                shiftState = shiftState.afterShiftTap(isDoubleTap)
                                lastShiftTapTime = tapTime
                                Timber.d(
                                    "Shift toggled: %s, CapsLock: %s",
                                    shiftState.isShifted,
                                    shiftState.isCapsLock,
                                )
                            },
                            onLayerChanged = { layer ->
                                symbolsRun = symbolsRun.afterLayerSwitch(currentLayer, layer, shiftState.isCapsLock)
                                currentLayer = layer
                                Timber.d("Layer switched to: %s", layer)
                            },
                            onAutoUnshift = {
                                // Turn off shift after typing a character (unless caps lock)
                                shiftState = shiftState.afterLetterTyped()
                            },
                            onCharacterTyped = {
                                symbolsRun = symbolsRun.afterCharacterTyped(currentLayer)
                            },
                            onBeforeSpace = {
                                symbolsRun.onSpace(currentLayer)?.let { ret ->
                                    symbolsRun = ret.run
                                    shiftState = ret.shiftState
                                    currentLayer = KeyboardLayer.LETTERS
                                    Timber.d("Space returned to letters after symbols")
                                }
                            },
                        )
                    },
                    onAccentSelected = { accent ->
                        onCommitText(accent)
                        shiftState = shiftState.afterLetterTyped()
                    },
                    onFrenchAdaptiveVariant = { accent ->
                        onFrenchAdaptiveVariant(accent)
                        shiftState = shiftState.afterLetterTyped()
                    },
                    onSwipedWord = { readings ->
                        onSwipedWord(readings, isShifted, isCapsLock)
                        // Shift is one-shot, as after a typed letter.
                        shiftState = shiftState.afterLetterTyped()
                    },
                    modifier = Modifier.height(LocalKeyboardSizing.current.keyAreaHeight),
                )
            }
        }
    }
}

/**
 * Handles a key press based on its type.
 *
 * This is extracted as a top-level function (not a lambda) to keep
 * KeyboardScreen composable lean and testable.
 */
private fun handleKeyPress(
    key: KeyDefinition,
    isShifted: Boolean,
    currentLayer: KeyboardLayer,
    lastShiftTapTime: Long,
    onCommitText: (String) -> Unit,
    onDeleteBackward: () -> Unit,
    onSendReturn: () -> Unit,
    onEmojiToggle: () -> Unit = {},
    onFrenchAdaptiveKey: () -> Unit,
    onShiftTapped: (isDoubleTap: Boolean, tapTime: Long) -> Unit,
    onLayerChanged: (KeyboardLayer) -> Unit,
    onAutoUnshift: () -> Unit,
    onCharacterTyped: () -> Unit,
    onBeforeSpace: () -> Unit,
) {
    when (key.type) {
        KeyType.CHARACTER -> {
            val output = if (isShifted) key.output.uppercase() else key.output
            onCommitText(output)
            onAutoUnshift()
            onCharacterTyped()
        }
        KeyType.SPACE -> {
            // The page switches before the space goes in, as on iOS: the autocapitalization
            // check that follows the space then shifts the letters page after ". ".
            onBeforeSpace()
            onCommitText(" ")
        }
        KeyType.RETURN -> {
            onSendReturn()
        }
        KeyType.DELETE -> {
            onDeleteBackward()
        }
        KeyType.SHIFT -> {
            // A second tap within 300 ms toggles caps lock; a single tap toggles shift.
            val now = System.currentTimeMillis()
            onShiftTapped(now - lastShiftTapTime < 300, now)
        }
        KeyType.LAYER_SWITCH -> {
            val newLayer = when (key.label) {
                "ABC" -> KeyboardLayer.LETTERS
                "123" -> KeyboardLayer.NUMBERS
                "#+=" -> KeyboardLayer.SYMBOLS
                else -> KeyboardLayer.LETTERS
            }
            onLayerChanged(newLayer)
        }
        KeyType.EMOJI -> {
            onEmojiToggle()
            Timber.d("Emoji picker toggled")
        }
        KeyType.MIC -> {
            Timber.d("Mic not yet implemented")
        }
        KeyType.ACCENT_ADAPTIVE -> {
            onFrenchAdaptiveKey()
            onAutoUnshift()
        }
        KeyType.KEYBOARD_SWITCH -> {
            // Handled by the service directly
            Timber.d("Keyboard switch requested")
        }
        KeyType.SPACER -> {
            // A layout gap: KeyRow draws no key for it, so it is never pressed.
        }
    }
}
