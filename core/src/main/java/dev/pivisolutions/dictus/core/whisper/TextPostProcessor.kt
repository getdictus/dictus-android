package dev.pivisolutions.dictus.core.whisper

/**
 * Post-processes transcribed text before insertion into the text field.
 *
 * Matches iOS behavior from DictationCoordinator.swift lines 368-372, with newline and
 * spoken-punctuation awareness (#569):
 * - Blank input returns ""
 * - Trim leading/trailing horizontal whitespace while preserving intentional line breaks
 * - If text ends with a line break, keep it as is so the cursor lands on the new line
 * - If text ends with punctuation (. ! ? … , ; :), append just a space
 * - Otherwise, append ". " (period + space)
 * This prevents chained dictations from sticking together.
 */
object TextPostProcessor {

    private val TRAILING_PUNCTUATION = setOf('.', '!', '?', '…', ',', ';', ':')

    fun process(rawText: String): String {
        if (rawText.isBlank()) return ""

        val trimmed = rawText.trim(::isHorizontalSpace)
        if (trimmed.isEmpty()) return ""

        val lastChar = trimmed.last()
        return when {
            lastChar == '\n' -> trimmed
            lastChar in TRAILING_PUNCTUATION || trimmed.endsWith("...") -> "$trimmed "
            else -> "$trimmed. "
        }
    }

    private fun isHorizontalSpace(c: Char): Boolean =
        c == ' ' || c == '\t' || c == '\r' || c == '\u00A0' || c == '\u202F'
}
