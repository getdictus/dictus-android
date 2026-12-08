package dev.pivisolutions.dictus.core.preferences

import androidx.datastore.preferences.core.Preferences

/**
 * Swipe typing's two settings as the keyboard and Réglages read them (#432), after iOS
 * `KeyboardFeatureSettings` (getdictus/dictus-ios develop 36049b92,
 * DictusCore/Sources/DictusCore/KeyboardFeatureSettings.swift:58-60, :134-141, :248): swipe typing
 * and its trail, both on when unset, the trail acting only while swipe typing does.
 *
 * WHY behind [PreferenceKeys.DEBUG_SWIPE_SETTING_VISIBLE]: the iOS default (on) waits for Pierre to
 * try swipe typing on his phone. Until that switch is on, the rows stay hidden and swipe typing
 * follows the developer's switches ([PreferenceKeys.DEBUG_SWIPE_TYPING],
 * [PreferenceKeys.DEBUG_SWIPE_TRAIL]) exactly as before, off when unset: the keyboard is the one
 * it was. Release builds read neither.
 */
object SwipeTypingSettings {
    /** iOS `KeyboardFeatureSettings.Defaults.swipeTyping`: on since 2.1. */
    const val DEFAULT_SWIPE_TYPING = true

    /** iOS `KeyboardFeatureSettings.Defaults.swipeTrail`: on, shown only while swipe typing is on. */
    const val DEFAULT_SWIPE_TRAIL = true

    /** Whether Réglages › Clavier shows the two rows, and they decide. Debuggable builds only. */
    fun settingVisible(prefs: Preferences, debuggable: Boolean): Boolean =
        debuggable && prefs[PreferenceKeys.DEBUG_SWIPE_SETTING_VISIBLE] == true

    /** The « Saisie par glissement » switch as stored: on when unset. */
    fun swipeTypingSetting(prefs: Preferences): Boolean =
        prefs[PreferenceKeys.KEYBOARD_SWIPE_TYPING] ?: DEFAULT_SWIPE_TYPING

    /** The « Afficher la trace » switch as stored: on when unset. */
    fun swipeTrailSetting(prefs: Preferences): Boolean =
        prefs[PreferenceKeys.KEYBOARD_SWIPE_TRAIL] ?: DEFAULT_SWIPE_TRAIL

    /** Whether the keyboard swipes (iOS `isSwipeTypingEffective`). */
    fun swipeTyping(prefs: Preferences, debuggable: Boolean): Boolean =
        if (settingVisible(prefs, debuggable)) {
            swipeTypingSetting(prefs)
        } else {
            debuggable && prefs[PreferenceKeys.DEBUG_SWIPE_TYPING] == true
        }

    /**
     * The trail's switch as the keyboard reads it; the keyboard draws the trail only while
     * [swipeTyping] is on too (`DictusImeService`'s `LocalSwipeTrail`).
     */
    fun swipeTrail(prefs: Preferences, debuggable: Boolean): Boolean =
        if (settingVisible(prefs, debuggable)) {
            swipeTrailSetting(prefs)
        } else {
            debuggable && prefs[PreferenceKeys.DEBUG_SWIPE_TRAIL] == true
        }
}
