package dev.pivisolutions.dictus.ime.suggestion

/**
 * English `so i think im late` → `so I think I'm late`, as Apple's keyboard writes it (#437).
 *
 * Port of iOS `EnglishCapitalI` (dictus-ios #1112, `DictusCore/Sources/DictusCore/TextCorrection/
 * EnglishCapitalI.swift`), itself after Hex (github.com/anomalyco/hex, `dev` at `2f8c3b70`, MIT,
 * Copyright (c) 2026 Christopher Langton): `i` → `I`, `im` → `I'm`, `ive` → `I've` from its table
 * of sure fixes (`AutocorrectEngine+Dictionaries.swift:37-40`), and `pronounCapital` for `i'm`,
 * `i'll`, `i've`, `i'd` typed with their apostrophe, straight or curly (`:207-218`).
 *
 * WHY on the word the space bar writes, whichever rule chose it: the typed `i` is a known word the
 * engine keeps, and the trie's `i'm` for `im` comes back in the typed case. Only the pronoun's
 * five spellings change, and only their first letter: `ill`, `id` and `well` are English words,
 * and whether one is a contraction is [EnglishContextChoice]'s call.
 */
object EnglishCapitalI {

    /** The pronoun and its contractions, lowercase, with a straight apostrophe. */
    private val pronounForms = setOf("i", "i'm", "i'll", "i've", "i'd")

    /**
     * The contractions of the pronoun typed without their apostrophe, which develop's iOS
     * overrides write (`im` → `i'm`, iOS `English.swift`) and Hex fixes for sure. The engine
     * reads them from [dev.pivisolutions.dictus.ime.language.LanguageProfile.overrides] since #509;
     * the rule keeps its own copy of the two it needs for a caller that passes no decision.
     */
    private val missingApostrophe = mapOf("im" to "i'm", "ive" to "i've")

    /**
     * [word] with the capital it takes, or null when it is not the pronoun or already starts with
     * a capital. The apostrophe typed is kept: `i’m` → `I’m`.
     */
    fun capitalized(word: String): String? {
        if (word.firstOrNull() != 'i') return null
        if (word.replace('’', '\'') !in pronounForms) return null
        return "I" + word.substring(1)
    }

    /**
     * What the space bar writes for [typed] once the pronoun takes its capital, or null to leave
     * the engine's decision. [decided] is the engine's correction in the case it writes it, null
     * when it keeps the word; [offersOnly] when it keeps the word and only offers corrections in
     * the bar, which the space bar never writes. [hostAddsCapitals] false (a field without a cap
     * flag) adds no capital the user did not type, as Hex's `withoutAddedCapitals`
     * (`AutocorrectEngine.swift:268-274`): `i` stays `i`.
     */
    fun written(typed: String, decided: String?, offersOnly: Boolean, hostAddsCapitals: Boolean): String? {
        if (!hostAddsCapitals) return null
        val word = decided ?: if (offersOnly) return null else missingApostrophe[typed] ?: typed
        return capitalized(word)
    }
}
