package dev.pivisolutions.dictus.ime

import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Paint
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.datastore.preferences.core.edit
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowInsetsCompat
import dagger.hilt.android.EntryPointAccessors
import dev.pivisolutions.dictus.core.preferences.NumberRowSetting
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.preferences.SwipeTypingSettings
import dev.pivisolutions.dictus.core.service.DictationController
import dev.pivisolutions.dictus.core.service.DictationSource
import dev.pivisolutions.dictus.core.service.DictationStartGuard
import dev.pivisolutions.dictus.core.service.DictationState
import dev.pivisolutions.dictus.core.service.KeyboardMicTap
import dev.pivisolutions.dictus.core.service.SttEngineState
import dev.pivisolutions.dictus.core.service.TranscriptionOutcome
import dev.pivisolutions.dictus.core.logging.DictationTrace
import dev.pivisolutions.dictus.core.logging.LogCategory
import dev.pivisolutions.dictus.core.logging.PrivacySafeLog
import dev.pivisolutions.dictus.core.navigation.AppLaunchContract
import dev.pivisolutions.dictus.core.navigation.SettingsLaunchAuthorization
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.core.theme.ThemeMode
import dev.pivisolutions.dictus.core.ui.LargeScreen
import dev.pivisolutions.dictus.ime.audio.KeyboardSoundPlayer
import dev.pivisolutions.dictus.ime.bilingual.BilingualAutocorrectSetting
import dev.pivisolutions.dictus.ime.bilingual.KeyboardLanguagePair
import dev.pivisolutions.dictus.ime.bilingual.WordLanguageVote
import dev.pivisolutions.dictus.ime.bilingual.contractionAcrossSpace
import dev.pivisolutions.dictus.ime.di.DictusImeEntryPoint
import dev.pivisolutions.dictus.ime.haptics.HapticHelper
import dev.pivisolutions.dictus.ime.haptics.InsertHaptic
import dev.pivisolutions.dictus.ime.spatial.LocalKeyTouches
import dev.pivisolutions.dictus.ime.spatial.LocalSwipeTrail
import dev.pivisolutions.dictus.ime.spatial.LocalSwipeTyping
import dev.pivisolutions.dictus.ime.spatial.SwipeLexicon
import dev.pivisolutions.dictus.ime.spatial.SwipeTrail
import dev.pivisolutions.dictus.ime.spatial.SwipedWord
import dev.pivisolutions.dictus.ime.spatial.SwipeTyping
import dev.pivisolutions.dictus.ime.spatial.SwipeTypingText
import dev.pivisolutions.dictus.ime.spatial.SpatialAutocorrect
import dev.pivisolutions.dictus.ime.spatial.TypingModel
import dev.pivisolutions.dictus.ime.suggestion.AndroidNativeTrieOpener
import dev.pivisolutions.dictus.ime.suggestion.AndroidSystemSpellChecker
import dev.pivisolutions.dictus.ime.suggestion.EnglishContextChoice
import dev.pivisolutions.dictus.ime.suggestion.NativeTrieSuggestionEngine
import dev.pivisolutions.dictus.ime.suggestion.TypedWordRow
import dev.pivisolutions.dictus.ime.suggestion.SystemSpellingCache
import dev.pivisolutions.dictus.ime.suggestion.TextReplacements
import dev.pivisolutions.dictus.ime.suggestion.UserDictionaryShortcuts
import dev.pivisolutions.dictus.ime.ui.ApostropheReturnTaps
import dev.pivisolutions.dictus.ime.ui.VoiceNoteReaderScreen
import dev.pivisolutions.dictus.ime.voicenotes.KeyboardVoiceNoteReader
import dev.pivisolutions.dictus.ime.ui.KeyboardScreen
import dev.pivisolutions.dictus.ime.ui.LocalApostropheReturnTaps
import dev.pivisolutions.dictus.ime.ui.LocalAccentStripHitTest
import dev.pivisolutions.dictus.ime.ui.LocalIosTypingFixes
import dev.pivisolutions.dictus.ime.ui.LocalSuggestionCapsules
import dev.pivisolutions.dictus.ime.ui.LocalKeyboardSizing
import dev.pivisolutions.dictus.ime.ui.LocalLightKeyboardIosColors
import dev.pivisolutions.dictus.ime.ui.keyboardSizing
import dev.pivisolutions.dictus.ime.ui.usesFullscreenMode
import dev.pivisolutions.dictus.ime.ui.rememberKeyboardSizing
import dev.pivisolutions.dictus.ime.ui.BoundedKeyboardWidth
import dev.pivisolutions.dictus.ime.ui.SuggestionBarTrace
import dev.pivisolutions.dictus.ime.ui.SuggestionPresentationMode
import dev.pivisolutions.dictus.ime.ui.SuggestionTrace
import dev.pivisolutions.dictus.ime.ui.ToolbarCentreSlot
import dev.pivisolutions.dictus.ime.ui.RecordingScreen
import dev.pivisolutions.dictus.ime.ui.TranscribingScreen
import dev.pivisolutions.dictus.ime.input.AutoCapitalization
import dev.pivisolutions.dictus.ime.input.AutoFullStop
import dev.pivisolutions.dictus.ime.input.ClipboardPasteOffer
import dev.pivisolutions.dictus.ime.input.ClipboardSnapshot
import dev.pivisolutions.dictus.ime.input.AutoFullStopInput
import dev.pivisolutions.dictus.ime.input.ReturnKeyStyle
import dev.pivisolutions.dictus.ime.input.AutoCapMode
import dev.pivisolutions.dictus.ime.input.AutoCapSignal
import dev.pivisolutions.dictus.ime.input.AutocorrectAddressRevert
import dev.pivisolutions.dictus.ime.input.AutocorrectInputCoordinator
import dev.pivisolutions.dictus.ime.input.AutocorrectRuntimePolicy
import dev.pivisolutions.dictus.ime.input.AutocorrectSuggestionSnapshot
import dev.pivisolutions.dictus.ime.input.AutocorrectTrigger
import dev.pivisolutions.dictus.ime.input.AutocorrectUndoOffer
import dev.pivisolutions.dictus.ime.input.CorrectionContextExtractor
import dev.pivisolutions.dictus.ime.input.CorrectionLanguageIdentity
import dev.pivisolutions.dictus.ime.input.DictationDelivery
import dev.pivisolutions.dictus.ime.input.DictationFeedback
import dev.pivisolutions.dictus.ime.input.DictationUndo
import dev.pivisolutions.dictus.ime.input.DictationNotice
import dev.pivisolutions.dictus.ime.input.EditorPolicyTracker
import dev.pivisolutions.dictus.ime.input.InputConnectionAutocorrectEditor
import dev.pivisolutions.dictus.ime.input.NextWordPredictionCoordinator
import dev.pivisolutions.dictus.ime.input.NextWordPredictionInsertResult
import dev.pivisolutions.dictus.ime.input.NextWordPredictionToken
import dev.pivisolutions.dictus.ime.input.AutocorrectSpaceDiagnosis
import dev.pivisolutions.dictus.ime.input.AutocorrectSpaceResult
import dev.pivisolutions.dictus.ime.input.ImeServicePrivacyPolicy
import dev.pivisolutions.dictus.ime.input.ImeTranscriptionRetentionSession
import dev.pivisolutions.dictus.ime.input.KeyboardDictationOwnership
import dev.pivisolutions.dictus.ime.input.PersonalizedLearningEntryPoint
import dev.pivisolutions.dictus.ime.input.RecoveredTranscription
import dev.pivisolutions.dictus.ime.input.TrackpadCursor
import dev.pivisolutions.dictus.ime.input.TrackpadTextMetrics
import dev.pivisolutions.dictus.ime.input.editorAllowsMultipleLines
import dev.pivisolutions.dictus.ime.input.trackpadWrapWidth
import dev.pivisolutions.dictus.ime.input.DeleteSwipeMove
import dev.pivisolutions.dictus.ime.input.DeleteWordSwipe
import dev.pivisolutions.dictus.ime.input.InputConnectionDeleteSwipeEditor
import dev.pivisolutions.dictus.ime.input.deletePrecedingWord
import dev.pivisolutions.dictus.ime.input.sendBackspaceKey
import dev.pivisolutions.dictus.ime.input.afterFrenchAdaptiveText
import dev.pivisolutions.dictus.ime.input.applyFrenchAdaptiveKey
import dev.pivisolutions.dictus.ime.input.applyFrenchAdaptiveVariant
import dev.pivisolutions.dictus.ime.input.readFrenchAdaptiveKeyState
import dev.pivisolutions.dictus.ime.model.FrenchAdaptiveKey
import dev.pivisolutions.dictus.ime.language.KeyboardLayout
import dev.pivisolutions.dictus.ime.language.KeyboardPanelState
import dev.pivisolutions.dictus.ime.language.KeyboardPreferenceResolver
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.language.cycleKeyboardLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import timber.log.Timber

/**
 * Main IME service for Dictus keyboard.
 *
 * Extends LifecycleInputMethodService to get Compose lifecycle wiring.
 * Uses Hilt EntryPointAccessors (not @AndroidEntryPoint) because
 * InputMethodService is not supported by Hilt's standard injection.
 *
 * Binds to DictationService (in the app module) via ServiceConnection to
 * observe dictation state and control recording. The binding uses an explicit
 * component name because the ime module cannot reference the app module's
 * classes at compile time. The binder exposes a DictationController interface
 * (defined in core) for type-safe access.
 *
 * WHY component name binding: The ime module depends on core but not on app
 * (app depends on ime, so the reverse would be circular). By binding with an
 * explicit ComponentName and casting the binder to access the DictationController
 * interface, we avoid the circular dependency while keeping type safety.
 */
class DictusImeService : LifecycleInputMethodService() {

    companion object {
        /** How much text before the cursor the delete slide reads: words are short. */
        private const val DELETE_SWIPE_CONTEXT = 256
        /** How much text before the cursor a swiped word reads: the word before and the spacing. */
        private const val SWIPE_CONTEXT = 64
        /** Fully-qualified class name of DictationService in the app module. */
        private const val DICTATION_SERVICE_CLASS =
            "dev.pivisolutions.dictus.service.DictationService"

        /** Spaces between autocorrect tally reports — roughly one line per sentence typed. */
        private const val AUTOCORRECT_REPORT_INTERVAL = 25

        /** Text read before the cursor for the spatial decoder's word before: the word, a space, the one before. */
        private const val SPATIAL_CONTEXT_CHARS = 80
        /** Text read before the cursor for an elision at the apostrophe/Return border: the longest is 7 letters (#443). */
        private const val APOSTROPHE_RETURN_CONTEXT = 8
        // The expiry refresh lands just past the window, as iOS adds 0.5 s.
        private const val PASTE_EXPIRY_SLACK_MS = 500L

        /**
         * Characters before the cursor the contextual spelling rules see: the clause and its
         * three words before the typed one, or the end of the sentence before it.
         */
        private const val CONTEXTUAL_SPELLING_WINDOW = 64

        /** Characters before the cursor read for a personal dictionary shortcut (#424). */
        private const val TEXT_REPLACEMENT_WINDOW = 64
    }

    private val entryPoint: DictusImeEntryPoint by lazy {
        EntryPointAccessors.fromApplication(
            applicationContext,
            DictusImeEntryPoint::class.java,
        )
    }

    private val keyboardSoundPlayer: KeyboardSoundPlayer by lazy {
        KeyboardSoundPlayer(getSystemService(AUDIO_SERVICE) as AudioManager)
    }

    // Service binding state
    private var dictationController: DictationController? = null
    private var isBound = false
    private var stateCollectionJob: Job? = null
    private var engineCollectionJob: Job? = null
    private var recordingInterruptionJob: Job? = null
    private var silenceStopJob: Job? = null

    // A keyboard stop is between its request and its outcome (see confirmKeyboardDictation). Main thread only.
    private var keyboardStopClaimed = false
    private val bindingScope = MainScope()

    // Local mirror of the DictationService state, observed by Compose via collectAsState().
    // This MutableStateFlow is updated by collecting the service's StateFlow after binding.
    private val _serviceState = MutableStateFlow<DictationState>(DictationState.Idle)
    // True while the service runs a dictation the app started: the keyboard hides it (#248).
    private val _appDictationActive = MutableStateFlow(false)
    private val dictationOwnership = KeyboardDictationOwnership()
    private val _engineState = MutableStateFlow<SttEngineState>(SttEngineState.Cold)

    // Emoji picker visibility state, hoisted here so back key can dismiss it via onKeyDown.
    // BackHandler (Compose) does not work in IME context -- back key is not dispatched through
    // the Compose back handler stack in an InputMethodService.
    private val _isEmojiPickerOpen = MutableStateFlow(false)

    // The keyboard panel (#191): open only while its debug switch is on, closed by ✕, back or the gear.
    private val _keyboardPanelEnabled = MutableStateFlow(false)
    private val _isKeyboardPanelOpen = MutableStateFlow(false)
    private val _keyboardPanelState = MutableStateFlow(KeyboardPanelState(emptyList()))

    // Transient editor-derived state only. Context text is never logged or persisted.
    private val _frenchAdaptiveKeyState = MutableStateFlow(FrenchAdaptiveKey.DEFAULT)
    // The return key follows the field's action (iOS #1023): read from each new EditorInfo.
    private val _returnKeyStyle = MutableStateFlow(ReturnKeyStyle.NEWLINE)
    private var isEditorSelectionCollapsed = false
    private var isCurrentEditorSuggestionEligible = false
    private var isPersonalizedLearningAllowed = false
    // A host that turns suggestions off mid-field keeps the focus policy, with its switch on (#441).
    private val editorPolicyTracker = EditorPolicyTracker()
    // Autocapitalization (#213): the mode comes from EditorInfo; the last context read is kept
    // only to skip a repeat decision for an unchanged editor, so a shift the user just tapped off
    // is not re-armed by a late selection update.
    private val _autoCapSignal = MutableStateFlow<AutoCapSignal?>(null)
    private val _keyboardSession = MutableStateFlow(0)
    private var autoCapMode = AutoCapMode.NONE
    private var lastAutoCapContext: String? = null
    // Double-space full stop (#193): allowed per field from EditorInfo, undone by the next Backspace.
    private val autoFullStop = AutoFullStopInput()
    private val trackpadCursor = TrackpadCursor()

