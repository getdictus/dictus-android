package dev.pivisolutions.dictus.core.releasenotes

/**
 * The release notes of one version in one language: `ReleaseNotes/<version>/<locale>.txt` at the
 * root of the repository (#442), ported from iOS `ReleaseNotes.swift` (dictus-ios #974).
 *
 * WHY ONE FILE FOR THE APP AND THE PLAY CONSOLE: the store's « Nouveautés » and the app's sheet
 * tell the same version, written once and approved once. The app shows at most three highlights,
 * picked by Pierre at the version bump; the store gets the full list.
 *
 * The format, blocks separated by a blank line:
 *
 *     Nouveautés de la 1.6.0
 *
 *     ## Highlights
 *
 *     Écrivez-nous depuis l'app
 *     Réglages > À propos > Envoyer un retour.
 *
 *     ## All changes
 *
 *     Écrivez-nous depuis l'app
 *     Réglages > À propos > Envoyer un retour, avec le journal technique si vous le voulez.
 *
 * The first block is the title. `## Highlights` and `## All changes` (in English in every
 * language) open their sections; every block in a section is one change: a title, then one
 * sentence.
 */
data class ReleaseNotes(
    /** « Nouveautés de la 1.6.0 ». */
    val title: String,
    /** What the app's sheet shows after the update: one to three changes. */
    val highlights: List<Item>,
    /** Every change, for the Play Console. */
    val changes: List<Item>,
) {

    /** One change. */
    data class Item(val title: String, val text: String)

    companion object {
        /** The most highlights the sheet shows (iOS #974, Pierre and Titus, 2026-11-19). */
        const val MAX_HIGHLIGHTS = 3

        /**
         * The languages a version's notes are written in: the app's own. Every other language reads
         * English, as the app does.
         */
        val LOCALES = listOf("fr", "en")

        private const val HIGHLIGHTS_HEADING = "## Highlights"
        private const val CHANGES_HEADING = "## All changes"

        /**
         * Reads the format above. Null when the text is not exactly a title, then one to three
         * highlights, then at least one change, so a broken file shows nothing rather than a
         * half-drawn sheet.
         */
        fun parse(text: String): ReleaseNotes? {
            val blocks = blocks(text)
            if (blocks.firstOrNull()?.size != 1 || blocks.getOrNull(1) != listOf(HIGHLIGHTS_HEADING)) return null
            val changesIndex = blocks.indexOf(listOf(CHANGES_HEADING))
            if (changesIndex < 0) return null
            // A block that is not "title, sentence" drops out of mapNotNull, and the counts no
            // longer match the blocks.
            val highlightBlocks = blocks.subList(2, changesIndex)
            val changeBlocks = blocks.subList(changesIndex + 1, blocks.size)
            val highlights = highlightBlocks.mapNotNull(::item)
            val changes = changeBlocks.mapNotNull(::item)
            if (highlights.size != highlightBlocks.size || highlights.size !in 1..MAX_HIGHLIGHTS) return null
            if (changes.size != changeBlocks.size || changes.isEmpty()) return null
            return ReleaseNotes(title = blocks[0][0], highlights = highlights, changes = changes)
        }

        /**
         * The notes file's language for an app language: « fr-CA » reads `fr`, anything not
         * written reads `en`.
         */
        fun locale(forLanguage: String?): String {
            val code = forLanguage?.split('-', '_')?.first()?.lowercase()
            return code?.takeIf { it in LOCALES } ?: "en"
        }

        /**
         * The notes of [version] in [language], null when that version has none. [read] returns
         * the text of a path relative to the `ReleaseNotes` folder (`1.6.0/fr.txt`), or null when
         * there is no such file.
         *
         * WHY a function rather than a folder: the app will read these files from its assets and
         * the tests from the repository, two different file APIs.
         */
        fun load(version: String, language: String?, read: (String) -> String?): ReleaseNotes? =
            read("$version/${locale(language)}.txt")?.let(::parse)

        /** The text split into blocks of trimmed, non-empty lines. */
        private fun blocks(text: String): List<List<String>> {
            val blocks = mutableListOf<List<String>>()
            var current = mutableListOf<String>()
            for (line in text.lines().map { it.trim() }) {
                if (line.isEmpty()) {
                    if (current.isNotEmpty()) blocks += current
                    current = mutableListOf()
                } else {
                    current += line
                }
            }
            if (current.isNotEmpty()) blocks += current
            return blocks
        }

        /** One change from its block: a title and a sentence, nothing else. */
        private fun item(block: List<String>): Item? =
            if (block.size == 2) Item(title = block[0], text = block[1]) else null
    }
}
