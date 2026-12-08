package dev.pivisolutions.dictus.ime.bilingual

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.preferences.TranscriptionLanguage
import dev.pivisolutions.dictus.ime.language.KeyboardLayoutPreference
import dev.pivisolutions.dictus.ime.language.SupportedLanguage

/**
 * The bilingual autocorrect setting (#433) and the partner it gives each keyboard language.
 *
 * Port of iOS `KeyboardFeatureSettings.bilingualAutocorrect` and `partnerLanguage(for:)`
 * (`DictusCore/Sources/DictusCore/KeyboardFeatureSettings.swift:52`, `:348-420`, #1144). The keyboard,
 * the suggestion engine and Settings › Keyboard all read it here, so the switch shows what the
 * keyboard does.
 */
object BilingualAutocorrectSetting {

    /** The setting's value when the user never touched it: on, as on iOS 2.1. */
    const val DEFAULT = true

    /**
     * Whether Settings › Keyboard shows the switch: in a debuggable build with
     * [PreferenceKeys.DEBUG_BILINGUAL_SETTING_VISIBLE] on, until Pierre has tested it on his phone.
     */
    fun isRowVisible(preferences: Preferences, debuggable: Boolean): Boolean =
        debuggable && preferences[PreferenceKeys.DEBUG_BILINGUAL_SETTING_VISIBLE] == true

    /**
     * Whether the check is asked for, before the partner rule: the debug alias
     * [PreferenceKeys.DEBUG_BILINGUAL_AUTOCORRECT], or the visible setting.
     */
    fun isRequested(preferences: Preferences, debuggable: Boolean): Boolean =
        (debuggable && preferences[PreferenceKeys.DEBUG_BILINGUAL_AUTOCORRECT] == true) ||
            (isRowVisible(preferences, debuggable) && isChosen(preferences))

    /** The stored setting, [DEFAULT] when unset. */
    fun isChosen(preferences: Preferences): Boolean =
        preferences[PreferenceKeys.KEYBOARD_BILINGUAL_AUTOCORRECT] ?: DEFAULT

    /**
     * The second language a [keyboard] keyboard types alongside its own, or null: the user's choice
     * when it pairs with [keyboard], otherwise the pair's other language when it is implied
     * ([isPartnerImplied]) or the user shows they type it. Null for Spanish and German, and for an
     * English keyboard with no sign of French.
     *
     * WHY an English keyboard needs a sign (iOS #1101 round 2, #1144): English typed alone with a
     * French dictionary behind it broke 7 correct words of 706 (`tbh` → `Tu`, `idk` → `Ici`).
     */
    fun partnerLanguage(preferences: Preferences, keyboard: SupportedLanguage): SupportedLanguage? {
        val partner = KeyboardLanguagePair.of(keyboard)?.secondary ?: return null
        val chosen = preferences[PreferenceKeys.KEYBOARD_PARTNER_LANGUAGE]
        return partner.takeIf { chosen == it.code || isPartnerImplied(keyboard) || showsTyping(preferences, it) }
    }

    /** A French keyboard's English applies with no sign; an English keyboard's French needs one. */
    fun isPartnerImplied(keyboard: SupportedLanguage): Boolean = keyboard == SupportedLanguage.FRENCH

    /**
     * Whether the user said elsewhere that they type [language]: a layout chosen for it, or dictation
     * set to it. iOS also reads the language spoken at onboarding, which Android does not ask (#292).
     */
    private fun showsTyping(preferences: Preferences, language: SupportedLanguage): Boolean =
        KeyboardLayoutPreference.explicitLayout(preferences, language) != null ||
            TranscriptionLanguage.resolve(preferences[PreferenceKeys.TRANSCRIPTION_LANGUAGE]) == language.code

    /** What the switch shows on a [keyboard] keyboard: the setting as the keyboard acts on it. */
    fun isEffective(preferences: Preferences, keyboard: SupportedLanguage): Boolean =
        isChosen(preferences) && partnerLanguage(preferences, keyboard) != null

    /**
     * Writes the switch turned [on] from a [keyboard] keyboard. Turned on where the partner is not
     * implied, it is the user choosing it, kept from then on (iOS `bilingualSelection`,
     * `DictusApp/Views/KeyboardSettingsView.swift:229-245`).
     */
    fun set(preferences: MutablePreferences, on: Boolean, keyboard: SupportedLanguage) {
        preferences[PreferenceKeys.KEYBOARD_BILINGUAL_AUTOCORRECT] = on
        val partner = KeyboardLanguagePair.of(keyboard)?.secondary
        if (on && partner != null && !isPartnerImplied(keyboard)) {
            preferences[PreferenceKeys.KEYBOARD_PARTNER_LANGUAGE] = partner.code
        }
    }
}
