package dev.pivisolutions.dictus.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.pivisolutions.dictus.BuildConfig
import dev.pivisolutions.dictus.core.preferences.NumberRowSetting
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.preferences.SwipeTypingSettings
import dev.pivisolutions.dictus.core.premium.ProStatus
import dev.pivisolutions.dictus.core.preferences.TranscriptionLanguage
import dev.pivisolutions.dictus.ime.bilingual.BilingualAutocorrectSetting
import dev.pivisolutions.dictus.ime.bilingual.KeyboardLanguagePair
import dev.pivisolutions.dictus.ime.input.AutocorrectRuntimePolicy
import dev.pivisolutions.dictus.ime.language.ActiveKeyboardLanguages
import dev.pivisolutions.dictus.ime.language.KeyboardLayoutPreference
import dev.pivisolutions.dictus.ime.language.KeyboardPreferenceResolver
import dev.pivisolutions.dictus.ime.suggestion.PersonalDictionary
import dev.pivisolutions.dictus.model.ModelCatalog
import dev.pivisolutions.dictus.model.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Settings screen.
 *
 * Reads all user preferences from DataStore and exposes them as StateFlows
 * that the Composable collects. Write operations go back to DataStore via
 * viewModelScope coroutines.
 *
 * WHY @HiltViewModel: Hilt manages the ViewModel lifecycle and injects DataStore
 * and ModelManager. This avoids passing DataStore down through the Composable tree
 * and matches the Compose-with-Hilt recommended pattern.
 *
 * WHY SharingStarted.Eagerly: The 5-second grace period keeps the
 * upstream DataStore flow active while the screen is briefly backgrounded (e.g.,
 * during a system dialog), preventing an unnecessary re-read from disk.
 *
 * @param dataStore Application-scoped DataStore for persistent preferences.
 * @param modelManager ModelManager to query which models are currently on disk.
 * @param proStatus The Pro entitlement, for the Debug override switch (#3).
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val modelManager: ModelManager,
    private val proStatus: ProStatus,
) : ViewModel() {

    /** Currently selected transcription language, one of [TranscriptionLanguage.SUPPORTED]. */
    val language: StateFlow<String> = dataStore.data
        .map { TranscriptionLanguage.resolve(it[PreferenceKeys.TRANSCRIPTION_LANGUAGE]) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, TranscriptionLanguage.FOLLOW)

    /** Keyboard correction language, independent from transcription language. */
    val keyboardLanguage: StateFlow<String> = dataStore.data
        .map { KeyboardPreferenceResolver.language(it[PreferenceKeys.KEYBOARD_LANGUAGE]).code }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "fr")

    /**
     * Whether Réglages › Clavier shows « Langues actives » (#486): only while the debug switch
     * `debug_layout_picker_visible` is on, in a debug build ([ActiveKeyboardLanguages.pickerVisible]).
     */
    val activeLanguagesVisible: StateFlow<Boolean> = dataStore.data
        .map { ActiveKeyboardLanguages.pickerVisible(it, BuildConfig.DEBUG) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** The « Langues actives » list: every keyboard language, with the layout it types on. */
    val activeLanguageOptions: StateFlow<List<ActiveLanguageOption>> = dataStore.data
        .map { activeLanguageOptions(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Key of the currently active Whisper model. */
    val activeModel: StateFlow<String> = dataStore.data
        .map { it[PreferenceKeys.ACTIVE_MODEL] ?: ModelCatalog.DEFAULT_KEY }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ModelCatalog.DEFAULT_KEY)

    /** Whether the built-in suggestion bar is enabled on the keyboard. */
    val suggestionsEnabled: StateFlow<Boolean> = dataStore.data
        .map { it[PreferenceKeys.SUGGESTIONS_ENABLED] ?: true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Automatic correction intent, independent from suggestion-bar visibility and ASR. */
    val autocorrectEnabled: StateFlow<Boolean> = dataStore.data
        .map { preferences ->
            val profile = KeyboardPreferenceResolver
                .language(preferences[PreferenceKeys.KEYBOARD_LANGUAGE]).profile
            AutocorrectRuntimePolicy.isEnabled(
                preferences[PreferenceKeys.AUTOCORRECT_ENABLED],
                profile,
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Whether the keyboard toolbar offers a one-tap Paste for a recent copy (#420). Off by default. */
    val pasteOfferEnabled: StateFlow<Boolean> = dataStore.data
        .map { it[PreferenceKeys.KEYBOARD_PASTE_OFFER_ENABLED] == true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * Whether Réglages › Clavier shows swipe typing's two rows (#432): only while the debug switch
     * `debug_swipe_setting_visible` is on, in a debug build ([SwipeTypingSettings.settingVisible]).
     */
    val swipeSettingVisible: StateFlow<Boolean> = dataStore.data
        .map { SwipeTypingSettings.settingVisible(it, BuildConfig.DEBUG) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * Whether Réglages › Clavier shows « Rangée de chiffres » (#135): only while the debug switch
     * `debug_number_row_visible` is on, in a debug build ([NumberRowSetting.settingVisible]).
     */
    val numberRowSettingVisible: StateFlow<Boolean> = dataStore.data
        .map { NumberRowSetting.settingVisible(it, BuildConfig.DEBUG) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** « Rangée de chiffres » as stored: off when unset, as on iOS. */
    val numberRowEnabled: StateFlow<Boolean> = dataStore.data
        .map { NumberRowSetting.stored(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, NumberRowSetting.DEFAULT)

    /** « Saisie par glissement » as stored: on when unset, as on iOS. */
    val swipeTypingEnabled: StateFlow<Boolean> = dataStore.data
        .map { SwipeTypingSettings.swipeTypingSetting(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SwipeTypingSettings.DEFAULT_SWIPE_TYPING)

    /** « Afficher la trace » as stored: on when unset, as on iOS. */
    val swipeTrailEnabled: StateFlow<Boolean> = dataStore.data
        .map { SwipeTypingSettings.swipeTrailSetting(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SwipeTypingSettings.DEFAULT_SWIPE_TRAIL)

    /** Whether the personal dictionary shortcuts expand while typing (#424). Off by default. */
    val textReplacementsEnabled: StateFlow<Boolean> = dataStore.data
        .map { it[PreferenceKeys.TEXT_REPLACEMENTS_ENABLED] ?: false }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Whether autocorrect survives a host turning it off mid-field (#441). Off by default. */
    val keepAutocorrectMidFieldEnabled: StateFlow<Boolean> = dataStore.data
        .map { it[PreferenceKeys.KEEP_AUTOCORRECT_MID_FIELD_ENABLED] == true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * The « Correction bilingue » switch (#433), null while hidden: shown in debug builds behind
     * `debug_bilingual_setting_visible` until Pierre has tested it on his phone.
     */
    val bilingualRow: StateFlow<BilingualRowState?> = dataStore.data
        .map { preferences ->
            if (!BilingualAutocorrectSetting.isRowVisible(preferences, BuildConfig.DEBUG)) return@map null
            val keyboard = KeyboardPreferenceResolver.language(preferences[PreferenceKeys.KEYBOARD_LANGUAGE])
            BilingualRowState(
                offered = KeyboardLanguagePair.of(keyboard) != null,
                checked = BilingualAutocorrectSetting.isEffective(preferences, keyboard),
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Whether haptic feedback is enabled on dictation actions. */
    val hapticsEnabled: StateFlow<Boolean> = dataStore.data
        .map { it[PreferenceKeys.HAPTICS_ENABLED] ?: true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Silence auto-stop (#485): a dictation stops by itself after about 2 s of silence. Off by default. */
    val silenceAutoStopEnabled: StateFlow<Boolean> = dataStore.data
        .map { it[PreferenceKeys.SILENCE_AUTO_STOP] ?: false }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Whether platform keyboard sound effects are enabled for IME key presses. */
    val keySoundsEnabled: StateFlow<Boolean> = dataStore.data
        .map { it[PreferenceKeys.KEY_SOUNDS_ENABLED] ?: true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Number of words the keyboard has learned, shown in the reset confirmation. */
    val learnedWordCount: StateFlow<Int> = dataStore.data
        .map { it[PreferenceKeys.PERSONAL_DICTIONARY]?.size ?: 0 }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** Whether the audio dictation start/stop sound is enabled. */
    val soundEnabled: StateFlow<Boolean> = dataStore.data
        .map { it[PreferenceKeys.SOUND_ENABLED] ?: false }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * List of model keys currently downloaded on disk.
     *
     * Refreshed on each subscription by scanning the models directory via IO dispatcher.
     * In a future iteration this could be driven by a FileObserver for live updates.
     */
    val downloadedModels: StateFlow<List<String>> = flow {
        emit(modelManager.getDownloadedModels())
    }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Persist the selected transcription language to DataStore. */
    fun setLanguage(lang: String) {
        viewModelScope.launch {
            dataStore.edit { it[PreferenceKeys.TRANSCRIPTION_LANGUAGE] = lang }
        }
    }

    /**
     * Persist keyboard language without changing ASR language. The layout follows the
     * language's own one (#134), as when the bar cycles it.
     */
    fun setKeyboardLanguage(languageCode: String) {
        val resolved = KeyboardPreferenceResolver.language(languageCode)
        viewModelScope.launch {
            dataStore.edit { KeyboardLayoutPreference.activate(it, resolved) }
        }
    }

    /**
     * Checks or unchecks a keyboard language in « Langues actives » (#486). The last checked one
     * stays checked; unchecking the active language moves the keyboard to the first checked one.
     */
    fun setKeyboardLanguageActive(languageCode: String, active: Boolean) {
        val language = KeyboardPreferenceResolver.language(languageCode)
        viewModelScope.launch {
            dataStore.edit { ActiveKeyboardLanguages.setChecked(it, language, active) }
        }
    }

    /** Persist the selected active model key to DataStore. */
    fun setActiveModel(key: String) {
        viewModelScope.launch {
            dataStore.edit { it[PreferenceKeys.ACTIVE_MODEL] = key }
        }
    }

    /** Toggle suggestion bar on/off and persist the new value. */
    fun toggleSuggestions() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.SUGGESTIONS_ENABLED] = !(prefs[PreferenceKeys.SUGGESTIONS_ENABLED] ?: true)
            }
        }
    }

    /** Debug builds only: whether Pro is granted without a purchase (iOS #460). */
    val debugProEntitlementForced: StateFlow<Boolean> = proStatus.debugProEntitlementForced
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Flip the Debug override. A no-op in a release build. */
    fun toggleDebugProEntitlementForced() {
        viewModelScope.launch { proStatus.toggleDebugProEntitlementForced() }
    }

    /** Forget every word the keyboard learned; autocorrect applies to them again. */
    fun resetLearnedWords() {
        viewModelScope.launch { PersonalDictionary.clear(dataStore) }
    }

    /** Toggle automatic correction without changing suggestion-bar visibility. */
    fun toggleAutocorrect() {
        viewModelScope.launch {
            dataStore.edit { preferences ->
                val profile = KeyboardPreferenceResolver
                    .language(preferences[PreferenceKeys.KEYBOARD_LANGUAGE]).profile
                val current = AutocorrectRuntimePolicy.isEnabled(
                    preferences[PreferenceKeys.AUTOCORRECT_ENABLED],
                    profile,
                )
                preferences[PreferenceKeys.AUTOCORRECT_ENABLED] = !current
            }
        }
    }

    /** Toggle the toolbar's Paste offer and persist the new value. */
    fun togglePasteOffer() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.KEYBOARD_PASTE_OFFER_ENABLED] =
                    prefs[PreferenceKeys.KEYBOARD_PASTE_OFFER_ENABLED] != true
            }
        }
    }

    /** Toggle keeping autocorrect when a host turns it off mid-field, and persist the new value. */
    fun toggleKeepAutocorrectMidField() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.KEEP_AUTOCORRECT_MID_FIELD_ENABLED] =
                    prefs[PreferenceKeys.KEEP_AUTOCORRECT_MID_FIELD_ENABLED] != true
            }
        }
    }

    /** Flips the bilingual switch as it shows on the current keyboard language (#433). */
    fun toggleBilingualAutocorrect() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                val keyboard = KeyboardPreferenceResolver.language(prefs[PreferenceKeys.KEYBOARD_LANGUAGE])
                if (KeyboardLanguagePair.of(keyboard) == null) return@edit
                BilingualAutocorrectSetting.set(prefs, !BilingualAutocorrectSetting.isEffective(prefs, keyboard), keyboard)
            }
        }
    }

    /** Toggle the personal dictionary shortcuts on/off and persist the new value. */
    fun toggleTextReplacements() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.TEXT_REPLACEMENTS_ENABLED] = !(prefs[PreferenceKeys.TEXT_REPLACEMENTS_ENABLED] ?: false)
            }
        }
    }

    /** Flip « Rangée de chiffres » and persist it (an unset value reads as off). */
    fun toggleNumberRow() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.KEYBOARD_NUMBER_ROW] = !NumberRowSetting.stored(prefs)
            }
        }
    }

    /** Flip « Saisie par glissement » and persist it (an unset value reads as on). */
    fun toggleSwipeTyping() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.KEYBOARD_SWIPE_TYPING] = !SwipeTypingSettings.swipeTypingSetting(prefs)
            }
        }
    }

    /** Flip « Afficher la trace » and persist it (an unset value reads as on). */
    fun toggleSwipeTrail() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.KEYBOARD_SWIPE_TRAIL] = !SwipeTypingSettings.swipeTrailSetting(prefs)
            }
        }
    }

    /** Toggle haptic feedback on/off and persist the new value. */
    fun toggleSilenceAutoStop() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.SILENCE_AUTO_STOP] = !(prefs[PreferenceKeys.SILENCE_AUTO_STOP] ?: false)
            }
        }
    }

    fun toggleHaptics() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.HAPTICS_ENABLED] = !(prefs[PreferenceKeys.HAPTICS_ENABLED] ?: true)
            }
        }
    }

    /** Toggle keyboard key sounds independently from recording lifecycle sounds. */
    fun toggleKeySounds() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.KEY_SOUNDS_ENABLED] =
                    !(prefs[PreferenceKeys.KEY_SOUNDS_ENABLED] ?: true)
            }
        }
    }

    /** Toggle dictation sound on/off and persist the new value. */
    fun toggleSound() {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                prefs[PreferenceKeys.SOUND_ENABLED] = !(prefs[PreferenceKeys.SOUND_ENABLED] ?: false)
            }
        }
    }

    /** Sound volume (0.05 to 1.0). */
    val soundVolume: StateFlow<Float> = dataStore.data
        .map { it[PreferenceKeys.SOUND_VOLUME] ?: 0.5f }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0.5f)

    /** Persist the sound volume to DataStore. */
    fun setSoundVolume(volume: Float) {
        viewModelScope.launch {
            dataStore.edit { it[PreferenceKeys.SOUND_VOLUME] = volume.coerceIn(0.05f, 1.0f) }
        }
    }

    /** Name of the WAV file used for recording start sound. */
    val recordStartSound: StateFlow<String> = dataStore.data
        .map { it[PreferenceKeys.RECORD_START_SOUND] ?: "electronic_01f" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "electronic_01f")

    /** Name of the WAV file used for recording stop sound. */
    val recordStopSound: StateFlow<String> = dataStore.data
        .map { it[PreferenceKeys.RECORD_STOP_SOUND] ?: "electronic_02b" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "electronic_02b")

    /** Name of the WAV file used for recording cancel sound. */
    val recordCancelSound: StateFlow<String> = dataStore.data
        .map { it[PreferenceKeys.RECORD_CANCEL_SOUND] ?: "electronic_03c" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "electronic_03c")

    /** Persist a sound preference by type ("start", "stop", or "cancel"). */
    fun setSoundForType(soundType: String, soundName: String) {
        viewModelScope.launch {
            dataStore.edit { prefs ->
                when (soundType) {
                    "start" -> prefs[PreferenceKeys.RECORD_START_SOUND] = soundName
                    "stop" -> prefs[PreferenceKeys.RECORD_STOP_SOUND] = soundName
                    "cancel" -> prefs[PreferenceKeys.RECORD_CANCEL_SOUND] = soundName
                }
            }
        }
    }

    /** Currently selected theme key ("dark"). Phase 6 adds "system" for Material You. */
    val theme: StateFlow<String> = dataStore.data
        .map { it[PreferenceKeys.THEME] ?: "dark" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "dark")

    /** Persist the selected theme key to DataStore. */
    fun setTheme(themeKey: String) {
        viewModelScope.launch {
            dataStore.edit { it[PreferenceKeys.THEME] = themeKey }
        }
    }

    /**
     * Currently active UI language override ("system", "fr", or "en").
     *
     * Reads from AppCompatDelegate.getApplicationLocales() which is the source of truth
     * persisted by AndroidX (not DataStore). MutableStateFlow so it updates immediately
     * after setUiLanguage() is called — before the Activity recreates on older APIs.
     *
     * WHY not DataStore: AppCompatDelegate already persists locale automatically on API 24+
     * via AppLocalesMetadataHolderService. Using DataStore would duplicate state.
     * WHY MutableStateFlow not stateIn: There is no ongoing flow to read from
     * AppCompatDelegate — it's a static getter. We read once and update imperatively.
     */
    val uiLanguage: StateFlow<String> = MutableStateFlow(getCurrentUiLanguage())

    /**
     * Set the UI language override. Calls AppCompatDelegate.setApplicationLocales()
     * which triggers Activity recreation and updates all string resources automatically.
     *
     * MUST be called on the main thread. Since this is called from an onClick lambda
     * in the UI layer, no Dispatchers.Main wrapping is needed.
     *
     * @param languageTag "system" to follow device locale, "fr" for French, "en" for English.
     */
    fun setUiLanguage(languageTag: String) {
        val locales = if (languageTag == "system") {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(languageTag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
        // Activity will recreate (on API 32 and below) or recompose (on API 33+),
        // so the MutableStateFlow update below keeps the UI in sync during the transition.
        (uiLanguage as MutableStateFlow).value = languageTag
    }

    /** Returns the current UI language tag by reading AppCompatDelegate. */
    private fun getCurrentUiLanguage(): String {
        val locales = AppCompatDelegate.getApplicationLocales()
        return locales.toLanguageTags().ifEmpty { "system" }
    }
}

/**
 * What the « Correction bilingue » row shows (#433).
 *
 * @property offered whether the keyboard language has a pair: French or English. Spanish and German
 *   show the switch off and disabled, as on iOS.
 * @property checked the setting as the keyboard acts on it (`BilingualAutocorrectSetting.isEffective`).
 */
data class BilingualRowState(val offered: Boolean, val checked: Boolean)
