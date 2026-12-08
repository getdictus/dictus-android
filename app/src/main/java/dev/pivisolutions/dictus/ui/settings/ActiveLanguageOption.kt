package dev.pivisolutions.dictus.ui.settings

import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.ime.language.ActiveKeyboardLanguages
import dev.pivisolutions.dictus.ime.language.KeyboardLayoutPreference
import dev.pivisolutions.dictus.ime.language.SupportedLanguage

/**
 * One line of « Langues actives » (#486): a keyboard language, the layout it really types on
 * (its stored choice or its default), and whether ☰ cycles through it. [locked] marks the last
 * checked language, which cannot be unchecked.
 */
data class ActiveLanguageOption(
    val code: String,
    val name: String,
    val layout: String,
    val checked: Boolean,
    val locked: Boolean,
)

/** The « Langues actives » lines, in registry order (the order ☰ cycles in). */
fun activeLanguageOptions(preferences: Preferences): List<ActiveLanguageOption> {
    val checked = ActiveKeyboardLanguages.checked(preferences)
    return SupportedLanguage.entries.map { language ->
        val isChecked = language in checked
        ActiveLanguageOption(
            code = language.code,
            name = language.profile.displayName,
            layout = KeyboardLayoutPreference.layout(preferences, language).name,
            checked = isChecked,
            locked = isChecked && checked.size == 1,
        )
    }
}