    /** Measures the field's text for the trackpad's moves by rows (#567), at a body text size. */
    private val trackpadPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }

    /**
     * The field as the trackpad lays it out: as wide as the keys less margins, in body text, as
     * iOS (`TrackpadCursor.wrapWidth(forWidth:)`). The keys are capped on large screens (#365,
     * [BoundedKeyboardWidth]), so is the width. Read per move: rotation changes both.
     */
    private fun trackpadTextMetrics(): TrackpadTextMetrics {
        val metrics = resources.displayMetrics
        val keysWidthPx = LargeScreen.keyboardMaxWidthDp(resources.configuration.smallestScreenWidthDp)
            ?.let { minOf(metrics.widthPixels.toFloat(), it * metrics.density) }
            ?: metrics.widthPixels.toFloat()
        val paint = trackpadPaint.apply {
            textSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, TrackpadCursor.TEXT_SIZE_SP, metrics,
            )
        }
        return TrackpadTextMetrics(
            wrapWidth = trackpadWrapWidth(
                keyboardWidthPx = keysWidthPx,
                marginsPx = TrackpadCursor.LINE_MARGINS_DP * metrics.density,
                minimumPx = TrackpadCursor.MIN_WRAP_WIDTH_DP * metrics.density,
            ),
            width = { character -> paint.measureText(character, 0, character.length) },
        )
    }

    /** The delete slide of the touch on delete in progress, from its first move (#408). */
    private var deleteSwipe: DeleteWordSwipe? = null

    /** The text before the cursor right before the last delete tap, for the slide to give back. */
    private var contextBeforeBackspace: String? = null

    /**
     * The word the last swipe typed (#432), read by the next key that edits the text and then
     * gone, as iOS `swipedWord`: Delete takes it back whole, Space, punctuation and Return leave
     * it uncorrected, a letter goes in after a space. Only ever set while swipe typing is on.
     */
    private var swipedWord: SwipedWord? = null

    /** What the last delete tap took back of a swiped word, for the slide that may follow it. */
    private var backspaceSwipedWord: String? = null
    private var isAutoFullStopAllowed = false
    private val transcriptionRetentionSession = ImeTranscriptionRetentionSession()
    // Last dictation insertion, offered for undo in the keyboard toolbar (#132, #139).
    private val dictationUndo = DictationUndo(bindingScope)
    // "No words detected" or "The dictation failed" after a dictation that inserted nothing,
    // in the keyboard toolbar (#153, #182).
    private val dictationNotice = DictationNotice(bindingScope)
    // Withdraws both offers together wherever the field changes.
    private val dictationFeedback = DictationFeedback(dictationUndo, dictationNotice)

    // The IME window outlives the recording screen, which is gone by the time the text lands.
    private val insertHaptic = InsertHaptic {
        window?.window?.decorView?.let(HapticHelper::performInsertHaptic)
    }
    // Latest editor selection, -1 when unknown. Used to predict where a dictation leaves the caret.
    private var editorSelStart = -1
    private var editorSelEnd = -1
    private var lastFullscreenDecision: String? = null

    // Whether the built-in suggestion bar is enabled. Observed from DataStore
    // so the user can toggle it in settings without restarting the IME.
    private val _suggestionsEnabled = MutableStateFlow(true)
    private val _autocorrectEnabled = MutableStateFlow(true)
    private var autocorrectPreference: Boolean? = null

    // Production suggestion engine: opens the binary trie off-thread and atomically
    // publishes the resolved language/layout only after a complete native load.
    private val dictionaryEngine: NativeTrieSuggestionEngine by lazy {
        NativeTrieSuggestionEngine(
            dataStore = entryPoint.dataStore(),
            coroutineScope = bindingScope,
            opener = AndroidNativeTrieOpener(applicationContext),
        )
    }
    private data class ActiveKeyboardState(
        val language: SupportedLanguage,
        val layout: KeyboardLayout,
    )
    private val _activeKeyboardState = MutableStateFlow(
        ActiveKeyboardState(SupportedLanguage.FRENCH, KeyboardLayout.AZERTY),
    )
    private val _currentWord = MutableStateFlow("")
    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    private val _suggestionMode = MutableStateFlow(SuggestionPresentationMode.COMPLETION)
    // The bar offers corrections for a word Space keeps, no slot bold (#388, iOS #997), or Space
    // replaces the typed word; the capsule bar quotes it in both cases (#458).
    private val typedWordRow = TypedWordRow()
    private var latestSuggestionRequestId: Long? = null
    // Whether the completions of _currentWord are still being looked up: the bar keeps the word
    // until the lookup answers, rather than falling back to ☰ at every key.
    private val _completionPending = MutableStateFlow(false)
    // Candidate count and empty-row reason behind the suggestion bar's dictus.log line.
    private val _suggestionTrace = MutableStateFlow(SuggestionTrace.Initial)
    private var correctionSessionId = 0L
    // Rolling autocorrect tally. Autocorrect is silent by design, so a report of "it never
    // corrects" used to leave nothing behind; one line per Space would drown the 1 MB buffer in
    // a few minutes of typing. Counting and reporting periodically keeps both properties.
    private val autocorrectTally = linkedMapOf<AutocorrectSpaceDiagnosis, Int>()
    private var spacesSinceAutocorrectReport = 0

    // Null until the policy is first resolved, so the opening state is logged as well as every
    // later change. Comparing against _autocorrectEnabled alone stays silent when the resolved
    // value happens to equal the default, which is the common case and the one worth stating.
    private var loggedAutocorrectEnabled: Boolean? = null

    private val _predictionToken = MutableStateFlow<NextWordPredictionToken?>(null)
    private val predictionCoordinator = NextWordPredictionCoordinator()
    // The autocorrect undo chip of the suggestion bar (#276).
    private val _autocorrectUndo = MutableStateFlow<AutocorrectUndoOffer?>(null)
    private val autocorrectCoordinator: AutocorrectInputCoordinator by lazy {
        AutocorrectInputCoordinator { word ->
            runPersonalizedLearning(PersonalizedLearningEntryPoint.AUTOCORRECT_UNDO) {
                dictionaryEngine.personalDictionary.learnWord(word)
            }
        }.apply {
            onUndoOfferChanged = { _autocorrectUndo.value = it }
            textReplacementAtCursor = ::textReplacementAtCursor
            spatialCorrection = { offered ->
                spatialAutocorrect.correction(offered, _activeKeyboardState.value.language.code) {
                    currentInputConnection?.getTextBeforeCursor(SPATIAL_CONTEXT_CHARS, 0)
                }
            }
            repairAcrossSpace = repair@{ word ->
                if (!bilingualEnabled) return@repair null
                val pair = KeyboardLanguagePair.of(_activeKeyboardState.value.language) ?: return@repair null
                val before = englishContextBeforeCursor()?.takeIf { it.endsWith(word) } ?: return@repair null
                // One space between the two words, as iOS's span (`DictusKeyboardBridge.swift:1531-1534`).
                val head = before.dropLast(word.length).removeSuffix(" ")
                if (head.length == before.length - word.length || head.endsWith(' ')) return@repair null
                val previous = head.takeLastWhile { it.isLetter() || it == '\'' || it == '’' }
                if (previous.isEmpty()) return@repair null
                pair.contractionAcrossSpace(previous, word) { dictionaryEngine.personalDictionary.isLearned(it) }
                    ?.let { "$previous $word" to it }
                    .also { lastAcrossSpaceRepair = it?.second }
            }
            contextRevision = revision@{ word, anchor ->
                val rules = englishRules() ?: return@revision null
                val pairs = rules.pairs ?: return@revision null
                val context = englishContextBeforeCursor() ?: return@revision null
                EnglishContextChoice.revision(context, word, anchor, pairs, rules.hostAddsCapitals) {
                    !dictionaryEngine.personalDictionary.isLearned(it)
                }?.let { it.span to it.replacement }
            }
            revisionAnchorAfterSpace = { englishRules()?.pairs?.let { englishContextBeforeCursor() } }
        }
    }
    // Bilingual autocorrect from iOS 2.1 (#433): on while the setting is on and the keyboard
    // language has a partner (`BilingualAutocorrectSetting`).
    @Volatile private var bilingualEnabled = false
    // The bilingual path of the last word whose suggestions were published, and that word, for the
    // debug line at its Space (#433). Main thread.
    private var bilingualTrace: Pair<String, NativeTrieSuggestionEngine.BilingualTrace>? = null
    // The two words the last repair across the space wrote (`it's raining`, #433). Main thread.
    private var lastAcrossSpaceRepair: String? = null
    // The system spell checker's answers (#456), only while its debug switch is on in a debuggable
    // build: off, no session is ever opened. Created and closed on the main thread.
    @Volatile private var systemSpelling: SystemSpellingCache? = null
    private val englishPairs: TypingModel? by lazy {
        try {
            TypingModel.asset(assets, "en")
        } catch (error: Exception) {
            Timber.w(error, "English typing model not loaded")
            null
        }
    }
    // Personal dictionary shortcuts (#424): off by default; read again at each keyboard opening.
    private var textReplacementsEnabled = false
    private var textReplacements = TextReplacements.EMPTY
    private var textReplacementsJob: Job? = null
    // Spatial autocorrect (#385): off unless its debug switch is on in a debuggable build.
    private val spatialAutocorrect by lazy { SpatialAutocorrect { TypingModel.asset(assets, it) } }
    private val _spatialEnabled = MutableStateFlow(false)
    // Swipe typing (#432): off unless SwipeTypingSettings says on (debuggable builds only for now).
    private val swipeTyping by lazy {
        SwipeTyping(openModel = { TypingModel.asset(assets, it) }).apply {
            language = { _activeKeyboardState.value.language.code }
            allowsSwipes = { isCurrentEditorSuggestionEligible }
            contextBefore = { currentInputConnection?.getTextBeforeCursor(SWIPE_CONTEXT, 0)?.toString() }
            onSwipeBegan = {
                swipePreviewContext = contextBefore()
                showSwipeBar(SuggestionPresentationMode.SWIPE_PREVIEW, emptyList())
            }
            onPreview = { readings, shifted, capsLock ->
                // A path that reads as nothing yet leaves the last preview, as on iOS.
                readings.firstOrNull()?.let { first ->
                    val word = swipeCasing(swipePreviewContext, shifted).cased(written(listOf(first)).first(), capsLock)
                    showSwipeBar(SuggestionPresentationMode.SWIPE_PREVIEW, listOf(word))
                }
            }
            onDropped = { restoreBarAfterDroppedSwipe() }
            lexicon = { swipeLexicon() }
        }
    }

    /** The swipe's lexicon (#432), built from [textReplacements] when a swipe first needs it after they change. */
    private var swipeLexiconSource: TextReplacements? = null
    private var swipeLexiconBuilt = SwipeLexicon.EMPTY

    private fun swipeLexicon(): SwipeLexicon {
        val replacements = textReplacements
        if (replacements !== swipeLexiconSource) {
            swipeLexiconSource = replacements
            swipeLexiconBuilt = SwipeLexicon(replacements.rows)
        }
        return swipeLexiconBuilt
    }

    /** The text before the cursor when the swipe under way began, for its preview's casing (#432). */
    private var swipePreviewContext: String? = null
    private val _swipeTypingEnabled = MutableStateFlow(false)
    // Its trail (#432): drawn only while swipe typing is on and its own switch is on too.
    private val swipeTrail by lazy { SwipeTrail() }
    private val _swipeTrailEnabled = MutableStateFlow(false)
    // The number row (#135): off unless NumberRowSetting says on (debuggable builds only for now).
    private val _numberRowEnabled = MutableStateFlow(false)
    // iOS 2.1 typing fixes (#443): off unless their debug switch is on in a debuggable build.
    private val _iosTypingFixesEnabled = MutableStateFlow(false)
    // The accent strip's hit test (#311): off unless its debug switch is on in a debuggable build.
    private val _accentStripHitTestEnabled = MutableStateFlow(false)
    // « Coller la transcription » (#439): off unless its debug switch is on in a debuggable build.
    private var pasteTranscriptionEnabled = false
    private val recoveredTranscription = RecoveredTranscription()
    // Shared voice note transcripts waiting in the keyboard (#428).
    private val voiceNoteReader by lazy { KeyboardVoiceNoteReader(entryPoint.keyboardVoiceNotes(), bindingScope) }
    private var recoveredTranscriptionExpiryJob: Job? = null
    // A new field focus starts a new session; a restart of the same field does not. The session a
    // keyboard dictation started in is the only one it may be typed into (#439).
    private var editorSession = 0
    private var dictationEditorSession = 0

    // iOS 2.1 suggestion bar (#434): off unless its debug switch is on in a debuggable build.
    private val _suggestionCapsulesEnabled = MutableStateFlow(false)
    // iOS light keyboard colors (#498): off unless its debug switch is on in a debuggable build.
    private val _lightKeyboardIosColors = MutableStateFlow(false)
    private val apostropheReturnTaps = ApostropheReturnTaps {
        currentInputConnection?.getTextBeforeCursor(APOSTROPHE_RETURN_CONTEXT, 0) ?: ""
    }

    // One-tap Paste (#420): off unless its setting is on. Only markers and a time are kept, in
    // [clipboardOffer]; the clip's text is read on the tap alone, and never logged.
    private val clipboardOffer by lazy { ClipboardPasteOffer.create(this) }
    private val clipboardManager by lazy { getSystemService(ClipboardManager::class.java) }
    private val _pasteOfferEnabled = MutableStateFlow(false)
    private val _offersPaste = MutableStateFlow(false)
    private var pasteOfferExpiryJob: Job? = null
    // A copy made in the app under the keyboard, with the keyboard on screen (iOS
    // `UIPasteboard.changedNotification`). Only a refresh trigger: the marker is the clip's own.
    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener { refreshPasteOffer() }


    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            // The binder is a DictationService.LocalBinder. We use getDeclaredMethod
            // to call getService() which returns a DictationService that implements
            // DictationController. This avoids compile-time dependency on the app module.
            try {
                val getServiceMethod = binder?.javaClass?.getMethod("getService")
                val service = getServiceMethod?.invoke(binder)
                if (service is DictationController) {
                    dictationController = service
                    isBound = true
                    service.prewarmEngine()
                    Timber.d("Bound to DictationService")

                    // Observe service state and mirror to local flow
                    stateCollectionJob = bindingScope.launch {
                        service.state.collect { state ->
                            val appDictation = dictationOwnership.isForeign(state)
                            if (appDictation && !_appDictationActive.value) {
                                Timber.i("Keyboard mic refused: dictation in progress in the app")
                            }
                            _appDictationActive.value = appDictation
                            _serviceState.value = state
                        }
                    }
                    engineCollectionJob = bindingScope.launch {
                        service.engineState.collect { state ->
                            _engineState.value = state
                        }
                    }
                    // A call or an audio error ended a keyboard dictation (#523, #525): stop it as ✓ would.
                    // The app stops its own; a dictation that already left Recording has been stopped.
                    recordingInterruptionJob = bindingScope.launch {
                        service.recordingInterruptions.collect { source ->
                            val recording = service.state.value as? DictationState.Recording
                            if (source == DictationSource.KEYBOARD && recording?.source == DictationSource.KEYBOARD) {
                                Timber.i("Recording interrupted: stopped as by ✓, surface=keyboard")
                                confirmKeyboardDictation()
                            }
                        }
                    }
                    // The user stopped talking, silence auto-stop on (#485): the same ✓ stop.
                    silenceStopJob = bindingScope.launch {
                        service.silenceStops.collect { source ->
                            val recording = service.state.value as? DictationState.Recording
                            if (source == DictationSource.KEYBOARD && recording?.source == DictationSource.KEYBOARD) {
                                Timber.i("Silence after speech: stopped as by ✓, surface=keyboard")
                                confirmKeyboardDictation()
                            }
                        }
                    }
                } else {
                    Timber.w("DictationService binder does not implement DictationController")
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to bind to DictationService")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            dictationController = null
            isBound = false
            stateCollectionJob?.cancel()
            stateCollectionJob = null
            engineCollectionJob?.cancel()
            engineCollectionJob = null
            recordingInterruptionJob?.cancel()
            recordingInterruptionJob = null
            silenceStopJob?.cancel()
            silenceStopJob = null
            _serviceState.value = DictationState.Idle
            _appDictationActive.value = false
            _engineState.value = SttEngineState.Cold
            Timber.d("Unbound from DictationService")
        }
    }

    override fun onCreate() {
        super.onCreate()
        Timber.d("DictusImeService created")
        bindDictationService()
        voiceNoteReader.start()

        // Suggestion display and automatic replacement are separate live preferences.
        bindingScope.launch {
            entryPoint.dataStore().data
                .map { it[PreferenceKeys.SUGGESTIONS_ENABLED] ?: true }
                .collect { enabled ->
                    _suggestionsEnabled.value = enabled
                    dropBilingualWordsIfUnread()
                    configurePredictionCoordinator()
                    if (shouldRequestSuggestions() && _currentWord.value.isNotEmpty()) {
                        requestSuggestionsForCurrentWord()
                    } else {
                        clearSuggestionState()
                    }
                }
        }
        bindingScope.launch {
            entryPoint.dataStore().data
                .map { it[PreferenceKeys.AUTOCORRECT_ENABLED] }
                .collect { preference ->
                    autocorrectPreference = preference
                    updateAutocorrectPolicy()
                    if (shouldRequestSuggestions() && _currentWord.value.isNotEmpty()) {
                        requestSuggestionsForCurrentWord()
                    }
                }
        }
        bindingScope.launch {
            entryPoint.dataStore().data
                .map { it[PreferenceKeys.TEXT_REPLACEMENTS_ENABLED] == true }
                .distinctUntilChanged()
                .collect { enabled ->
                    textReplacementsEnabled = enabled
                    reloadTextReplacements()
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { debuggable && it[PreferenceKeys.DEBUG_SPATIAL_AUTOCORRECT] == true }
                .distinctUntilChanged()
                .collect { enabled ->
                    spatialAutocorrect.enabled = enabled
                    _spatialEnabled.value = enabled
                    if (debuggable) Timber.d("Spatial autocorrect: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { debuggable && it[PreferenceKeys.DEBUG_SPATIAL_CONTEXT] == true }
                .distinctUntilChanged()
                .collect { enabled ->
                    spatialAutocorrect.context = enabled
                    if (debuggable) Timber.d("Spatial context: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { debuggable && it[PreferenceKeys.DEBUG_IOS_TYPING_FIXES] == true }
                .distinctUntilChanged()
                .collect { enabled ->
                    _iosTypingFixesEnabled.value = enabled
                    if (debuggable) Timber.d("iOS typing fixes: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { debuggable && it[PreferenceKeys.DEBUG_ACCENT_STRIP_HIT_TEST] == true }
                .distinctUntilChanged()
                .collect { enabled ->
                    _accentStripHitTestEnabled.value = enabled
                    if (debuggable) Timber.d("Accent strip hit test: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { KeyboardPanelState.isEnabled(it, debuggable) to KeyboardPanelState.of(it) }
                .distinctUntilChanged()
                .collect { (enabled, state) ->
                    if (enabled != _keyboardPanelEnabled.value && debuggable) {
                        Timber.d("Keyboard panel: %s", if (enabled) "on" else "off")
                    }
                    _keyboardPanelEnabled.value = enabled
                    _keyboardPanelState.value = state
                    // Off, ☰ is the cycle again and nothing may be left open.
                    if (!enabled) _isKeyboardPanelOpen.value = false
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { debuggable && it[PreferenceKeys.DEBUG_SYSTEM_SPELLCHECKER] == true }
                .distinctUntilChanged()
                .collect { enabled ->
                    systemSpelling?.close()
                    systemSpelling = if (enabled) {
                        SystemSpellingCache(AndroidSystemSpellChecker(this@DictusImeService), ::systemSpellingAnswered)
                    } else {
                        null
                    }
                    if (debuggable) Timber.d("System spell checker: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { debuggable && it[PreferenceKeys.DEBUG_PASTE_TRANSCRIPTION] == true }
                .distinctUntilChanged()
                .collect { enabled ->
                    pasteTranscriptionEnabled = enabled
                    // Off, the pill goes with whatever it was holding.
                    if (!enabled) clearRecoveredTranscription()
                    if (debuggable) Timber.d("Paste transcription: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { preferences ->
                    val language = KeyboardPreferenceResolver.language(preferences[PreferenceKeys.KEYBOARD_LANGUAGE])
                    BilingualAutocorrectSetting.isEffective(preferences, language)
                }
                .distinctUntilChanged()
                .collect { enabled ->
                    bilingualEnabled = enabled
                    if (debuggable) Timber.d("Bilingual autocorrect: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { debuggable && it[PreferenceKeys.DEBUG_SUGGESTION_CAPSULES] == true }
                .distinctUntilChanged()
                .collect { enabled ->
                    _suggestionCapsulesEnabled.value = enabled
                    if (debuggable) Timber.d("Suggestion capsules: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { debuggable && it[PreferenceKeys.DEBUG_LIGHT_KEYBOARD_IOS_COLORS] == true }
                .distinctUntilChanged()
                .collect { enabled ->
                    _lightKeyboardIosColors.value = enabled
                    if (debuggable) Timber.d("Light keyboard iOS colors: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { SwipeTypingSettings.swipeTyping(it, debuggable) }
                .distinctUntilChanged()
                .collect { enabled ->
                    _swipeTypingEnabled.value = enabled
                    if (debuggable) Timber.d("Swipe typing: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { SwipeTypingSettings.swipeTrail(it, debuggable) }
                .distinctUntilChanged()
                .collect { enabled ->
                    _swipeTrailEnabled.value = enabled
                    if (debuggable) Timber.d("Swipe trail: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            entryPoint.dataStore().data
                .map { NumberRowSetting.isEnabled(it, debuggable) }
                .distinctUntilChanged()
                .collect { enabled ->
                    _numberRowEnabled.value = enabled
                    if (debuggable) Timber.d("Number row: %s", if (enabled) "on" else "off")
                }
        }
        bindingScope.launch {
            entryPoint.dataStore().data
                .map { it[PreferenceKeys.KEEP_AUTOCORRECT_MID_FIELD_ENABLED] == true }
                .distinctUntilChanged()
                .collect { editorPolicyTracker.keepFocusPolicy = it }
        }
        bindingScope.launch {
            entryPoint.dataStore().data
                .map { it[PreferenceKeys.KEYBOARD_PASTE_OFFER_ENABLED] == true }
                .distinctUntilChanged()
                .collect { enabled ->
                    _pasteOfferEnabled.value = enabled
                    refreshPasteOffer()
                }
        }
        clipboardManager.addPrimaryClipChangedListener(clipChangedListener)
        bindingScope.launch {
            dictionaryEngine.suggestionResults.collect { result ->
                val correctionContextCurrent = result.contextIdentity?.let { identity ->
                    shouldRequestSuggestions() && CorrectionContextExtractor.isCurrent(
                        identity = identity,
                        sessionId = correctionSessionId,
                        language = currentCorrectionLanguage(),
                        snapshot = ImeServicePrivacyPolicy.readEditorContextIfEligible(
                            isCurrentEditorSuggestionEligible,
                            null,
                        ) {
                            currentInputConnection?.let(::InputConnectionAutocorrectEditor)?.snapshot()
                        },
                    )
                } ?: true
                val predictionPublication = if (
                    result.mode == NativeTrieSuggestionEngine.SuggestionMode.PREDICTION
                ) {
                    currentInputConnection?.let {
                        predictionCoordinator.publish(
                            InputConnectionAutocorrectEditor(it),
                            result.requestId,
                            result.input,
                            result.suggestions,
                        )
                    }
                } else {
                    null
                }
                if (
                    result.requestId == latestSuggestionRequestId &&
                    correctionContextCurrent &&
                    (
                        result.mode == NativeTrieSuggestionEngine.SuggestionMode.COMPLETION &&
                            result.input == _currentWord.value ||
                            result.mode == NativeTrieSuggestionEngine.SuggestionMode.PREDICTION &&
                            predictionPublication != null
                    )
                ) {
                    if (result.mode == NativeTrieSuggestionEngine.SuggestionMode.COMPLETION) {
                        bilingualTrace = result.bilingual?.let { result.input to it }
                        autocorrectCoordinator.suggestionPublished(
                            AutocorrectSuggestionSnapshot(
                                requestId = result.requestId,
                                input = result.input,
                                isKnownWord = result.isKnownWord,
                                knownInputDominance = result.knownInputDominance,
                                primaryCorrection = result.primaryCorrection,
                                isLearnedWord = dictionaryEngine.personalDictionary.isLearned(result.input),
                                ruleCorrection = result.ruleCorrection,
                                language = result.bilingual?.language?.code,
                                otherLanguageKnowsWord = result.bilingual?.otherKnowsWord == true,
                                languageOverride = result.languageOverride,
                            ),
                        )
                    }
                    _suggestions.value = if (_suggestionsEnabled.value) {
                        predictionPublication?.suggestions ?: result.suggestions
                    } else {
                        emptyList()
                    }
                    typedWordRow.published(
                        keepsTypedWord = predictionPublication == null && result.keepsTypedWord,
                        correctsTypedWord = predictionPublication == null && result.correctsTypedWord &&
                            (result.languageOverride || !dictionaryEngine.personalDictionary.isLearned(result.input)),
                    )
                    _completionPending.value = false
                    _suggestionTrace.value = SuggestionTrace(
                        computed = result.suggestions.size,
                        reason = if (_suggestionsEnabled.value) null else "suggestions off",
                    )
                } else if (result.requestId == latestSuggestionRequestId) {
                    _completionPending.value = false
                    _suggestionTrace.value = SuggestionTrace(
                        computed = result.suggestions.size,
                        reason = when {
                            !correctionContextCurrent -> "context changed"
                            result.mode == NativeTrieSuggestionEngine.SuggestionMode.COMPLETION -> "word changed"
                            else -> "prediction outdated"
                        },
                    )
                }
            }
        }
        bindingScope.launch {
            dictionaryEngine.activation.filterNotNull().collect { activation ->
                autocorrectCoordinator.onOtherInput()
                // Taps made on the other language's keys are not this grid's.
                spatialAutocorrect.clear()
                clearSuggestionState()
                val activeState = ActiveKeyboardState(activation.language, activation.layout)
                _activeKeyboardState.value = activeState
                configurePredictionCoordinator()
                updateAutocorrectPolicy()
                refreshFrenchAdaptiveKeyState()
                if (shouldRequestSuggestions() && _currentWord.value.isNotEmpty()) {
                    requestSuggestionsForCurrentWord()
                }
            }
        }
    }

    override fun onDestroy() {
        clipboardManager.removePrimaryClipChangedListener(clipChangedListener)
        stateCollectionJob?.cancel()
        engineCollectionJob?.cancel()
        recordingInterruptionJob?.cancel()
        silenceStopJob?.cancel()
        if (isBound) {
            unbindService(serviceConnection)
            isBound = false
        }
        dictionaryEngine.close()
        systemSpelling?.close()
        systemSpelling = null
        bindingScope.cancel()
        super.onDestroy()
    }

    /**
     * Intercepts KEYCODE_BACK to dismiss the emoji picker when it is open.
     *
     * WHY onKeyDown instead of BackHandler (Compose): In an InputMethodService,
     * the back key is routed through the View/Window system, not through the
     * Compose navigation back stack. BackHandler silently does nothing in this context.
     * Overriding onKeyDown is the correct approach for IME services.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        autocorrectCoordinator.onOtherInput()
        if (keyCode == KeyEvent.KEYCODE_BACK && _isEmojiPickerOpen.value) {
            _isEmojiPickerOpen.value = false
            return true // Consume the back key
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && _isKeyboardPanelOpen.value) {
            _isKeyboardPanelOpen.value = false
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    /**
     * Called by the system when the selection or cursor position in the editor changes.
     *
     * Used to extract the current word being typed and update suggestions in real time.
     * We read up to 50 characters before the cursor and split on whitespace/newline to
     * isolate the last word fragment, then feed it to the SuggestionEngine.
     */
    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int,
        newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(
            oldSelStart, oldSelEnd,
            newSelStart, newSelEnd,
            candidatesStart, candidatesEnd,
        )
        autocorrectCoordinator.onEditorSelectionChanged(newSelStart, newSelEnd) { length ->
            currentInputConnection?.getTextBeforeCursor(length, 0)
        }
        editorSelStart = newSelStart
        editorSelEnd = newSelEnd
        dictationUndo.onSelectionChanged(newSelStart, newSelEnd)
        autoFullStop.onSelectionChanged(newSelStart, newSelEnd)
        trackpadCursor.onSelectionChanged(newSelStart, newSelEnd)
        isEditorSelectionCollapsed = newSelStart >= 0 && newSelStart == newSelEnd
        refreshFrenchAdaptiveKeyState()
        refreshAutoCapitalization()
        refreshSuggestionsFromEditor()
    }

    /**
     * Re-reads the word before the cursor and asks for its suggestions.
     *
     * WHY (#348): [onUpdateSelection] only fires when the selection moves. A rotation restarts
     * the input (onStartInput clears the bar) with the cursor where it was, so the bar stayed
     * empty until the next key. [onStartInputView] calls this too, to start from the editor.
     */
    private fun refreshSuggestionsFromEditor() {
        if (!isCurrentEditorSuggestionEligible) {
            _currentWord.value = ""
            spatialAutocorrect.sync("", "")
            clearSuggestionState(reason = "editor not eligible")
            return
        }
        val ic = currentInputConnection ?: return
        if (keepsSwipeBar(ic)) return
        if (_suggestionMode.value == SuggestionPresentationMode.PREDICTION) {
            predictionCoordinator.editorChanged(InputConnectionAutocorrectEditor(ic))
            if (predictionCoordinator.currentPublication != null || predictionCoordinator.latestToken != null) {
                return
            }
        }
        val beforeCursor = ic.getTextBeforeCursor(50, 0)?.toString() ?: ""
        val currentWord = beforeCursor.split(" ", "\n").lastOrNull() ?: ""

        _currentWord.value = currentWord
        spatialAutocorrect.sync(currentWord, beforeCursor)
        if (shouldRequestSuggestions() && currentWord.isNotEmpty()) {
            requestSuggestionsForCurrentWord()
        } else {
            clearSuggestionState(reason = if (currentWord.isEmpty()) "no word" else "suggestions off")
        }
    }

    /**
     * Whether the bar keeps a swipe's word so far, or its readings while the swiped word is still
     * right before the cursor (#432): the selection moves when the word goes in, and its completions
     * would replace them. Never true while swipe typing is off, as the bar is then never a swipe's.
     */
    private fun keepsSwipeBar(ic: InputConnection): Boolean = when (_suggestionMode.value) {
        SuggestionPresentationMode.SWIPE_PREVIEW -> true
        SuggestionPresentationMode.SWIPE_ALTERNATIVES -> isEditorSelectionCollapsed &&
            swipedWord?.isBeforeCursor(ic.getTextBeforeCursor(SWIPE_CONTEXT, 0)?.toString()) == true
        else -> false
    }

    /**
     * Reads the personal dictionary shortcuts off the main thread while the switch is on (#424).
     * Off, nothing is read and nothing expands: typing is the same as before #424.
     */
    private fun reloadTextReplacements() {
        textReplacementsJob?.cancel()
        if (!textReplacementsEnabled) {
            textReplacements = TextReplacements.EMPTY
            return
        }
        textReplacementsJob = bindingScope.launch {
            textReplacements = withContext(Dispatchers.IO) { UserDictionaryShortcuts.read(contentResolver) }
            Timber.d("Personal dictionary shortcuts: %d", textReplacements.size)
        }
    }

    /**
     * The shortcut that ends the text before the cursor and its phrase, or null (#424). The word is
     * isolated as [refreshSuggestionsFromEditor] does; the replacement verifies it in the editor.
     */
    private fun textReplacementAtCursor(): Pair<String, String>? {
        val replacements = textReplacements
        if (!textReplacementsEnabled || replacements.isEmpty) return null
        val beforeCursor = currentInputConnection?.getTextBeforeCursor(TEXT_REPLACEMENT_WINDOW, 0)?.toString()
            ?: return null
        val word = beforeCursor.split(" ", "\n").last()
        if (word.isEmpty()) return null
        return replacements.expansion(ofShortcut = word)?.let { word to it }
    }

    /** Starts a request-identified lookup and immediately invalidates the previous snapshot. */
    private fun requestSuggestionsForCurrentWord() {
        _suggestions.value = emptyList()
        typedWordRow.clear()
        _suggestionTrace.value = SuggestionTrace(computed = null, reason = "pending")
        _suggestionMode.value = SuggestionPresentationMode.COMPLETION
        _completionPending.value = _suggestionsEnabled.value
        val activation = dictionaryEngine.activation.value
        val context = activation?.takeIf { it.hasNgram && _suggestionsEnabled.value }?.let {
            ImeServicePrivacyPolicy.readEditorContextIfEligible(
                isCurrentEditorSuggestionEligible,
                null,
            ) {
                val snapshot = currentInputConnection
                    ?.let(::InputConnectionAutocorrectEditor)
                    ?.snapshot()
                CorrectionContextExtractor.extract(
                    snapshot = snapshot,
                    currentWord = _currentWord.value,
                    sessionId = correctionSessionId,
                    language = CorrectionLanguageIdentity(it.language, it.layout),
                )
            }
        }
        // The `a` / `à` and `il ma` rules read the clause before the word (dictus-ios #1017), the
        // English rules the word before (#437), and the bilingual check the sentence (#433). Only
        // languages that have such rules pay for the extra editor read.
        val english = englishRules()
        val textBeforeCursor = activation?.profile
            ?.takeIf {
                it.contextualHomographs.isNotEmpty() || it.contextOverrides.isNotEmpty() || english != null ||
                    bilingualEnabled
            }
            ?.let {
                ImeServicePrivacyPolicy.readEditorContextIfEligible(isCurrentEditorSuggestionEligible, null) {
                    currentInputConnection?.getTextBeforeCursor(CONTEXTUAL_SPELLING_WINDOW, 0)?.toString()
                }
            }
        latestSuggestionRequestId = dictionaryEngine.requestSuggestions(
            _currentWord.value,
            context = context,
            textBeforeCursor = textBeforeCursor,
            englishRules = english,
        )
        autocorrectCoordinator.suggestionRequested(latestSuggestionRequestId, _currentWord.value)
    }

    /**
     * The word Space, a punctuation mark or Return is about to end, as typed, and the word before it,
     * for the bilingual language window (#433); null while the check is off, while neither suggestions
     * nor autocorrect look words up, or when no word ends here.
     * Read before the commit, within the suggestion privacy policy.
     */
    private fun bilingualWordEnding(): Pair<String, String?>? {
        if (!bilingualEnabled || !shouldRequestSuggestions()) return null
        val word = _currentWord.value.takeIf { it.isNotBlank() } ?: return null
        val before = ImeServicePrivacyPolicy.readEditorContextIfEligible(isCurrentEditorSuggestionEligible, null) {
            currentInputConnection?.getTextBeforeCursor(SPATIAL_CONTEXT_CHARS, 0)?.toString()
        }?.takeIf { it.endsWith(word) } ?: return null
        return word to WordLanguageVote.previousWord(before.dropLast(word.length))
    }

    /** With suggestions and autocorrect both off, no lookup reads the words still pending (#433). */
    private fun dropBilingualWordsIfUnread() {
        if (!_suggestionsEnabled.value && !_autocorrectEnabled.value) dictionaryEngine.dropCommittedWords()
    }

    /**
     * Whether a word end was written: a correction, or the plain space or mark the editor took. A
     * refused plain commit leaves the word open, and a retry must not vote it twice (CodeRabbit on #468).
     */
    private fun wordEnded(result: AutocorrectSpaceResult, plainCommitted: Boolean): Boolean = when (result) {
        AutocorrectSpaceResult.CORRECTED -> true
        AutocorrectSpaceResult.PLAIN_SPACE -> plainCommitted
        AutocorrectSpaceResult.INDETERMINATE -> false
    }

    /**
     * The word [ending] read was committed: it votes in the language window before the next lookup.
     * A debuggable build logs which language read it and which bilingual rule decided, never the
     * word. A release build logs nothing: its log file is kept and can be exported.
     */
    private fun bilingualWordEnded(ending: Pair<String, String?>?) {
        val (word, typedPrevious) = ending ?: return
        // After `its raining` → `it's raining`, the word votes after the contraction, as iOS's
        // `commitAcrossSpace` (`BilingualAutocorrect.swift:283-293`).
        val repaired = lastAcrossSpaceRepair?.takeIf { autocorrectCoordinator.lastSpaceRepairedAcrossSpace }
        val previous = repaired?.let { WordLanguageVote.previousWord(it.dropLast(word.length)) } ?: typedPrevious
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            if (repaired != null) {
                Timber.d("Bilingual Space: contraction across the space")
            } else {
                bilingualTrace?.takeIf { it.first == word }?.second?.let {
                    Timber.d("Bilingual Space: read in %s, rule %s", it.language.code, it.rule?.name ?: "none")
                }
            }
        }
        dictionaryEngine.wordCommitted(word, previous)
    }

    /**
     * The English rules (#437) for the focused field, or null when the keyboard is not English. A
     * field with no cap flag gets no capital the user did not type.
     */
    private fun englishRules(): NativeTrieSuggestionEngine.EnglishRules? =
        NativeTrieSuggestionEngine.EnglishRules.forKeyboard(
            _activeKeyboardState.value.language,
            autoCapMode != AutoCapMode.NONE,
            { englishPairs },
            systemSpelling,
        )

    /**
     * The system spell checker answered [words] with a word among them (#456): when the word being
     * typed is one, its suggestions are asked again, so the bar and Space read the answer. Space
     * never waits for it: a Space before the answer finds the word as develop does.
     */
    private fun systemSpellingAnswered(words: List<String>) {
        bindingScope.launch {
            if (shouldRequestSuggestions() && _currentWord.value in words) requestSuggestionsForCurrentWord()
        }
    }

    /** The text before the cursor the English revision reads (#437), within the suggestion privacy policy. */
    private fun englishContextBeforeCursor(): String? =
        ImeServicePrivacyPolicy.readEditorContextIfEligible(isCurrentEditorSuggestionEligible, null) {
            currentInputConnection?.getTextBeforeCursor(SPATIAL_CONTEXT_CHARS, 0)?.toString()
        }

    private fun currentCorrectionLanguage(): CorrectionLanguageIdentity {
        val active = _activeKeyboardState.value
        return CorrectionLanguageIdentity(active.language, active.layout)
    }

    private fun requestNextWordPredictions(spaceResult: AutocorrectSpaceResult? = null) {
        spatialAutocorrect.clear()
        configurePredictionCoordinator()
        val editor = currentInputConnection?.let(::InputConnectionAutocorrectEditor)
        val token = editor?.let {
            if (spaceResult == null) {
                predictionCoordinator.request(it, dictionaryEngine::requestPredictions)
            } else {
                predictionCoordinator.afterSpace(
                    spaceResult,
                    it,
                    dictionaryEngine::requestPredictions,
                )
            }
        }
        if (token == null) {
            clearSuggestionState()
            return
        }
        _currentWord.value = ""
        _suggestions.value = emptyList()
        _suggestionMode.value = SuggestionPresentationMode.PREDICTION
        _completionPending.value = false
        latestSuggestionRequestId = token.requestId
        _predictionToken.value = token
        _suggestionTrace.value = SuggestionTrace(computed = null, reason = "pending")
        autocorrectCoordinator.suggestionRequested(null, "")
    }

    /**
     * Empties the suggestion row. [awaitCompletion] keeps it on the word being typed: a typed
     * character is followed by the editor's selection update, which asks for the new completions.
     */
    private fun clearSuggestionState(reason: String = "cleared", awaitCompletion: Boolean = false) {
        _suggestionTrace.value = SuggestionTrace(computed = null, reason = reason)
        _completionPending.value = awaitCompletion && _suggestionsEnabled.value && isCurrentEditorSuggestionEligible
        dictionaryEngine.invalidateSuggestions()
        predictionCoordinator.invalidate()
        latestSuggestionRequestId = null
        _predictionToken.value = null
        _suggestions.value = emptyList()
        typedWordRow.clear()
        _suggestionMode.value = SuggestionPresentationMode.COMPLETION
    }

    private fun shouldRequestSuggestions(): Boolean =
        AutocorrectRuntimePolicy.shouldRequestSuggestions(
            editorEligible = isCurrentEditorSuggestionEligible,
            suggestionDisplayEnabled = _suggestionsEnabled.value,
            autocorrectEnabled = _autocorrectEnabled.value,
        )

    private fun configurePredictionCoordinator() {
        val activation = dictionaryEngine.activation.value
        predictionCoordinator.configure(
            suggestionsEnabled = _suggestionsEnabled.value,
            languageIdentity = activation?.let {
                "${it.language.code}:${it.layout.persistedValue}"
            },
            hasNgram = activation?.hasNgram == true,
        )
    }

    /**
     * Accumulates why each Space did or did not correct, and reports periodically.
     *
     * The two editor outcomes are reported immediately instead: they mean a candidate existed and
     * the editor would not take it, which is rare enough to never flood and specific enough that
     * waiting for the next summary would lose which keystroke produced it.
     */
    private fun recordAutocorrectOutcome(diagnosis: AutocorrectSpaceDiagnosis?, detail: String?) {
        diagnosis ?: return
        autocorrectTally[diagnosis] = (autocorrectTally[diagnosis] ?: 0) + 1
        if (
            diagnosis == AutocorrectSpaceDiagnosis.EDITOR_REFUSED ||
            diagnosis == AutocorrectSpaceDiagnosis.EDITOR_INDETERMINATE
        ) {
            Timber.w(
                "Autocorrect had a candidate the editor would not apply: %s (%s)",
                diagnosis,
                detail ?: "no detail",
            )
        }
        spacesSinceAutocorrectReport++
        if (spacesSinceAutocorrectReport < AUTOCORRECT_REPORT_INTERVAL) return
        spacesSinceAutocorrectReport = 0
        Timber.d(
            "Autocorrect outcomes (%s): %s",
            _activeKeyboardState.value.language.code,
            autocorrectTally.entries.joinToString(" ") { "${it.key}=${it.value}" },
        )
        autocorrectTally.clear()
    }

    private fun updateAutocorrectPolicy() {
        val enabled = AutocorrectRuntimePolicy.isEnabled(
            autocorrectPreference,
            _activeKeyboardState.value.language.profile,
        )
        if (enabled != loggedAutocorrectEnabled) {
            loggedAutocorrectEnabled = enabled
            Timber.i(
                "Autocorrect %s (preference=%s, language=%s, supported=%b)",
                if (enabled) "enabled" else "disabled",
                autocorrectPreference?.toString() ?: "default",
                _activeKeyboardState.value.language.code,
                _activeKeyboardState.value.language.profile.supportsAutocorrect,
            )
        }
        _autocorrectEnabled.value = enabled
        dropBilingualWordsIfUnread()
        // A false transition synchronously drops pending correction evidence and undo state.
        autocorrectCoordinator.setRuntimeEnabled(enabled)
    }

    override fun onStartInput(
        attribute: EditorInfo?,
        restarting: Boolean,
    ) {
        super.onStartInput(attribute, restarting)
        correctionSessionId++
        trackpadCursor.forget()
        if (!restarting) editorSession++
        swipedWord = null
        val resolution = attribute?.let {
            editorPolicyTracker.resolve(it.inputType, it.imeOptions, restarting, it.packageName, it.fieldId)
        }
        if (attribute == null) editorPolicyTracker.reset()
        val editorPolicy = resolution?.policy
        val wasEligible = isCurrentEditorSuggestionEligible
        isCurrentEditorSuggestionEligible = editorPolicy?.suggestionEligible == true
        isPersonalizedLearningAllowed = editorPolicy?.personalizedLearningAllowed == true
        transcriptionRetentionSession.restrict(
            isCurrentEditorSuggestionEligible,
            isPersonalizedLearningAllowed,
        )
        _returnKeyStyle.value = ReturnKeyStyle.forEditor(attribute?.imeOptions ?: 0)
        autocorrectCoordinator.startSession(
            autocorrectEligible = isCurrentEditorSuggestionEligible,
            personalizedLearningAllowed = isPersonalizedLearningAllowed,
        )
        predictionCoordinator.startSession(isCurrentEditorSuggestionEligible)
        configurePredictionCoordinator()
        autocorrectCoordinator.setRuntimeEnabled(_autocorrectEnabled.value)
        _currentWord.value = ""
        spatialAutocorrect.clear()
        clearSuggestionState()
        // EditorInfo supplies the initial selection before onUpdateSelection starts flowing.
        isEditorSelectionCollapsed = attribute != null &&
            attribute.initialSelStart >= 0 &&
            attribute.initialSelStart == attribute.initialSelEnd
        editorSelStart = attribute?.initialSelStart ?: -1
        editorSelEnd = attribute?.initialSelEnd ?: -1
        // A restart keeps the same field; a new field already went through onFinishInput.
        if (!restarting) dictationFeedback.withdraw()
        _frenchAdaptiveKeyState.value = FrenchAdaptiveKey.DEFAULT
        refreshFrenchAdaptiveKeyState()
        autoCapMode = AutoCapitalization.modeFor(attribute?.inputType ?: 0)
        lastAutoCapContext = null
        autoFullStop.clear()
        isAutoFullStopAllowed = AutoFullStop.allowedFor(attribute?.inputType ?: 0)
        logEditorSession(attribute, restarting)
        if (restarting) logEditorRestart(attribute, resolution?.decision, wasEligible)
    }

    /**
     * A host that changes its field's input type mid-field restarts the input (#441). Logged once
     * per change of the decision's outcome, and for every reading the tracker ignored, so a
     * report that autocorrect stopped in one app says whether the host switched it off.
     */
    private fun logEditorRestart(
        attribute: EditorInfo?,
        decision: EditorPolicyTracker.Decision?,
        wasEligible: Boolean,
    ) {
        if (decision != EditorPolicyTracker.Decision.KEPT && wasEligible == isCurrentEditorSuggestionEligible) return
        Timber.i(
            "Editor restart: decision=%s package=%s inputType=0x%08x eligible=%b",
            decision?.name?.lowercase() ?: "none",
            attribute?.packageName ?: "unknown",
            attribute?.inputType ?: 0,
            isCurrentEditorSuggestionEligible,
        )
    }

    /**
     * Records which editor the keyboard was handed, once per field focus.
     *
     * A report that autocorrect never fires is unactionable without this. The whole verified
     * replacement path rests on getExtractedText, which is the host app's to implement, and a
     * WebView, a Compose field and a plain EditText do not answer alike. The package name and
     * input type say which one was in front of the user; neither is user content.
     */
    private fun logEditorSession(attribute: EditorInfo?, restarting: Boolean) {
        if (restarting) return
        Timber.d(
            "Editor session: package=%s inputType=0x%08x imeOptions=0x%08x eligible=%b learning=%b",
            attribute?.packageName ?: "unknown",
            attribute?.inputType ?: 0,
            attribute?.imeOptions ?: 0,
            isCurrentEditorSuggestionEligible,
            isPersonalizedLearningAllowed,
        )
    }

    override fun onStartInputView(
        info: android.view.inputmethod.EditorInfo?,
        restarting: Boolean,
    ) {
        super.onStartInputView(info, restarting)
        refreshFrenchAdaptiveKeyState()
        // Start of a field, or the same field shown again: always decide afresh.
        refreshAutoCapitalization(force = true)
        // onStartInput emptied the bar; a word already before the cursor gets its suggestions back.
        refreshSuggestionsFromEditor()
        // Another app, or another field: a copy made there is offered here (#420).
        refreshPasteOffer()
        // A pill that expired while the keyboard was hidden goes before it is drawn (#439).
        refreshRecoveredTranscription()
        // A shortcut added in the system settings since the last opening expands from now on.
        if (!restarting) reloadTextReplacements()
        // A shared voice note never shown opens the reader, once, unless something holds the area (#428).
        voiceNoteReader.isKeyboardVisible = true
        voiceNoteReader.keyboardShown(
            dictationOwnsArea = _appDictationActive.value || _serviceState.value !is DictationState.Idle,
            keysShowing = !_isEmojiPickerOpen.value && !_isKeyboardPanelOpen.value,
        )
        // WHY (#112): "did the user ever open the Dictus keyboard?" was unanswerable from an export.
        Timber.d("Keyboard shown: package=%s, restarting=%b", info?.packageName ?: "unknown", restarting)
    }

    override fun onCreateInputView(): View = super.onCreateInputView().also { view ->
        // The first decision after a rotation can read the insets of the old orientation;
        // decide again once the new keyboard is laid out with its own.
        view.addOnLayoutChangeListener { v, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) v.post { updateFullscreenMode() }
        }
    }

    /** Dictus decides when it goes fullscreen (#355): see [usesFullscreenMode]. */
    override fun onEvaluateFullscreenMode(): Boolean {
        val systemDefault = super.onEvaluateFullscreenMode()
        val room = roomAboveKeyboardDp()
        val fullscreen = usesFullscreenMode(systemDefault, room)
        val decision = "Fullscreen mode: $fullscreen (system default $systemDefault, ${room.roundToInt()} dp above the keyboard)"
        if (decision != lastFullscreenDecision) {
            lastFullscreenDecision = decision
            Timber.d(decision)
        }
        return fullscreen
    }

    /**
     * The screen's height between the status bar and the top of the keyboard, in dp.
     *
     * The keyboard is the height [keyboardSizing] gives it, as the keyboard composable computes
     * it, plus the navigation bar band under the keys from the IME window's insets. Not the
     * laid-out view: in fullscreen it loses the band, which would undo the decision it led to.
     */
    private fun roomAboveKeyboardDp(): Float {
        val density = resources.displayMetrics.density
        val insets = window?.window?.decorView?.rootWindowInsets
            ?.let { WindowInsetsCompat.toWindowInsetsCompat(it) }
        val top = maxOf(
            insets?.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout())?.top ?: 0,
            statusBarOfDisplayPx(),
        )
        val band = insets?.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.captionBar())?.bottom ?: 0
        val configuration = resources.configuration
        val sizing = keyboardSizing(
            screenWidthDp = configuration.screenWidthDp.toFloat(),
            screenHeightDp = configuration.screenHeightDp.toFloat(),
            fontScale = configuration.fontScale,
            numberRow = _numberRowEnabled.value,
            smallestScreenWidthDp = configuration.smallestScreenWidthDp,
        )
        return (screenHeightPx() - top - band) / density - sizing.totalHeightDp
    }

    /**
     * The status bar's height from the display's metrics. The IME window's own insets leave it
     * out on Android 11 (the window starts under it), which counted it as room for the app.
     */
    private fun statusBarOfDisplayPx(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
        return getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.displayCutout())
            .top
    }

    private fun screenHeightPx(): Int {
        val windowManager = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.height()
        } else {
            @Suppress("DEPRECATION") // The only full-screen size on Android 10.
            DisplayMetrics().also { windowManager.defaultDisplay.getRealMetrics(it) }.heightPixels
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        Timber.d("Keyboard hidden: finishingInput=%b", finishingInput)
        voiceNoteReader.isKeyboardVisible = false
        systemSpelling?.latencySummary()?.let { Timber.d("System spell checker: %s", it) }
        cancelActiveTouch()
        dictationFeedback.onKeyboardHidden()
        // The next opening starts without a run of symbols (#286).
        _keyboardSession.value++
        super.onFinishInputView(finishingInput)
    }

    /**
     * Ends any gesture still in progress on the keyboard.
     *
     * WHY (#212): a finger can still be on a key when the keyboard hides or the editor
     * changes. The system only cancels that touch once the IME window is gone, ~0.8 s
     * later on the emulator, and a held backspace keeps deleting until then. A cancel
     * dispatched with no gesture in progress is ignored.
     */
    private fun cancelActiveTouch() {
        val decorView = window?.window?.decorView ?: return
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        decorView.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    override fun onFinishInput() {
        correctionSessionId++
        trackpadCursor.forget()
        swipedWord = null
        editorPolicyTracker.reset()
        autocorrectCoordinator.finishSession()
        predictionCoordinator.finishSession()
        isCurrentEditorSuggestionEligible = false
        isPersonalizedLearningAllowed = false
        transcriptionRetentionSession.restrict(
            editorEligible = false,
            personalizedLearningAllowed = false,
        )
        _currentWord.value = ""
        clearSuggestionState()
        isEditorSelectionCollapsed = false
        editorSelStart = -1
        editorSelEnd = -1
        dictationFeedback.withdraw()
        _frenchAdaptiveKeyState.value = FrenchAdaptiveKey.DEFAULT
        autoCapMode = AutoCapMode.NONE
        lastAutoCapContext = null
        autoFullStop.clear()
        isAutoFullStopAllowed = false
        super.onFinishInput()
    }

    /**
     * Bind to DictationService using explicit component name.
     *
     * BIND_AUTO_CREATE ensures the service is created if not already running.
     * The service runs in the same process as the IME, so local binding
     * gives direct object access with zero IPC overhead.
     */
    private fun bindDictationService() {
        val intent = Intent().apply {
            component = ComponentName(packageName, DICTATION_SERVICE_CLASS)
        }
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    /** State name without Recording's energy history, which would flood a log line. */
    private fun stateName(state: DictationState): String = state::class.simpleName ?: "unknown"

    /**
     * Handle mic button tap: start or stop recording.
     *
     * When idle, checks RECORD_AUDIO permission and delegates to the bound
     * controller which starts the foreground service and audio capture.
     * When recording, stops and returns to idle.
     */
    private fun handleMicTap() {
        Timber.d("handleMicTap called, state=%s, bound=%s", stateName(_serviceState.value), isBound)
        val controller = dictationController
        if (controller == null) {
            Timber.w("DictationService not bound, cannot toggle recording")
            return
        }

        when (_serviceState.value) {
            is DictationState.Idle -> {
                if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    Timber.w("RECORD_AUDIO permission not granted")
                    return
                }
                controller.startRecording(DictationSource.KEYBOARD)
                Timber.d("Recording started via mic tap")
            }
            is DictationState.Recording -> {
                controller.stopRecording()
                Timber.d("Recording stopped via mic tap")
            }
            is DictationState.Transcribing -> {
                // Ignore mic taps during transcription -- user must wait.
                Timber.d("Mic tap ignored during transcription")
            }
        }
    }

    /**
     * The keyboard's ✓: stop, transcribe, insert or offer the text, or show why there is none. A call that
     * arrives while recording takes the same path (#523), so its text lands where ✓ would put it, and so does
     * the silence auto-stop (#485).
     */
    private fun confirmKeyboardDictation() {
        val controller = dictationController
        if (controller != null) {
            // Held from the request to the outcome: a ✓ tap and a silence auto-stop queued together confirm
            // the take once (#485). A second confirmation would find no audio and end the take while the
            // first one transcribes.
            if (keyboardStopClaimed) {
                Timber.i("Stop ignored: this take is already being stopped, surface=keyboard")
                return
            }
            keyboardStopClaimed = true
            val retention = transcriptionRetentionSession.consume()
            bindingScope.launch {
                val outcome = try {
                    controller.confirmAndTranscribe(retention)
                } finally {
                    keyboardStopClaimed = false
                }
                dictationFeedback.onOutcome(outcome) { text ->
                    val delivery = DictationDelivery.decide(
                        enabled = pasteTranscriptionEnabled,
                        hasEditor = currentInputConnection != null,
                        isKeyboardShown = isInputViewShown,
                        editorSessionAtStart = dictationEditorSession,
                        editorSession = editorSession,
                    )
                    if (delivery is DictationDelivery.Decision.Offer) {
                        offerRecoveredTranscription(text, delivery.reason)
                        return@onOutcome
                    }
                    val committed = insertDictation(text)
                    insertHaptic.onInserted(committed)
                    Timber.tag(LogCategory.INSERT.name).i(
                        PrivacySafeLog.dictationInserted(
                            text,
                            committed,
                            DictationTrace.lastId(),
                            DictationTrace.elapsedMs(),
                        ),
                    )
                    // Clear suggestions after voice transcription so the bar
                    // does not show stale suggestions from the last typed word.
                    // Suggestions resume when user types on keyboard.
                    _suggestions.value = emptyList()
                    _currentWord.value = ""
                }
                when (outcome) {
                    TranscriptionOutcome.NoWordsDetected ->
                        Timber.i("No words detected notice shown: surface=keyboard")
                    TranscriptionOutcome.Failed ->
                        Timber.w("Transcription failed, nothing inserted")
                    is TranscriptionOutcome.Transcribed -> Unit
                }
            }
        }
    }

    @Composable
    override fun KeyboardContent() {
        val dictationState by _serviceState.collectAsState()
        val appDictationActive by _appDictationActive.collectAsState()
        val engineState by _engineState.collectAsState()
        val isEmojiPickerOpen by _isEmojiPickerOpen.collectAsState()
        val keyboardPanelEnabled by _keyboardPanelEnabled.collectAsState()
        val isKeyboardPanelOpen by _isKeyboardPanelOpen.collectAsState()
        val keyboardPanelState by _keyboardPanelState.collectAsState()
        val currentWord by _currentWord.collectAsState()
        val suggestions by _suggestions.collectAsState()
        val autocorrectUndo by _autocorrectUndo.collectAsState()
        val isDictationUndoAvailable by dictationUndo.isAvailable.collectAsState()
        val dictationNoticeMessage by dictationNotice.message.collectAsState()
        val suggestionMode by _suggestionMode.collectAsState()
        val keepsTypedWord by typedWordRow.keepsTypedWord.collectAsState()
        val correctsTypedWord by typedWordRow.correctsTypedWord.collectAsState()
        val predictionToken by _predictionToken.collectAsState()
        val suggestionTrace by _suggestionTrace.collectAsState()
        val isCompletionPending by _completionPending.collectAsState()
        val frenchAdaptiveKeyState by _frenchAdaptiveKeyState.collectAsState()
        val returnKeyStyle by _returnKeyStyle.collectAsState()
        val autoCapSignal by _autoCapSignal.collectAsState()
        val keyboardSession by _keyboardSession.collectAsState()
        val activeKeyboardState by _activeKeyboardState.collectAsState()
        val offersPaste by _offersPaste.collectAsState()
        val offersPasteTranscription by recoveredTranscription.isOffered.collectAsState()
        val voiceNotesWaiting by voiceNoteReader.waiting.collectAsState()
        val voiceNoteReaderState by voiceNoteReader.reader.collectAsState()
        // A note that lands under the user's eyes: one light haptic, and ☰ lights up (#428).
        val hostView = LocalView.current
        LaunchedEffect(Unit) { voiceNoteReader.arrivals.collect { HapticHelper.performInsertHaptic(hostView) } }
        val activeLanguage = activeKeyboardState.language
        val activeLayout = activeKeyboardState.layout
        val usesFrenchAdaptiveKey = KeyboardPreferenceResolver.usesFrenchAdaptiveKey(
            activeLanguage,
            activeLayout,
        )

        val gatedMicTap = gatedMicTap@{
            // The mic has no disabled state since #247: a tap during an app dictation is
            // refused here, so it can never stop the app's recording (#248).
            if (appDictationActive) {
                Timber.i("Keyboard mic tap refused: dictation in progress in the app")
                return@gatedMicTap
            }
            autocorrectCoordinator.onOtherInput()
            dictationFeedback.withdraw()
            val micGranted = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (dictationState is DictationState.Idle && micGranted) DictationTrace.begin(source = "keyboard")
            // Logged on entry, before any branch can return, so a tap that goes nowhere still
            // leaves a line saying why (#112).
            Timber.i(
                "Mic tap: state=%s, bound=%b, mic=%s, engine=%s",
                stateName(dictationState),
                isBound,
                if (micGranted) "granted" else "denied",
                engineState,
            )
            if (DictationStartGuard.canStartNewDictation(dictationState)) {
                startKeyboardDictation(KeyboardMicTap.decide(engineState, micGranted))
            } else {
                handleMicTap()
            }
        }

        // Read theme preference from DataStore and map to ThemeMode.
        // The entryPoint provides DataStore access via Hilt SingletonComponent.
        val themeKey by entryPoint.dataStore().data
            .map { it[PreferenceKeys.THEME] ?: "dark" }
            .collectAsState(initial = "dark")
        val themeMode = when (themeKey) {
            "light" -> ThemeMode.LIGHT
            "auto" -> ThemeMode.AUTO
            else -> ThemeMode.DARK
        }

        // Distinct from the configurable recording start/stop/cancel sounds.
        val keySoundsFlow = remember {
            entryPoint.dataStore().data.map { it[PreferenceKeys.KEY_SOUNDS_ENABLED] ?: true }
        }
        val keySoundsEnabled by keySoundsFlow.collectAsState(initial = true)


        val switchKeyboard = {
            autocorrectCoordinator.onOtherInput()
            val imm = getSystemService(INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.showInputMethodPicker()
        }
        val cycleKeyboardLanguage = {
            autocorrectCoordinator.onOtherInput()
            clearSuggestionState()
            dictionaryEngine.invalidateSuggestions()
            bindingScope.launch {
                cycleKeyboardLanguage(entryPoint.dataStore())
            }
            Unit
        }
        val openDictusSettings = {
            // iOS leavePanel: the panel is a menu, not a place, so coming back finds the keys.
            _isKeyboardPanelOpen.value = false
            autocorrectCoordinator.onOtherInput()
            clearSuggestionState()
            val authorization = SettingsLaunchAuthorization.issue()
            val intent = Intent(AppLaunchContract.ACTION_OPEN_SETTINGS).apply {
                component = ComponentName(packageName, AppLaunchContract.MAIN_ACTIVITY_CLASS)
                putExtra(AppLaunchContract.EXTRA_AUTHORIZATION, authorization)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            try {
                startActivity(intent)
            } catch (error: RuntimeException) {
                SettingsLaunchAuthorization.revoke(authorization)
                Timber.e(error, "Unable to open Dictus Settings from IME")
            }
        }

        // The keyboard's height follows the screen, and the labels the font size up to a cap (#127).
        // The number row adds a row in portrait (#135), and the keyboard follows the switch live.
        val numberRowEnabled by _numberRowEnabled.collectAsState()
        val sizing = rememberKeyboardSizing(numberRow = numberRowEnabled)
        val density = LocalDensity.current
        val labelDensity = remember(density, sizing.labelFontScale) {
            Density(density.density, sizing.labelFontScale)
        }

        // Nothing covers the keyboard while the model loads, fails or is missing (#247).
        val spatialEnabled by _spatialEnabled.collectAsState()
        val iosTypingFixesEnabled by _iosTypingFixesEnabled.collectAsState()
        val accentStripHitTestEnabled by _accentStripHitTestEnabled.collectAsState()
        val suggestionCapsulesEnabled by _suggestionCapsulesEnabled.collectAsState()
        val lightKeyboardIosColors by _lightKeyboardIosColors.collectAsState()
        val swipeTypingEnabled by _swipeTypingEnabled.collectAsState()
        val swipeTrailEnabled by _swipeTrailEnabled.collectAsState()
        CompositionLocalProvider(
            LocalKeyboardSizing provides sizing,
            LocalDensity provides labelDensity,
            LocalKeyTouches provides spatialAutocorrect.keyTouches.takeIf { spatialEnabled },
            LocalIosTypingFixes provides iosTypingFixesEnabled,
            LocalAccentStripHitTest provides accentStripHitTestEnabled,
            LocalApostropheReturnTaps provides apostropheReturnTaps.takeIf { iosTypingFixesEnabled },
            LocalSuggestionCapsules provides suggestionCapsulesEnabled,
            LocalLightKeyboardIosColors provides lightKeyboardIosColors,
            LocalSwipeTyping provides swipeTyping.takeIf { swipeTypingEnabled },
            LocalSwipeTrail provides if (swipeTypingEnabled && swipeTrailEnabled) swipeTrail else null,
        ) {
        Column(modifier = Modifier.fillMaxWidth()) {
        // A tablet or an open foldable centres the keyboard at a capped width; a phone is unchanged (#365).
        BoundedKeyboardWidth(sizing.maxWidthDp, themeMode, lightKeyboardIosColors) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // An app dictation shows the keyboard, mic disabled, never its recording UI or ✓ (#248).
            when (if (appDictationActive) DictationState.Idle else dictationState) {
            is DictationState.Idle -> voiceNoteReaderState?.let { reader ->
                DictusTheme(themeMode = themeMode, iosLightKeyboard = lightKeyboardIosColors) {
                    VoiceNoteReaderScreen(
                        pages = reader.pages,
                        onClose = { voiceNoteReader.close("close") },
                        onInsert = { id -> voiceNoteReader.insert(id, ::insertVoiceNote) },
                        onOpenInDictus = { id ->
                            voiceNoteReader.openInDictus(id)
                            openVoiceNoteInDictus(id)
                        },
                        onDelete = voiceNoteReader::deleteFromKeyboard,
                        onPageShown = voiceNoteReader::pageShown,
                    )
                }
            } ?: run {
                val barLine = SuggestionBarTrace.line(
                    slot = ToolbarCentreSlot.resolve(
                        notice = dictationNoticeMessage,
                        appDictationInProgress = appDictationActive,
                        offersDictationUndo = isDictationUndoAvailable,
                        hasSuggestions = ToolbarCentreSlot.hasSuggestions(
                            suggestions,
                            autocorrectUndo,
                            ToolbarCentreSlot.pendingWord(isCompletionPending, suggestionMode, currentWord),
                        ),
                        offersPaste = offersPaste,
                        offersPasteTranscription = offersPasteTranscription,
                    ),
                    trace = suggestionTrace,
                    mode = suggestionMode,
                    currentWord = currentWord,
                    suggestions = suggestions,
                    undoOffer = autocorrectUndo,
                )
                // Logged from what the composition receives, so a bar that the service filled
                // but the screen never showed tells itself apart from one never filled.
                LaunchedEffect(barLine, suggestions) { Timber.d(barLine) }
                KeyboardScreen(
                    onCommitText = { text -> commitText(text) },
                    onDeleteBackward = { deleteBackward() },
                    onDeleteWordBackward = { deleteWordBackward() },
                    onDeleteSwipeMove = { move -> deleteSwipeMove(move) },
                    onDeleteSwipeEnd = { endDeleteSwipe() },
                    onSendReturn = { sendReturnKey() },
                    languageProfile = activeLanguage.profile,
                    onCycleLanguage = cycleKeyboardLanguage,
                    onOpenSettings = openDictusSettings,
                    onMicTap = gatedMicTap,
                    isMicEnabled = !appDictationActive,
                    isEmojiPickerOpen = isEmojiPickerOpen,
                    onEmojiToggle = {
                        autocorrectCoordinator.onOtherInput()
                        _isEmojiPickerOpen.value = !_isEmojiPickerOpen.value
                    },
                    onEmojiSelected = { emoji ->
                        swipedWord = null
                        commitText(emoji)
                    },
                    currentWord = currentWord,
                    suggestions = suggestions,
                    suggestionMode = suggestionMode,
                    keepsTypedWord = keepsTypedWord,
                    correctsTypedWord = correctsTypedWord,
                    isCompletionPending = isCompletionPending,
                    predictionToken = predictionToken,
                    isDictationUndoAvailable = isDictationUndoAvailable,
                    onUndoDictation = { undoLastDictation() },
                    dictationNotice = dictationNoticeMessage,
                    onRequestMicrophone = {
                        dictationFeedback.withdraw()
                        openDictus(AppLaunchContract.ACTION_REQUEST_MICROPHONE)
                    },
                    isAppDictationInProgress = appDictationActive,
                    autocorrectUndo = autocorrectUndo,
                    onUndoAutocorrect = { undoAutocorrect() },
                    offersPaste = offersPaste,
                    onPaste = { pasteClipboard() },
                    offersPasteTranscription = offersPasteTranscription,
                    onPasteTranscription = { pasteRecoveredTranscription() },
                    onSuggestionSelected = { suggestion, renderedPredictionToken ->
                        // A tap drawn as a prediction keeps its guarded path, even if a swipe's
                        // readings replaced the bar since: only a tap without a token is a reading.
                        if (renderedPredictionToken == null &&
                            _suggestionMode.value == SuggestionPresentationMode.SWIPE_ALTERNATIVES
                        ) {
                            replaceSwipedWord(suggestion)
                            return@KeyboardScreen
                        }
                        swipedWord = null
                        autocorrectCoordinator.onOtherInput()
                        dictationFeedback.withdraw()
                        val ic = currentInputConnection ?: return@KeyboardScreen
                        // A callback carrying a prediction token must always take the guarded
                        // prediction path. Never reinterpret a delayed prediction tap as a
                        // completion after newer state has changed the visible mode.
                        if (
                            renderedPredictionToken != null ||
                            _suggestionMode.value == SuggestionPresentationMode.PREDICTION
                        ) {
                            // Model words bypass correction and personalized learning.
                            // Read the engine's current activation synchronously so a newly
                            // accepted language cannot race its asynchronous UI collector.
                            configurePredictionCoordinator()
                            val token = renderedPredictionToken
                            val result = if (token == null) {
                                NextWordPredictionInsertResult.REJECTED_UNCHANGED
                            } else {
                                predictionCoordinator.selectAndChain(
                                    InputConnectionAutocorrectEditor(ic),
                                    token,
                                    suggestion,
                                    dictionaryEngine::requestPredictions,
                                )
                            }
                            if (result == NextWordPredictionInsertResult.APPLIED) {
                                refreshFrenchAdaptiveKeyState()
                                val next = predictionCoordinator.latestToken
                                if (next != null) {
                                    _currentWord.value = ""
                                    _suggestions.value = emptyList()
                                    _suggestionMode.value = SuggestionPresentationMode.PREDICTION
                                    latestSuggestionRequestId = next.requestId
                                    _predictionToken.value = next
                                } else {
                                    clearSuggestionState()
                                }
                            } else {
                                clearSuggestionState()
                            }
                            return@KeyboardScreen
                        }
                        // Replace the current word fragment with the selected completion + space.
                        val word = _currentWord.value
                        if (word.isNotEmpty()) {
                            ic.deleteSurroundingText(word.length, 0)
                        }
                        ic.commitText("$suggestion ", 1)
                        refreshFrenchAdaptiveKeyState()
                        // Count suggestion selection toward personal dictionary learning (2 taps = learned).
                        runPersonalizedLearning(PersonalizedLearningEntryPoint.MANUAL_SUGGESTION) {
                            dictionaryEngine.personalDictionary.recordWordTyped(suggestion)
                        }
                        _suggestions.value = emptyList()
                        _currentWord.value = ""
                        requestNextWordPredictions()
                    },
                    onCurrentWordSelected = {
                        autocorrectCoordinator.onOtherInput()
                        dictationFeedback.withdraw()
                        // Commit the raw input as-is + space (user accepts what they typed)
                        val ic = currentInputConnection ?: return@KeyboardScreen
                        val word = _currentWord.value
                        if (word.isNotEmpty()) {
                            // Count the committed raw word toward personal dictionary learning.
                            runPersonalizedLearning(PersonalizedLearningEntryPoint.RAW_ACCEPTED_WORD) {
                                dictionaryEngine.personalDictionary.recordWordTyped(word)
                            }
                            ic.commitText(" ", 1)
                            refreshFrenchAdaptiveKeyState()
                            _suggestions.value = emptyList()
                            _currentWord.value = ""
                            requestNextWordPredictions()
                        }
                    },
                    themeMode = themeMode,
                    onKeySound = { keyType ->
                        keyboardSoundPlayer.play(keyType, keySoundsEnabled)
                    },
                    onMoveCursor = { delta ->
                        autocorrectCoordinator.onOtherInput()
                        dictationFeedback.withdraw()
                        clearSuggestionState()
                        currentInputConnection?.let { trackpadCursor.moveBy(it, delta) }
                        refreshFrenchAdaptiveKeyState()
                    },
                    onMoveCursorRows = { delta ->
                        currentInputConnection?.let { connection ->
                            // Withdrawn only before a move: up on the first row (or down on the
                            // last) changes nothing and keeps the undo offers.
                            trackpadCursor.moveByRows(
                                connection,
                                delta,
                                trackpadTextMetrics(),
                                editorMultiLine = editorAllowsMultipleLines(currentInputEditorInfo?.inputType ?: 0),
                            ) {
                                autocorrectCoordinator.onOtherInput()
                                dictationFeedback.withdraw()
                                clearSuggestionState()
                            }
                        }
                        refreshFrenchAdaptiveKeyState()
                    },
                    // Each gesture starts from a full read: typing between two gestures moves the
                    // cursor in editors that never report selections.
                    onTrackpadActiveChange = { active -> if (active) trackpadCursor.forget() },
                    keyboardLayout = activeLayout.persistedValue,
                    frenchAdaptiveKeyState = if (usesFrenchAdaptiveKey) {
                        frenchAdaptiveKeyState
                    } else {
                        FrenchAdaptiveKey.DEFAULT
                    },
                    onFrenchAdaptiveKey = {
                        if (usesFrenchAdaptiveKey) {
                            handleFrenchAdaptiveKey()
                        } else {
                            commitText("'")
                        }
                    },
                    onFrenchAdaptiveVariant = { variant ->
                        if (usesFrenchAdaptiveKey) handleFrenchAdaptiveVariant(variant)
                    },
                    autoCapSignal = autoCapSignal,
                    keyboardSession = keyboardSession,
                    returnKeyStyle = returnKeyStyle,
                    onSwipedWord = { readings, shifted, capsLock -> commitSwipedWord(readings, shifted, capsLock) },
                    keyboardPanelEnabled = keyboardPanelEnabled,
                    isPanelOpen = isKeyboardPanelOpen,
                    onPanelToggle = {
                        autocorrectCoordinator.onOtherInput()
                        // One area mode at a time, as iOS KeyboardAreaMode: the panel replaces emoji.
                        _isEmojiPickerOpen.value = false
                        _isKeyboardPanelOpen.value = !_isKeyboardPanelOpen.value
                    },
                    menuHalo = voiceNotesWaiting.isNotEmpty(),
                    onOpenVoiceNotes = {
                        autocorrectCoordinator.onOtherInput()
                        _isEmojiPickerOpen.value = false
                        _isKeyboardPanelOpen.value = false
                        voiceNoteReader.openFromTap()
                    },
                    panelState = keyboardPanelState,
                    onSelectPanelLanguage = { language ->
                        // The cycle's clean-up: the word in progress belongs to the old language.
                        // Only the clean-up is gated: the edit itself compares with the stored
                        // language, which may already be ahead of the loaded dictionary.
                        if (keyboardPanelState.rows.none { it.isActive && it.language == language }) {
                            autocorrectCoordinator.onOtherInput()
                            clearSuggestionState()
                            dictionaryEngine.invalidateSuggestions()
                            Timber.d("Keyboard panel: language %s", language.code)
                        }
                        bindingScope.launch {
                            entryPoint.dataStore().edit { KeyboardPanelState.selectLanguage(it, language) }
                        }
                    },
                    onSelectPanelLayout = { layout, language ->
                        bindingScope.launch {
                            entryPoint.dataStore().edit { KeyboardPanelState.selectLayout(it, layout, language) }
                        }
                        Timber.d("Keyboard panel: %s on %s", language.code, layout.persistedValue)
                    },
                )
            }
            is DictationState.Recording -> {
                val recording = dictationState as DictationState.Recording
                // A dictation takes the whole area: an open reader closes, its notes stay waiting.
                LaunchedEffect(Unit) { voiceNoteReader.close("dictation") }

                // RecordingScreen smooths the raw levels itself (LiveWaveform), so the
                // per-frame animation never recomposes this root.

                // Wrap in DictusTheme so MaterialTheme.colorScheme.background
                // resolves to the Dictus brand colors instead of Material 3 defaults
                // (which have a pinkish/rose tint).
                DictusTheme(themeMode = themeMode, iosLightKeyboard = lightKeyboardIosColors) {
                    RecordingScreen(
                        elapsedMs = recording.elapsedMs,
                        energy = recording.energy,
                        onCancel = {
                            dictationController?.cancelRecording()
                            transcriptionRetentionSession.reset()
                            Timber.d("Recording cancelled")
                        },
                        onConfirm = ::confirmKeyboardDictation,
                        onSwitchKeyboard = switchKeyboard,
                        onMicTap = gatedMicTap,
                    )
                }
            }
            is DictationState.Transcribing -> {
                // Wrap in DictusTheme so MaterialTheme.colorScheme.background
                // resolves to the Dictus brand colors instead of Material 3 defaults.
                DictusTheme(themeMode = themeMode, iosLightKeyboard = lightKeyboardIosColors) {
                    TranscribingScreen()
                }
            }
            }
        }
        }
        // The navigation bar draws over the bottom of the IME window: the keys stay above it, on
        // the keyboard's colour (#127). With gestures the bar is a 24 dp handle, but Android 13+
        // also draws the IME's ⌄ and ⌨ buttons there, reported as a 48 dp caption bar
        // (InputMethodService NavigationBarController.getImeCaptionBarHeight).
        DictusTheme(themeMode = themeMode, iosLightKeyboard = lightKeyboardIosColors) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .windowInsetsBottomHeight(WindowInsets.navigationBars.union(WindowInsets.captionBar)),
            )
        }
        }
        }
    }

    /** « Insérer » in the voice note reader (#428): the whole transcript, at the cursor. */
    private fun insertVoiceNote(text: String): Boolean {
        val connection = currentInputConnection ?: return false
        autocorrectCoordinator.onOtherInput()
        clearSuggestionState()
        return connection.commitText(text, 1)
    }

    /** « Ouvrir dans Dictus » (#428): the History, on the note's transcript card. */
    private fun openVoiceNoteInDictus(id: String) {
        val intent = Intent(AppLaunchContract.ACTION_OPEN_VOICE_NOTE).apply {
            component = ComponentName(packageName, AppLaunchContract.MAIN_ACTIVITY_CLASS)
            putExtra(AppLaunchContract.EXTRA_VOICE_NOTE_ID, id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        try {
            startActivity(intent)
        } catch (error: RuntimeException) {
            Timber.e(error, "Unable to open a voice note in Dictus from IME")
        }
    }

    /**
     * A mic tap from idle with the microphone granted (#247).
     *
     * The prewarm is a no-op when the selected model is loaded or loading, retries a failed load,
     * loads a newly selected model, and re-checks the disk for a missing one. If the load fails
     * again, the transcription retries it with the audio in hand, then the bar shows the failure
     * notice.
     *
     * Without the microphone nothing starts and the bar shows the notice (#307). That check comes
     * first because the notice does not need the service.
     */
    private fun startKeyboardDictation(tap: KeyboardMicTap) {
        if (tap == KeyboardMicTap.MICROPHONE_REFUSED) {
            Timber.w("RECORD_AUDIO permission not granted: notice shown")
            dictationNotice.show(DictationNotice.Message.MicrophoneRefused)
            return
        }
        val controller = dictationController
        if (controller == null) {
            // A dead mic button and an unused keyboard must not leave the same empty log (#112).
            Timber.w("Mic tap dropped: DictationService not bound")
            return
        }
        if (controller.isCallHoldingMicrophone()) {
            // iOS KeyboardCallGuard: the tap is declined in place, with the app's sentence (#523).
            Timber.w("Mic tap refused: a call holds the microphone, notice shown")
            dictationNotice.show(DictationNotice.Message.CallHoldsMicrophone)
            DictationTrace.end()
            return
        }
        controller.prewarmEngine()
        if (tap == KeyboardMicTap.OPEN_MODELS) {
            DictationTrace.end()
            // iOS `intent=prepare`: the Models tab is where the user downloads a model.
            openDictus(AppLaunchContract.ACTION_OPEN_MODELS)
            return
        }
        transcriptionRetentionSession.begin(
            isCurrentEditorSuggestionEligible,
            isPersonalizedLearningAllowed,
        )
        // A new dictation is the user moving on: the pill describes the previous one (#439).
        if (recoveredTranscription.isOffered.value) {
            clearRecoveredTranscription()
            Timber.d("Recovered transcription cleared: reason=new-dictation")
        }
        dictationEditorSession = editorSession
        controller.startRecording(DictationSource.KEYBOARD)
    }

    private fun openDictus(action: String) {
        val intent = Intent(action).apply {
            component = ComponentName(packageName, AppLaunchContract.MAIN_ACTIVITY_CLASS)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        try {
            startActivity(intent)
            Timber.i("Opened Dictus from the keyboard: action=%s", action)
        } catch (error: RuntimeException) {
            Timber.e(error, "Unable to open Dictus from the keyboard: action=%s", action)
        }
    }

    /**
     * Commits text to the currently focused editor field.
     *
     * @return false when there is no editor, or the editor refused the commit.
     */
    fun commitText(text: String): Boolean {
        val inputConnection = currentInputConnection ?: return false
        dictationFeedback.withdraw()
        val swiped = takeSwipedWordBeforeCursor(inputConnection)
        val committed = if (
            text == " " && isAutoFullStopAllowed &&
            autoFullStop.onSpace(inputConnection, isEditorSelectionCollapsed)
        ) {
            // Second space after a word: ". " was written instead. Like iOS, it also closes the
            // autocorrect undo window, since the text no longer matches what that undo expects.
            autocorrectCoordinator.onOtherInput()
            requestNextWordPredictions()
            true
        } else if (swiped != null && (text == " " || AutocorrectTrigger.commitsWord(text))) {
            // A swiped word is a word the decoder read in the dictionary: space and punctuation
            // never correct it (iOS `autocorrectBeforeCursor`, #432).
            autocorrectCoordinator.onOtherInput()
            val plainCommitted = inputConnection.commitText(text, 1)
            if (text == " ") {
                requestNextWordPredictions()
            } else {
                autoFullStop.clear()
                spatialAutocorrect.clear()
                clearSuggestionState()
            }
            plainCommitted
        } else if (text == " ") {
            val ending = bilingualWordEnding()
            var plainCommitted = true
            val result = autocorrectCoordinator.onSpace(InputConnectionAutocorrectEditor(inputConnection)) {
                plainCommitted = inputConnection.commitText(" ", 1)
            }
            if (wordEnded(result, plainCommitted)) bilingualWordEnded(ending)
            recordAutocorrectOutcome(
                autocorrectCoordinator.lastSpaceDiagnosis,
                autocorrectCoordinator.lastSpaceDetail,
            )
            if (result != AutocorrectSpaceResult.INDETERMINATE) {
                requestNextWordPredictions(result)
            } else {
                clearSuggestionState()
            }
            result != AutocorrectSpaceResult.INDETERMINATE
        } else if (AutocorrectTrigger.commitsWord(text)) {
            // A comma, a full stop and the like end the word before them, as on iOS (#268): it is
            // corrected there, and the mark follows it with no space.
            autoFullStop.clear()
            var plainCommitted = true
            val ending = bilingualWordEnding()
            val result = autocorrectCoordinator.onWordEnd(
                InputConnectionAutocorrectEditor(inputConnection),
                trailing = text,
            ) {
                plainCommitted = inputConnection.commitText(text, 1)
            }
            if (wordEnded(result, plainCommitted)) bilingualWordEnded(ending)
            recordAutocorrectOutcome(
                autocorrectCoordinator.lastSpaceDiagnosis,
                autocorrectCoordinator.lastSpaceDetail,
            )
            spatialAutocorrect.clear()
            clearSuggestionState()
            when (result) {
                AutocorrectSpaceResult.CORRECTED -> true
                AutocorrectSpaceResult.PLAIN_SPACE -> plainCommitted
                AutocorrectSpaceResult.INDETERMINATE -> false
            }
        } else {
            autoFullStop.clear()
            clearSuggestionState(reason = "typing", awaitCompletion = true)
            val revert = autocorrectCoordinator.revertIfAddress(InputConnectionAutocorrectEditor(inputConnection), text)
            if (revert != AutocorrectAddressRevert.UNCHANGED) {
                Timber.d("Autocorrect revert before an address: %s", revert)
            }
            if (revert == AutocorrectAddressRevert.INDETERMINATE) {
                // As after an indeterminate correction: nothing is written over an unknown state.
                autocorrectCoordinator.onOtherInput()
                // Nor does any selection update follow to ask for completions.
                _completionPending.value = false
                false
            } else {
                // Right after a swiped word, a letter starts the next word after a space (iOS
                // `spaceAfterSwipedWord`, #432).
                if (swiped != null && SwipeTypingText.startsNextWord(text)) inputConnection.commitText(" ", 1)
                val typed = inputConnection.commitText(text, 1)
                if (typed) {
                    spatialAutocorrect.typed(text)
                    autocorrectCoordinator.onTextTyped(text)
                } else {
                    autocorrectCoordinator.onOtherInput()
                    _completionPending.value = false
                }
                typed
            }
        }
        refreshFrenchAdaptiveKeyState()
        refreshAutoCapitalization()
        return committed
    }

    /**
     * A swipe read [readings], best first (#432): the best goes in after a space unless the text
     * before ends in one or in opening punctuation, with a capital when [shifted] or when that space
     * starts a sentence, in capitals with [capsLock] (iOS `swipeTypingDidEnd`). Written as one
     * insertion, as iOS's `insertText`: the word before is not autocorrected by the swipe's space.
     * The word and its other readings are kept as [swipedWord] for the next key.
     */
    private fun commitSwipedWord(readings: List<String>, shifted: Boolean, capsLock: Boolean) {
        val inputConnection = currentInputConnection ?: return
        dictationFeedback.withdraw()
        val casing = swipeCasing(inputConnection.getTextBeforeCursor(SWIPE_CONTEXT, 0)?.toString(), shifted)
        // As the user writes them: a curated name, a text replacement's word or a brand in its casing (#432).
        val cased = SwipeTypingText.unique(swipeTyping.written(readings).map { casing.cased(it, capsLock) })
        val record = SwipedWord(cased.first(), casing.addsSpace, cased.drop(1))
        // Not typing: the autocorrect undo and the taps of the word before no longer apply.
        autocorrectCoordinator.onOtherInput()
        autoFullStop.clear()
        spatialAutocorrect.clear()
        clearSuggestionState(reason = "swipe")
        inputConnection.commitText(record.inserted, 1)
        swipedWord = record
        refreshFrenchAdaptiveKeyState()
        refreshAutoCapitalization()
        // The next three readings wait in the bar, the likeliest in the centre (iOS `swipeTypingDidEnd`).
        showSwipeBar(SuggestionPresentationMode.SWIPE_ALTERNATIVES, SwipeTypingText.barOrder(record.alternatives))
    }

    /** How a swiped word goes in after [before]: whether it needs a space, and its capital (iOS `swipeCasing`). */
    private class SwipeCasing(val addsSpace: Boolean, private val capital: Boolean) {
        fun cased(word: String, capsLock: Boolean) = SwipeTypingText.cased(word, capital, capsLock)
    }

    private fun swipeCasing(before: String?, shifted: Boolean): SwipeCasing {
        val addsSpace = SwipeTypingText.needsSpace(before)
        return SwipeCasing(addsSpace, SwipeTypingText.startsWithCapital(shifted, before, addsSpace, autoCapMode))
    }

    /**
     * The bar of a swipe (#432): its word so far ([SuggestionPresentationMode.SWIPE_PREVIEW]) or its
     * other readings in slot order ([SuggestionPresentationMode.SWIPE_ALTERNATIVES]). Any completion
     * or prediction still being computed is dropped (iOS `showSwipePreview`, `showSwipeAlternatives`).
     * With no other reading, the bar empties.
     */
    private fun showSwipeBar(mode: SuggestionPresentationMode, words: List<String>) {
        clearSuggestionState(reason = "swipe")
        if (!_suggestionsEnabled.value) return
        _currentWord.value = ""
        _suggestions.value = words
        if (mode == SuggestionPresentationMode.SWIPE_PREVIEW || words.isNotEmpty()) _suggestionMode.value = mode
    }

    /**
     * A swipe that typed nothing gives the bar back: the readings of the word a swipe typed before
     * it, while that word is still before the cursor, else the usual suggestions (iOS
     * `restoreBarAfterDroppedSwipe`).
     */
    private fun restoreBarAfterDroppedSwipe() {
        val record = swipedWord
        val before = currentInputConnection?.getTextBeforeCursor(SWIPE_CONTEXT, 0)?.toString()
        if (record != null && isEditorSelectionCollapsed && record.isBeforeCursor(before)) {
            showSwipeBar(SuggestionPresentationMode.SWIPE_ALTERNATIVES, SwipeTypingText.barOrder(record.alternatives))
        } else {
            clearSuggestionState(reason = "swipe dropped")
            refreshSuggestionsFromEditor()
        }
    }

    /**
     * A tap on one of the bar's readings after a swipe: it takes the swiped word's place, and the
     * word joins the readings offered (iOS `replaceSwipedWord`). When the text moved under the bar,
     * nothing is glued on: the bar empties.
     */
    private fun replaceSwipedWord(reading: String) {
        val inputConnection = currentInputConnection
        val record = swipedWord
        val change = record?.takeIf { inputConnection != null && isEditorSelectionCollapsed }
            ?.replacing(reading, inputConnection?.getTextBeforeCursor(SWIPE_CONTEXT, 0)?.toString())
        if (inputConnection == null || change == null) {
            swipedWord = null
            clearSuggestionState(reason = "swipe reading stale")
            return
        }
        dictationFeedback.withdraw()
        inputConnection.beginBatchEdit()
        val written = try {
            inputConnection.deleteSurroundingText(change.deleteCount, 0) &&
                inputConnection.commitText(change.insert, 1)
        } finally {
            inputConnection.endBatchEdit()
        }
        if (!written) {
            // The editor refused the edit (it is going away): no record of a word that may not be there.
            swipedWord = null
            clearSuggestionState(reason = "swipe reading refused")
            return
        }
        swipedWord = change.record
        refreshFrenchAdaptiveKeyState()
        refreshAutoCapitalization()
        showSwipeBar(SuggestionPresentationMode.SWIPE_ALTERNATIVES, SwipeTypingText.barOrder(change.record.alternatives))
    }

    /**
     * The swiped word right before the cursor, consumed: only the very next edit acts on it (iOS
     * `didTriggerKey`). Null without one, and then nothing is read from the editor; null too with
     * swipe typing off, text selected, or the text no longer ending with what the swipe put in.
     */
    private fun takeSwipedWordBeforeCursor(inputConnection: InputConnection, before: String? = null): SwipedWord? {
        val record = swipedWord ?: return null
        swipedWord = null
        if (!_swipeTypingEnabled.value || !isEditorSelectionCollapsed) return null
        val context = before ?: inputConnection.getTextBeforeCursor(SWIPE_CONTEXT, 0)?.toString()
        return record.takeIf { it.isBeforeCursor(context) }
    }

    /**
     * Commits a transcription and offers it for undo.
     *
     * The caret is expected right after the inserted text; a non-empty selection is replaced, so
     * the insertion starts at its lower bound. When the selection is unknown, [DictationUndo]
     * learns the position from the editor's next selection update instead.
     */
    private fun insertDictation(text: String): Boolean {
        if (currentInputConnection == null) return false
        val selectionStart = minOf(editorSelStart, editorSelEnd)
        val cursorAfter = if (selectionStart >= 0) selectionStart + text.length else null
        // A dictation is not typing: like iOS, an insertion the keyboard did not type closes the
        // autocorrect undo, and gets no space after a swiped word.
        autocorrectCoordinator.onOtherInput()
        swipedWord = null
        val committed = commitText(text)
        dictationUndo.recordInsertion(text, cursorAfter)
        return committed
    }

    /**
     * Keeps a dictation the field could not take for the « Coller la transcription » pill (#439,
     * iOS `KeyboardPolishCoordinator` l. 307-321 then `RecoveredTranscriptionChannel.note`). Logs
     * the reason and the length, never the text.
     */
    private fun offerRecoveredTranscription(text: String, reason: DictationDelivery.Reason) {
        recoveredTranscription.store(text)
        scheduleRecoveredTranscriptionExpiry()
        Timber.tag(LogCategory.INSERT.name).i(
            "Dictation not typed, offered as the paste pill: reason=%s chars=%d trace=%s",
            reason.logName,
            text.length,
            DictationTrace.lastId(),
        )
    }

    /**
     * The pill was tapped (#439, iOS `pasteRecoveredTranscription`, KeyboardState+RecoveredTranscription
     * l. 27-37): types the text here through [insertDictation], so the undo arms as after a
     * dictation. Past its window the tap types nothing and the pill goes.
     */
    private fun pasteRecoveredTranscription() {
        val text = recoveredTranscription.take()
        scheduleRecoveredTranscriptionExpiry()
        if (text == null) {
            Timber.d("Recovered transcription pasted: outcome=expired")
            return
        }
        dictationFeedback.withdraw()
        autoFullStop.clear()
        clearSuggestionState()
        val committed = insertDictation(text)
        insertHaptic.onInserted(committed)
        Timber.d("Recovered transcription pasted: outcome=%s chars=%d", if (committed) "inserted" else "refused", text.length)
        refreshFrenchAdaptiveKeyState()
        refreshAutoCapitalization()
    }

    private fun clearRecoveredTranscription() {
        recoveredTranscription.clear()
        scheduleRecoveredTranscriptionExpiry()
    }

    private fun refreshRecoveredTranscription() {
        recoveredTranscription.refresh()
        scheduleRecoveredTranscriptionExpiry()
    }

    /** One re-read queued for the pill's expiry, replacing any queued one (iOS l. 45-52). */
    private fun scheduleRecoveredTranscriptionExpiry() {
        recoveredTranscriptionExpiryJob?.cancel()
        val remaining = recoveredTranscription.remainingMs()
        recoveredTranscriptionExpiryJob = if (remaining != null && remaining > 0) {
            bindingScope.launch {
                delay(remaining + PASTE_EXPIRY_SLACK_MS)
                refreshRecoveredTranscription()
            }
        } else {
            null
        }
    }

    /**
     * Whether the toolbar offers Paste now (#420), and when that offer is to be taken down on a
     * keyboard nobody touches. Reads the clip's description only, and nothing with the setting off.
     */
    private fun refreshPasteOffer() {
        val now = System.currentTimeMillis()
        val offered = clipboardOffer.isOffered(
            enabled = _pasteOfferEnabled.value,
            clipboard = { ClipboardSnapshot.of(clipboardManager.primaryClipDescription) },
            now = now,
        )
        _offersPaste.value = offered
        pasteOfferExpiryJob?.cancel()
        val expiry = clipboardOffer.expiry()
        pasteOfferExpiryJob = if (offered && expiry != null) {
            bindingScope.launch {
                delay(expiry - now + PASTE_EXPIRY_SLACK_MS)
                refreshPasteOffer()
            }
        } else {
            null
        }
    }

    /**
     * Inserts the clipboard's text from the toolbar's Paste (#420, iOS `pasteClipboard`). The clip
     * is read here, after the tap and only then, and goes straight to the editor: it is never
     * logged, stored or kept. A clip that yields no text leaves the editor untouched and the
     * offer in place.
     */
    private fun pasteClipboard() {
        val inputConnection = currentInputConnection
        val clip = clipboardManager.primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (inputConnection != null && clip != null && !text.isNullOrEmpty()) {
            // Not typing: like a dictation, a paste closes the autocorrect undo.
            autocorrectCoordinator.onOtherInput()
            dictationFeedback.withdraw()
            autoFullStop.clear()
            clearSuggestionState()
            if (inputConnection.commitText(text, 1)) {
                clipboardOffer.notePasted(clip.description.timestamp)
                Timber.d("Clipboard pasted from the toolbar")
            }
            refreshFrenchAdaptiveKeyState()
            refreshAutoCapitalization()
        }
        refreshPasteOffer()
    }

    /**
     * Removes the last dictation, in one batch edit, only if it is still the text right before
     * the caret. Never logs the text itself.
     */
    private fun undoLastDictation() {
        val inputConnection = currentInputConnection
        if (inputConnection == null) {
            dictationFeedback.withdraw()
            return
        }
        autocorrectCoordinator.onOtherInput()
        inputConnection.beginBatchEdit()
        try {
            when (val decision = dictationUndo.consume { n -> inputConnection.getTextBeforeCursor(n, 0) }) {
                is DictationUndo.Decision.Delete -> {
                    inputConnection.deleteSurroundingText(decision.length, 0)
                    Timber.d("Dictation undone: length=%d", decision.length)
                }
                is DictationUndo.Decision.Refused ->
                    Timber.d("Dictation undo refused: %s", decision.reason)
            }
        } finally {
            inputConnection.endBatchEdit()
        }
        clearSuggestionState()
        refreshFrenchAdaptiveKeyState()
        refreshAutoCapitalization()
    }

    /**
     * Deletes one character before the cursor, or the selection. It never reverts an autocorrection (#276, iOS
     * `handleBackspace`): the undo chip of the suggestion bar does.
     */
    fun deleteBackward() {
        val inputConnection = currentInputConnection ?: return
        dictationFeedback.withdraw()
        contextBeforeBackspace = inputConnection.getTextBeforeCursor(DELETE_SWIPE_CONTEXT, 0)?.toString()
        clearSuggestionState()
        backspaceSwipedWord = null
        val swiped = takeSwipedWordBeforeCursor(inputConnection, contextBeforeBackspace)
        if (swiped != null) {
            // Right after a swipe, Delete takes back its whole word and the space it added (iOS
            // `handleBackspace`, #432).
            val count = swiped.inserted.length
            autoFullStop.clear()
            autocorrectCoordinator.onOtherInput()
            inputConnection.deleteSurroundingText(count, 0)
            spatialAutocorrect.clear()
            backspaceSwipedWord = DeleteWordSwipe.touchDownWord(
                before = contextBeforeBackspace,
                after = inputConnection.getTextBeforeCursor(DELETE_SWIPE_CONTEXT, 0)?.toString(),
                count = count,
            )
            Timber.d("Backspace: swiped word taken back, length=%d", count)
        } else if (autoFullStop.onBackspace(inputConnection, isEditorSelectionCollapsed)) {
            autocorrectCoordinator.onOtherInput()
            Timber.d("Backspace: full stop undone")
        } else {
            var accepted = false
            autocorrectCoordinator.onBackspace { accepted = sendBackspaceKey(inputConnection) }
            if (accepted) spatialAutocorrect.deleted()
            Timber.d("Backspace: DEL key accepted=%b selectionCollapsed=%b", accepted, isEditorSelectionCollapsed)
        }
        refreshFrenchAdaptiveKeyState()
        refreshAutoCapitalization()
    }

    /**
     * Puts back the word the user typed in place of its autocorrection, from the undo chip (#276,
     * iOS `performUndo`). Never logs either word.
     */
    private fun undoAutocorrect() {
        dictationFeedback.withdraw()
        autoFullStop.clear()
        val inputConnection = currentInputConnection
        if (inputConnection == null) {
            autocorrectCoordinator.onOtherInput()
            return
        }
        val result = autocorrectCoordinator.onUndoTapped(InputConnectionAutocorrectEditor(inputConnection))
        Timber.d("Autocorrect undo from the chip: %s", result)
        clearSuggestionState()
        _currentWord.value = ""
        refreshFrenchAdaptiveKeyState()
        refreshAutoCapitalization()
    }

    /** Deletes the preceding token during accelerated backspace repetition. */
    fun deleteWordBackward() {
        val inputConnection = currentInputConnection ?: return
        swipedWord = null
        dictationFeedback.withdraw()
        autoFullStop.clear()
        autocorrectCoordinator.onOtherInput()
        clearSuggestionState()
        Timber.d("Backspace repeat: %s", deletePrecedingWord(inputConnection))
        refreshFrenchAdaptiveKeyState()
        refreshAutoCapitalization()
    }

    /**
     * The finger on delete moved (#408): the slide deletes or gives back whole words, one per
     * letter-key width left of the touch-down. Returns null until it takes over.
     */
    private fun deleteSwipeMove(move: DeleteSwipeMove): DeleteWordSwipe.Change? {
        val inputConnection = currentInputConnection ?: return null
        val swipe = deleteSwipe ?: DeleteWordSwipe(
            editor = InputConnectionDeleteSwipeEditor(inputConnection, DELETE_SWIPE_CONTEXT),
            startX = move.startX,
            step = move.step,
            touchDownDeletion = DeleteWordSwipe.touchDownDeletion(
                before = contextBeforeBackspace,
                after = inputConnection.getTextBeforeCursor(DELETE_SWIPE_CONTEXT, 0)?.toString(),
            ),
            touchDownWord = backspaceSwipedWord,
        ).also {
            deleteSwipe = it
            backspaceSwipedWord = null
        }
        if (move.repeatRan) swipe.forgetTouchDownDeletion()
        val wasActive = swipe.isActive
        val change = swipe.move(move.x) ?: return null
        if (!wasActive) {
            // The slide owns delete: an autocorrection undo chip would put back a word it removed.
            dictationFeedback.withdraw()
            autoFullStop.clear()
            autocorrectCoordinator.onOtherInput()
        }
        if (change.steps > 0 || !wasActive) {
            clearSuggestionState()
            refreshFrenchAdaptiveKeyState()
            refreshAutoCapitalization()
        }
        return change
    }

    /** The touch on delete ended: what the slide deleted stays deleted. */
    private fun endDeleteSwipe() {
        val swipe = deleteSwipe ?: return
        deleteSwipe = null
        if (!swipe.isActive) return
        Timber.d("Delete swipe ended: words=%d frozen=%b", swipe.deletedWordCount, swipe.isFrozen)
        swipe.finish()
    }

    /**
     * Sends the return key to the editor: the field's action (send, go, search…), or Enter.
     */
    fun sendReturnKey() {
        autoFullStop.clear()
        dictationFeedback.withdraw()
        // Return ends the word before it, like a punctuation mark (#268, iOS #872).
        val sendEnter = {
            currentInputConnection?.let { _returnKeyStyle.value.sendTo(it) }
        }
        val inputConnection = currentInputConnection
        if (inputConnection == null) {
            swipedWord = null
            autocorrectCoordinator.onOtherInput()
            clearSuggestionState()
            sendEnter()
        } else if (takeSwipedWordBeforeCursor(inputConnection) != null) {
            // A swiped word is never corrected by the return after it either (#432).
            autocorrectCoordinator.onOtherInput()
            clearSuggestionState()
            sendEnter()
        } else {
            val ending = bilingualWordEnding()
            val result = autocorrectCoordinator.onReturn(InputConnectionAutocorrectEditor(inputConnection)) {
                clearSuggestionState()
                sendEnter()
            }
            if (result != AutocorrectSpaceResult.INDETERMINATE) bilingualWordEnded(ending)
            recordAutocorrectOutcome(
                autocorrectCoordinator.lastSpaceDiagnosis,
                autocorrectCoordinator.lastSpaceDetail,
            )
        }
        spatialAutocorrect.clear()
        refreshFrenchAdaptiveKeyState()
        refreshAutoCapitalization()
    }

    /**
     * Re-decides whether shift should be armed for the text now before the cursor (#213).
     *
     * Called synchronously after the keyboard's own edits, and from [onUpdateSelection] for
     * everything else (cursor moves, paste, suggestion picks, the host's own edits). A field
     * whose mode is NONE is never read. The context is neither logged nor stored beyond the
     * comparison with the previous read.
     */
    private fun refreshAutoCapitalization(force: Boolean = false) {
        if (autoCapMode == AutoCapMode.NONE) {
            // Withdraw a shift armed in the previous field; a manual one stays.
            if (force) publishAutoCap(shouldCapitalize = false)
            return
        }
        val context = currentInputConnection
            ?.getTextBeforeCursor(AutoCapitalization.CONTEXT_LENGTH, 0)
            ?.toString()
        if (!force && context == lastAutoCapContext) return
        lastAutoCapContext = context
        publishAutoCap(AutoCapitalization.shouldCapitalize(autoCapMode, context))
    }

    private fun publishAutoCap(shouldCapitalize: Boolean) {
        val sequence = (_autoCapSignal.value?.sequence ?: 0) + 1
        _autoCapSignal.value = AutoCapSignal(shouldCapitalize, sequence)
    }

    private fun refreshFrenchAdaptiveKeyState() {
        // Editor eligibility is established from metadata before any InputConnection context read.
        if (!isCurrentEditorSuggestionEligible) {
            _frenchAdaptiveKeyState.value = FrenchAdaptiveKey.DEFAULT
            return
        }
        val activeState = _activeKeyboardState.value
        if (!KeyboardPreferenceResolver.usesFrenchAdaptiveKey(
                activeState.language,
                activeState.layout,
            )
        ) {
            _frenchAdaptiveKeyState.value = FrenchAdaptiveKey.DEFAULT
            return
        }
        _frenchAdaptiveKeyState.value = readFrenchAdaptiveContext()
    }

    private fun handleFrenchAdaptiveKey() {
        val inputConnection = currentInputConnection ?: return
        swipedWord = null
        dictationFeedback.withdraw()
        if (!isCurrentEditorSuggestionEligible) {
            autocorrectCoordinator.onOtherInput()
            inputConnection.commitText(FrenchAdaptiveKey.DEFAULT.label, 1)
            return
        }
        val state = readFrenchAdaptiveContext()
        _frenchAdaptiveKeyState.value = state
        val applied = applyFrenchAdaptiveKey(inputConnection, state, isEditorSelectionCollapsed)
        onFrenchAdaptiveText(applied, state, state.label)
        refreshFrenchAdaptiveKeyState()
    }

    private fun onFrenchAdaptiveText(applied: Boolean, state: FrenchAdaptiveKey.State, text: String) {
        afterFrenchAdaptiveText(
            applied,
            state,
            text,
            autocorrectCoordinator,
            spatialTyped = { typed, replacesPrevious ->
                if (replacesPrevious) spatialAutocorrect.replacedLast(typed) else spatialAutocorrect.typed(typed)
            },
            refreshSuggestions = ::refreshSuggestionsFromEditor,
        )
    }

    private fun handleFrenchAdaptiveVariant(variant: String) {
        val inputConnection = currentInputConnection ?: return
        swipedWord = null
        dictationFeedback.withdraw()
        if (!isCurrentEditorSuggestionEligible) {
            autocorrectCoordinator.onOtherInput()
            return
        }
        // Context may change while the popup is open; never replace from stale display state.
        val currentState = readFrenchAdaptiveContext()
        val applied = applyFrenchAdaptiveVariant(
            inputConnection,
            currentState,
            variant,
            isEditorSelectionCollapsed,
        )
        onFrenchAdaptiveText(applied, currentState, variant)
        refreshFrenchAdaptiveKeyState()
    }

    private fun readFrenchAdaptiveContext(): FrenchAdaptiveKey.State =
        ImeServicePrivacyPolicy.readEditorContextIfEligible(
            editorEligible = isCurrentEditorSuggestionEligible,
            fallback = FrenchAdaptiveKey.DEFAULT,
        ) {
            readFrenchAdaptiveKeyState(
                currentInputConnection,
                selectionCollapsed = isEditorSelectionCollapsed,
            )
        }

    private fun runPersonalizedLearning(
        entryPoint: PersonalizedLearningEntryPoint,
        mutation: () -> Unit,
    ) {
        ImeServicePrivacyPolicy.runPersonalizedLearningIfAllowed(
            personalizedLearningAllowed = isPersonalizedLearningAllowed,
            entryPoint = entryPoint,
            mutation = mutation,
        )
    }

}
