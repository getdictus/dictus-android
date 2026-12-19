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
    private val CLOSING_DELIMITERS = setOf('"', '\'', '”', '’', '»', ')', ']', '}')

    fun process(rawText: String): String {
        if (rawText.isBlank()) return ""

        val trimmed = rawText.trim(::isHorizontalSpace).let { text ->
            if ('\n' in text) {
                text.split('\n').joinToString("\n") { it.trimEnd(::isHorizontalSpace) }
            } else {
                text
            }
        }
        if (trimmed.isEmpty()) return ""

        return when {
            trimmed.last() == '\n' -> trimmed
            endsWithPunctuation(trimmed) -> "$trimmed "
            else -> "$trimmed. "
        }
    }

    private fun endsWithPunctuation(text: String): Boolean {
        var i = text.length - 1
        while (i >= 0 && (text[i] in CLOSING_DELIMITERS || isHorizontalSpace(text[i]))) {
            i--
        }
        return i >= 0 && text[i] in TRAILING_PUNCTUATION
    }

    private fun isHorizontalSpace(c: Char): Boolean =
        c == ' ' || c == '\t' || c == '\r' || c == '\u00A0' || c == '\u202F'
}
