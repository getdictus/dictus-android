package dev.pivisolutions.dictus.core.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey

/**
 * DataStore preference keys for Dictus settings.
 *
 * DataStore is Android's type-safe replacement for SharedPreferences.
 * Each key is typed (string, int, boolean, etc.) which prevents
 * type-mismatch bugs at compile time. These keys define what
 * settings are persisted across app restarts.
 *
 * Phase 4 additions: onboarding status, haptics, and sound toggles.
 */
object PreferenceKeys {
    // --- Keyboard settings (Phase 1-2) ---
    /**
     * Legacy single layout ("azerty"/"qwerty"/"qwertz"). Since #134 the layout is per keyboard
     * language ([KEYBOARD_LAYOUTS_BY_LANGUAGE]); this key is only read by the one-time migration
     * and kept as a mirror of the active language's layout, so a rollback to an older build
     * finds the shape the user is actually on.
     */
    val KEYBOARD_LAYOUT = stringPreferencesKey("keyboard_layout")
    /**
     * Keyboard layout per keyboard language (#134), as "code=layout" entries ("de=qwertz").
     * An entry is an explicit choice; a missing entry means the language follows its default
     * layout. The key's presence, even as an empty set, marks the migration from
     * [KEYBOARD_LAYOUT] as done. Read and written only through `KeyboardLayoutPreference`.
     */
    val KEYBOARD_LAYOUTS_BY_LANGUAGE = stringSetPreferencesKey("keyboard_layouts_by_language")
    /** Keyboard correction language. Deliberately independent from ASR language. */
    val KEYBOARD_LANGUAGE = stringPreferencesKey("keyboard_language")
    /**
     * The keyboard languages ☰ cycles through (#486), as language codes ("fr", "en"). Unset means
     * every language, so an install that never opened « Langues actives » keeps the full cycle.
     * Read only while [DEBUG_LAYOUT_PICKER_VISIBLE] is on, through `ActiveKeyboardLanguages`.
     */
    val KEYBOARD_ACTIVE_LANGUAGES = stringSetPreferencesKey("keyboard_active_languages")

    // --- Model settings (Phase 3) ---
    val ACTIVE_MODEL = stringPreferencesKey("active_model")
    val TRANSCRIPTION_LANGUAGE = stringPreferencesKey("transcription_language")

    // --- Onboarding (Phase 4) ---
    val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")

    /** The onboarding step to resume at, by its stable name (`OnboardingStep.storedName`, #196). */
    val ONBOARDING_STEP = stringPreferencesKey("onboarding_step")

    /**
     * True once the POST_NOTIFICATIONS prompt has been shown, granted or not (#308), so it is
     * never shown twice. Survives an onboarding reset.
     */
    val NOTIFICATION_PERMISSION_ASKED = booleanPreferencesKey("notification_permission_asked")

    // --- What's new (#442) ---
    /**
     * The last version whose release notes the user is up to date with, iOS
     * `SharedKeys.lastVersionSeen`. Read and written only through `WhatsNew`.
     */
    val LAST_VERSION_SEEN = stringPreferencesKey("last_version_seen")

    // --- Audio feedback settings (Phase 4 + Phase 5) ---
    val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
    val KEY_SOUNDS_ENABLED = booleanPreferencesKey("key_sounds_enabled")
    val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
    val SOUND_VOLUME = floatPreferencesKey("sound_volume")
    val RECORD_START_SOUND = stringPreferencesKey("record_start_sound")
    val RECORD_STOP_SOUND = stringPreferencesKey("record_stop_sound")
    val RECORD_CANCEL_SOUND = stringPreferencesKey("record_cancel_sound")

    // --- Appearance settings (Phase 4) ---
    val THEME = stringPreferencesKey("theme")

    // --- Last transcription (Phase 4) ---
    // Read by nothing since #245, which keeps Home's card in memory: only removed at app start.
    val LAST_TRANSCRIPTION = stringPreferencesKey("last_transcription")
    val LAST_TRANSCRIPTION_SAVED_AT = longPreferencesKey("last_transcription_saved_at")

