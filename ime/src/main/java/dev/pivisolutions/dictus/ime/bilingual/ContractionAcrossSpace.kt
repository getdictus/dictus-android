package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import java.util.Locale

/**
 * A contraction typed without its apostrophe that the next word shows (#433): `its raining` is
 * `it's raining`, `its a good idea` is `it's a good idea`, `the dog wagged its tail` stays.
 *
 * Port of iOS `contextualContraction(profile:word:before:)` (dictus-ios #995, #1020,
 * `DictusCore/Sources/DictusCore/TextCorrection/ContextualContraction.swift:83-97`) and of the
 * rules that carry a `before` list: English `its` only (`DictusCore/Sources/DictusCore/Languages/
 * English.swift:82-101`). French, Spanish and German have none on iOS.
 *
 * WHY from the next word: `its` is possessive mid-sentence far more often than not, so Space keeps
 * it, but the word after it tells: no possessive is followed by an article, a pronoun, a
 * preposition, a negation or a verb in -ing. Apple's keyboard makes the same revision once that
 * word is typed.
 */
object ContractionAcrossSpace {

    private class Rule(val contraction: String, val before: Set<String>)

    private val rules: Map<SupportedLanguage, Map<String, Rule>> = mapOf(
        SupportedLanguage.ENGLISH to mapOf(
            "its" to Rule(
                "it's",
                setOf(
                    "a", "an", "the", "my", "your", "his", "her", "our", "their", "this", "that",
                    "these", "those", "some", "any", "no", "all", "every", "another",
                    "me", "you", "him", "us", "them", "what", "how", "who", "when", "where", "why",
                    "in", "on", "at", "for", "from", "to", "with", "about", "like", "up", "out", "off",
                    "into", "because", "not", "never", "so", "too", "really", "just", "also", "always",
                    "already", "actually", "definitely", "probably", "almost", "totally", "literally",
                    "basically", "quite", "kinda", "gonna", "ok", "okay",
                    "been", "going", "getting", "coming", "raining", "snowing", "happening", "working",
                    "looking", "taking", "starting",
                ),
            ),
        ),
    )

    /**
     * The contraction [word] stood for in [language], now that [next] follows it, or null when [next]
     * leaves the typed word meant. The contraction takes the case of [word]'s first letter
     * (`Its raining` → `It's`). iOS `ContextualContraction.swift:91-97`.
     */
    fun contraction(language: SupportedLanguage, word: String, next: String): String? {
        val rule = rules[language]?.get(word.lowercase(Locale.ROOT)) ?: return null
        if (next.lowercase(Locale.ROOT) !in rule.before) return null
        val first = word.firstOrNull() ?: return null
        return if (first.isUpperCase()) rule.contraction.replaceFirstChar { it.uppercaseChar() } else rule.contraction
    }
}

/**
 * The two words Space writes on this bilingual keyboard in place of [previousWord] and [word], when
 * [previousWord] was a contraction [word] now shows (`its raining` → `it's raining`), or null to leave
 * both. Either language of the pair may have the rule, whatever the window says: `its` is no French
 * word. [isLearned]: whether the user taught [previousWord] (lowercase), which is never rewritten.
 * iOS `KeyboardLanguagePair.contractionAcrossSpace` (`ContextualContraction.swift:112-122`).
 */
fun KeyboardLanguagePair.contractionAcrossSpace(
    previousWord: String,
    word: String,
    isLearned: (String) -> Boolean,
): String? {
    if (isLearned(previousWord.lowercase(Locale.ROOT))) return null
    for (language in listOf(primary, secondary)) {
        ContractionAcrossSpace.contraction(language, previousWord, word)?.let { return "$it $word" }
    }
    return null
}
