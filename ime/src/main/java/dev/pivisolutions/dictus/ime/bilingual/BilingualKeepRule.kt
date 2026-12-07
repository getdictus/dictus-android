package dev.pivisolutions.dictus.ime.bilingual

/**
 * Whether a typed word stays as typed instead of taking the active language's correction (#433).
 *
 * Port of iOS `BilingualKeepRule` (dictus-ios #1010, #1020). The active language alone turns English
 * `call` into French `camp`. The word stays when the active language does not have it, the other
 * language does, and the other language finds it at least as likely as the active language finds
 * its own correction, both in nats below their top word:
 *
 * | Typed | Active | Its correction | Result |
 * |---|---|---|---|
 * | `call` | French | `camp` | stays: `call` is common English |
 * | `the` | French | `thé` | stays: `the` is English's top word |
 * | `telephone` | French | `téléphone` | corrected: English `telephone` is rarer than French `téléphone` |
 */
object BilingualKeepRule {

    /**
     * [margin]: how many nats more likely the other language must find the typed word than the
     * active language finds its correction ([BilingualCheck.ACCENT_MARGIN] when the correction only
     * puts accents back).
     */
    fun keepsTyped(
        word: String,
        over: String,
        active: LanguageEvidenceSource,
        other: LanguageEvidenceSource,
        margin: Double = 0.0,
    ): Boolean {
        val typed = lastSegment(word)
        if (active.logFrequency(typed) != null) return false
        val typedInOther = other.logFrequency(typed) ?: return false
        val correctedInActive = active.logFrequency(lastSegment(over)) ?: return false
        return typedInOther >= correctedInActive + margin
    }
}