    // --- Keyboard mode (Phase 5) ---
    // Read by nothing since #288, which opens the keyboard on letters always: only removed at app start.
    val KEYBOARD_MODE = stringPreferencesKey("keyboard_mode")

    // --- Suggestions (Phase 8) ---
    /** Whether the built-in suggestion bar is enabled. Users can disable if they
     *  experience performance issues or prefer typing without suggestions. */
    val SUGGESTIONS_ENABLED = booleanPreferencesKey("suggestions_enabled")

    /** Whether automatic replacement on word boundaries is enabled. Independent of the bar. */
    val AUTOCORRECT_ENABLED = booleanPreferencesKey("autocorrect_enabled")

    /**
     * One-tap Paste in the keyboard toolbar for a recent copy (#420, iOS #634). Off when unset:
     * a new visible feature ships behind a switch that is off by default (Pierre, 26/11).
     */
    val KEYBOARD_PASTE_OFFER_ENABLED = booleanPreferencesKey("keyboard_paste_offer_enabled")

    /**
     * Whether the shortcuts of the phone's personal dictionary expand while typing (#424):
     * `qqc` + Space gives « quelque chose », with autocorrect on or off. Off when unset.
     */
    val TEXT_REPLACEMENTS_ENABLED = booleanPreferencesKey("text_replacements_enabled")

    /**
     * Whether autocorrect and suggestions stay on when the host app turns its field's suggestions
     * off mid-field, after a paste or a mention (#441, iOS #1127). Off when unset.
     */
    val KEEP_AUTOCORRECT_MID_FIELD_ENABLED = booleanPreferencesKey("keep_autocorrect_mid_field_enabled")

    /**
     * Swipe typing (#432): slide from letter to letter to type a word, iOS
     * `SharedKeys.keyboardSwipeTyping` (SharedKeys.swift:86-87). On when unset, as on iOS
     * ([SwipeTypingSettings.DEFAULT_SWIPE_TYPING]), but read only while
     * [DEBUG_SWIPE_SETTING_VISIBLE] is on: read it through [SwipeTypingSettings].
     */
    val KEYBOARD_SWIPE_TYPING = booleanPreferencesKey("keyboard_swipe_typing")

    /**
     * Swipe typing's trail (#432), iOS `SharedKeys.keyboardSwipeTrail` (SharedKeys.swift:88-89).
     * On when unset; acts only while swipe typing does. Read through [SwipeTypingSettings].
     */
    val KEYBOARD_SWIPE_TRAIL = booleanPreferencesKey("keyboard_swipe_trail")

    /**
     * The number row (#135): `1 2 3 4 5 6 7 8 9 0` above the letters, iOS
     * `SharedKeys.numberRowEnabled` (SharedKeys.swift:44-51). Off when unset, as on iOS, and read
     * only while [DEBUG_NUMBER_ROW_VISIBLE] is on: read it through [NumberRowSetting].
     */
    val KEYBOARD_NUMBER_ROW = booleanPreferencesKey("keyboard_number_row")

    /**
     * Bilingual autocorrect (#433), iOS `SharedKeys.keyboardBilingualAutocorrect`: a French or English
     * keyboard also corrects and suggests in the other language. On when unset, as on iOS, but read
     * only while [DEBUG_BILINGUAL_SETTING_VISIBLE] is on. Read and written through
     * `BilingualAutocorrectSetting`.
     */
    val KEYBOARD_BILINGUAL_AUTOCORRECT = booleanPreferencesKey("keyboard_bilingual_autocorrect")

    /**
     * The bilingual check's second language, as a language code (#433, iOS
     * `SharedKeys.keyboardPartnerLanguage`, #1144). Written by the settings switch when it is turned
     * on from an English keyboard; unset means no choice. Read through `BilingualAutocorrectSetting`.
     */
    val KEYBOARD_PARTNER_LANGUAGE = stringPreferencesKey("keyboard_partner_language")

