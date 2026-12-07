package dev.pivisolutions.dictus.ime.suggestion

/**
 * The system dictionary as [SystemDictionaryWords] asks it: the spell checker the user picked
 * (Gboard's, another one, or none), read from a cache filled in the background
 * ([SystemSpellingCache]). Tests answer with a fixed table, so they do not depend on the device's
 * spell checker.
 */
fun interface SystemSpelling {
    /**
     * Whether the system dictionary holds [word] as typed: null while it has not answered, or when
     * there is no spell checker. Never waits for an answer.
     */
    fun isWord(word: String): Boolean?
}

/**
 * What an English keyboard does with a word its own list (`en_spellcheck.dict`) does not hold,
 * before the trie picks the nearest frequent word for it (#456).
 *
 * Port of iOS `AppleDictionaryWords` (dictus-ios #1102, PR #1113,
 * `DictusCore/Sources/DictusCore/TextCorrection/AppleDictionaryWords.swift:104-118`), itself after
 * Hex (github.com/anomalyco/hex, `dev` at `2f8c3b70`, MIT, Copyright (c) 2026 Christopher Langton):
 * Hex asks `UITextChecker` whether a word is a word (`AutocorrectEngine.swift:1215-1217`), gives a
 * word the dictionary knows only with a capital that capital (`properNoun`, `:1243-1248`), and never
 * rewrites its chat and tech shorthand (`AutocorrectEngine+Dictionaries.swift:27-34`).
 *
 * WHY: the list lacks words a user types right, and the trie then takes the nearest frequent word
 * with no context: `texted` → `tested`, `venmo` → `venom`. Android has no `UITextChecker`; its
 * equivalent, the system spell checker, answers by callback, so [SystemSpelling] is a cache and a
 * word it has not answered yet is left to the trie, as on develop.
 */
object SystemDictionaryWords {

    /** What the rule decides for a word. */
    sealed interface Verdict {
        /** A word: written as typed, and the trie leaves it alone. */
        data object Keep : Verdict

        /** The word with its first letter capitalised, as the system dictionary writes it (`venmo` → `Venmo`). */
        data class Spelling(val word: String) : Verdict
    }

    /**
     * Chat and engineering shorthand never rewritten, Hex's `shorthandAllowlist`, copied as is, as
     * iOS does (`AppleDictionaryWords.swift:82-89`). It holds what a spell checker misses (`ngl`).
     */
    val shorthand: Set<String> = setOf(
        "ok", "okay", "ty", "thx", "pls", "plz", "tmrw", "tbh", "idk", "imo", "imho",
        "lol", "lmao", "omg", "brb", "btw", "afaik", "fyi", "nvm", "rn", "irl", "jk",
        "np", "yw", "smh", "ikr", "ngl", "fr", "gg", "dm", "pr", "prs", "ci", "ui",
        "ux", "ios", "macos", "api", "apis", "url", "urls", "json", "sql", "ssh", "cli",
        "gpu", "cpu", "ram", "sdk", "hex", "wisp", "seer", "rune", "kit", "gonna",
        "wanna", "gotta", "kinda", "sorta", "yeah", "yep", "nope", "nah", "hey", "yo",
    )

    /**
     * The rule's verdict on [word], or null to leave it to the trie. The caller has already found
     * that the English list lacks it, and only calls on an English keyboard with the switch on.
     *
     * - Two letters or more, ASCII letters only: no apostrophe, digit or hyphen.
     * - Hex's shorthand, then a word the system dictionary holds: [Verdict.Keep].
     * - A word typed all lowercase the dictionary holds only with a capital first letter:
     *   [Verdict.Spelling] of that (`venmo` → `Venmo`). When the field adds no capitals
     *   ([hostAddsCapitals] false): [Verdict.Keep], the word is still the dictionary's.
     * - Not answered yet, or anything else: null.
     */
    fun verdict(word: String, spelling: SystemSpelling, hostAddsCapitals: Boolean): Verdict? {
        if (word.length < 2 || !word.all { it in 'a'..'z' || it in 'A'..'Z' }) return null
        val lowered = word.lowercase()
        if (lowered in shorthand || spelling.isWord(word) == true) return Verdict.Keep
        if (word != lowered) return null
        val capitalised = word.replaceFirstChar(Char::uppercaseChar)
        if (spelling.isWord(capitalised) != true) return null
        return if (hostAddsCapitals) Verdict.Spelling(capitalised) else Verdict.Keep
    }

    /** The two words [verdict] asks about [word]: itself, and its capitalised form when typed lowercase. */
    fun asked(word: String): List<String> =
        if (word == word.lowercase()) {
            listOf(word, word.replaceFirstChar(Char::uppercaseChar)).distinct()
        } else {
            listOf(word)
        }
}