    // --- Personal dictionary (Phase 8) ---
    /** Set of words the user has typed at least twice, persisted across restarts. */
    val PERSONAL_DICTIONARY = stringSetPreferencesKey("personal_dictionary")

    // --- Custom vocabulary (#203) ---
    /** The user's vocabulary entries as one JSON array, written whole by `VocabularyStore`. */
    val VOCABULARY_ENTRIES = stringPreferencesKey("vocabulary_entries")

    /**
     * The suggestions the user dismissed with « Ignorer » (#211): folded spellings and paired ids,
     * written by `VocabularySuggestionIgnoreList`.
     */
    val VOCABULARY_SUGGESTIONS_IGNORED = stringSetPreferencesKey("vocabulary_suggestions_ignored")

    // --- Debug switches ---
    /**
     * Spatial autocorrect (#385): the space bar also reads where each letter was tapped. Read in
     * debuggable builds only, and shown in no settings screen: the keyboard bench sets it
     * (`tools/keyboard-bench/dictus_prefs.py`). Off when unset.
     */
    val DEBUG_SPATIAL_AUTOCORRECT = booleanPreferencesKey("debug_spatial_autocorrect")

    /**
     * Spatial autocorrect reads the word before, as on iOS 2.1 (#438): after a word often followed
     * by another, that word beats a closer key (« J'aime bié » → « bien », not « vie »). Acts only
     * with [DEBUG_SPATIAL_AUTOCORRECT] on. Read in debuggable builds only, shown in no settings
     * screen, set with `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     */
    val DEBUG_SPATIAL_CONTEXT = booleanPreferencesKey("debug_spatial_context")

    /**
     * Typing fixes from iOS 2.1 (#443): a key's gesture starts only with its own finger, so an
     * overlapping roll no longer types a letter twice; a held letter whose accents opened is typed
     * while the finger stays on its key; a Return tap aimed at the apostrophe after « c », « l »,
     * « qu »… types the apostrophe. Read in debuggable builds only, shown in no settings screen, set
     * with `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     */
    val DEBUG_IOS_TYPING_FIXES = booleanPreferencesKey("debug_ios_typing_fixes")

    /**
     * « Coller la transcription » from iOS 2.1 (#439): a keyboard dictation that finishes after the
     * user left the field, or with the keyboard hidden, is never typed on its own; the keyboard
     * offers it for ten minutes as a pill. Read in debuggable builds only, shown in no settings
     * screen, set with `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     */
    val DEBUG_PASTE_TRANSCRIPTION = booleanPreferencesKey("debug_paste_transcription")

    /**
     * The system spell checker on the English keyboard (#456, iOS #1113): a word the English list
     * lacks is asked of the spell checker the user picked, and kept when it holds it. Read in
     * debuggable builds only, shown in no settings screen, set with
     * `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     */
    val DEBUG_SYSTEM_SPELLCHECKER = booleanPreferencesKey("debug_system_spellchecker")

    /**
     * Bilingual autocorrect from iOS 2.1 (#433), parts 1 to 4: a French keyboard also reads the
     * English dictionary and an English keyboard the French one. Space keeps a word of that language
     * rather than correcting it (`call` is no `camp`, `Its` starting a sentence no `Ils`), and takes
     * its fix of a typo the keyboard's language cannot fix (`teh` → `the`) or, after words of that
     * language, of one both fix (`see you tomorrow jusge` → `judge`). Once the words typed lean to the
     * other language (two clearly English words in a row from a fresh window, more after a long run in
     * one language), that language corrects and suggests until the words lean back. A possessive the
     * next word shows as a contraction is written so (`its raining` → `it's raining`), and the spatial
     * decoder reads a word in the window's language, never splitting one the other language has. Read in
     * debuggable builds only, shown in no settings screen, set with
     * `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     *
     * Since part 5 an alias of [KEYBOARD_BILINGUAL_AUTOCORRECT] turned on, for the bench and earlier
     * proofs: on, the check acts whatever the settings switch says, with the same partner rule.
     */
    val DEBUG_BILINGUAL_AUTOCORRECT = booleanPreferencesKey("debug_bilingual_autocorrect")

    /**
     * Shows the « Correction bilingue » switch in Settings › Keyboard and lets
     * [KEYBOARD_BILINGUAL_AUTOCORRECT] act, on by default (#433, part 5), until Pierre has tested it on
     * his phone. Read in debuggable builds only, set with `tools/keyboard-bench/dictus_prefs.py`. Off
     * when unset: no switch, and the check off unless [DEBUG_BILINGUAL_AUTOCORRECT] is on.
     */
    val DEBUG_BILINGUAL_SETTING_VISIBLE = booleanPreferencesKey("debug_bilingual_setting_visible")

    /**
     * The suggestion bar of iOS 2.1 (#434): the word Space writes in a neutral capsule rather than
     * in bold, the undo chip a blue capsule. Display only. Read in debuggable builds only, shown in
     * no settings screen, set with `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     */
    val DEBUG_SUGGESTION_CAPSULES = booleanPreferencesKey("debug_suggestion_capsules")

    /**
     * Swipe typing from iOS 2.1 (#432): slide from a letter through the letters of a word and lift,
     * and the best reading goes in. The developer's switch, kept as an alias of
     * [KEYBOARD_SWIPE_TYPING] while [DEBUG_SWIPE_SETTING_VISIBLE] is off: it alone turns swipe typing
     * on then, as before the setting existed. Read in debuggable builds only, set with
     * `tools/keyboard-bench/dictus_prefs.py`. Off when unset. Read through [SwipeTypingSettings].
     */
    val DEBUG_SWIPE_TYPING = booleanPreferencesKey("debug_swipe_typing")

    /**
     * Swipe typing's trail (#432): the last 0.45 s of the finger's path, drawn over the keys and
     * fading on lift. The alias of [KEYBOARD_SWIPE_TRAIL] while [DEBUG_SWIPE_SETTING_VISIBLE] is
     * off; acts only while swipe typing is on. Read in debuggable builds only, set with
     * `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     */
    val DEBUG_SWIPE_TRAIL = booleanPreferencesKey("debug_swipe_trail")

    /**
     * Swipe typing's two rows in Réglages › Clavier (#432, PR 8), until Pierre has tried swipe
     * typing on his phone. On: the rows show, and [KEYBOARD_SWIPE_TYPING] and
     * [KEYBOARD_SWIPE_TRAIL] decide, on when unset as on iOS. Off: no row, and swipe typing follows
     * [DEBUG_SWIPE_TYPING] and [DEBUG_SWIPE_TRAIL] as before, off when unset. Read in debuggable
     * builds only, set with `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     */
    val DEBUG_SWIPE_SETTING_VISIBLE = booleanPreferencesKey("debug_swipe_setting_visible")

    /**
     * Shows the « Rangée de chiffres » switch in Réglages › Clavier and lets [KEYBOARD_NUMBER_ROW]
     * act (#135), until Pierre has tried the row on his phone. Read in debuggable builds only, set
     * with `tools/keyboard-bench/dictus_prefs.py`. Off when unset: no switch and no row.
     */
    val DEBUG_NUMBER_ROW_VISIBLE = booleanPreferencesKey("debug_number_row_visible")

    /**
     * What's new (#442) until Pierre has tried it on his phone: the sheet after an update and the
     * « Nouveautés » row of Réglages. Off: neither shows, and [LAST_VERSION_SEEN] is never read or
     * written, so the real first showing stays intact. Read in debuggable builds only, set with
     * `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     */
    val DEBUG_WHATS_NEW_VISIBLE = booleanPreferencesKey("debug_whats_new_visible")

    /**
     * The colors of the iOS light keyboard (#498) until Pierre has tried them on his phone: in the
     * light theme, every key white, special keys included, on a darker board (1.28:1 between a key
     * and the board, 1.09:1 off). Display only; the dark theme and the app's screens never change.
     * Read in debuggable builds only, shown in no settings screen, set with
     * `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     */
    val DEBUG_LIGHT_KEYBOARD_IOS_COLORS = booleanPreferencesKey("debug_light_keyboard_ios_colors")

    /**
     * « Langues actives » in Réglages › Clavier (#486) until Pierre has tried it on his phone. On:
     * the row shows and ☰ cycles only the languages of [KEYBOARD_ACTIVE_LANGUAGES]. Off: no row,
     * and ☰ cycles every language as before, whatever that key holds. Read in debuggable builds
     * only, set with `tools/keyboard-bench/dictus_prefs.py`. Off when unset.
     */
    val DEBUG_LAYOUT_PICKER_VISIBLE = booleanPreferencesKey("debug_layout_picker_visible")

    /**
     * Other apps' audio lowered while a dictation records (#25), as iOS `.duckOthers` does: transient
     * audio focus that allows ducking, taken when the capture starts and abandoned when it stops or is
     * cancelled. A player that pauses rather than ducks resumes then. Read in debuggable builds only,
     * shown in no settings screen, set with `tools/keyboard-bench/dictus_prefs.py`. Off when unset:
     * music keeps its volume, as before.
     */
    val DEBUG_DICTATION_AUDIO_FOCUS = booleanPreferencesKey("debug_dictation_audio_focus")

    /**
     * Phone calls during a dictation (#523), as iOS does: a start is refused while a call holds the
     * microphone, and a call arriving while recording stops the dictation as ✓ would, without the stop
     * sound. Read in debuggable builds only, shown in no settings screen, set with
     * `tools/keyboard-bench/dictus_prefs.py`. Off when unset: calls change nothing, as before.
     */
    val DEBUG_DICTATION_CALL_GUARD = booleanPreferencesKey("debug_dictation_call_guard")

    /**
     * The keyboard panel (#191), iOS `KeyboardPanelView`: a tap on ☰ opens the language list, each
     * row with one pill per layout, in the key area under the bar. Read in debuggable builds only,
     * shown in no settings screen, set with `tools/keyboard-bench/dictus_prefs.py`. Off when unset:
     * a tap on ☰ cycles the language, as before.
     */
    val DEBUG_KEYBOARD_PANEL = booleanPreferencesKey("debug_keyboard_panel")

    /**
     * Shared voice notes in the history (#429), as on iOS, until Pierre has tried it on his phone.
     * On: a transcribed note is saved in the history when the history is available (Pro and its
     * switch on), with a waveform in the list and its transcript on a tap, and « Messages vocaux »
     * keeps only the notes not yet read. Off: nothing is written to the history and both screens
     * are as before. Read in debuggable builds only, set with `tools/keyboard-bench/dictus_prefs.py`.
     * Off when unset.
     */
    val DEBUG_VOICE_NOTES_IN_HISTORY = booleanPreferencesKey("debug_voice_notes_in_history")

    // --- Dictus Pro (#3) ---
    /**
     * A purchase exists: the paid half of the Pro entitlement, iOS `SharedKeys.proActive`.
     * Written only by a `ProUnlocker`; read through `ProStatus`, never directly.
     */
    val PRO_PAID = booleanPreferencesKey("pro_paid")

    /** Debug builds only: grants Pro without a purchase (iOS #460). Read through `ProStatus`. */
    val DEBUG_PRO_ENTITLEMENT_FORCED = booleanPreferencesKey("debug_pro_entitlement_forced")

    /**
     * Per-feature Pro switches (#207), iOS `ProFeature.settingsKey`. An unwritten key reads as on.
     * Read and written only through `ProFeatureSwitches`.
     */
    val PRO_SMART_MODE_ENABLED = booleanPreferencesKey("pro_smart_mode_enabled")
    val PRO_HISTORY_ENABLED = booleanPreferencesKey("pro_history_enabled")
    val PRO_VOCABULARY_ENABLED = booleanPreferencesKey("pro_vocabulary_enabled")
    val PRO_VOICE_NOTES_ENABLED = booleanPreferencesKey("pro_voice_notes_enabled")
}
