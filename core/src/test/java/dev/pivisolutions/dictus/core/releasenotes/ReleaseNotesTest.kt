package dev.pivisolutions.dictus.core.releasenotes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Reading release notes, and the repository's ReleaseNotes folder itself (#442, iOS #974). */
class ReleaseNotesTest {

    // --- Parsing ---

    @Test
    fun `the highlights and the full list are read apart`() {
        val text = file(
            highlights = listOf("Feedback\nSend it from Settings."),
            changes = listOf("Feedback\nSend it from Settings, log attached.", "Addresses\nKept as typed."),
        )
        val notes = ReleaseNotes.parse(text)
        assertNotNull(notes)
        assertEquals("What's new in 1.6.0", notes!!.title)
        assertEquals(listOf(ReleaseNotes.Item("Feedback", "Send it from Settings.")), notes.highlights)
        assertEquals(
            listOf(
                ReleaseNotes.Item("Feedback", "Send it from Settings, log attached."),
                ReleaseNotes.Item("Addresses", "Kept as typed."),
            ),
            notes.changes,
        )
    }

    @Test
    fun `a malformed file is no notes`() {
        val change = "Addresses\nKept as typed."
        assertNull(ReleaseNotes.parse(""))
        // No highlight, or more than three.
        assertNull(ReleaseNotes.parse(file(highlights = emptyList(), changes = listOf(change))))
        assertNull(ReleaseNotes.parse(file(highlights = List(4) { change }, changes = listOf(change))))
        // No change for the store.
        assertNull(ReleaseNotes.parse(file(highlights = listOf(change), changes = emptyList())))
        // A change without its sentence, or with a third line.
        assertNull(ReleaseNotes.parse(file(highlights = listOf("Addresses"), changes = listOf(change))))
        assertNull(ReleaseNotes.parse(file(highlights = listOf(change), changes = listOf("at\n$change"))))
        // No section headings.
        assertNull(ReleaseNotes.parse("What's new in 1.6.0\n\n$change\n"))
    }

    @Test
    fun `each language reads its file and the rest read English`() {
        assertEquals("fr", ReleaseNotes.locale(forLanguage = "fr"))
        assertEquals("fr", ReleaseNotes.locale(forLanguage = "fr-CA"))
        assertEquals("fr", ReleaseNotes.locale(forLanguage = "fr_FR"))
        assertEquals("en", ReleaseNotes.locale(forLanguage = "en-GB"))
        // German and Spanish have keyboards but no app translation, so no notes of their own yet.
        assertEquals("en", ReleaseNotes.locale(forLanguage = "de"))
        assertEquals("en", ReleaseNotes.locale(forLanguage = "es-ES"))
        assertEquals("en", ReleaseNotes.locale(forLanguage = "it"))
        assertEquals("en", ReleaseNotes.locale(forLanguage = null))
    }

    @Test
    fun `a version without a folder has no notes`() {
        assertNull(ReleaseNotes.load(version = "1.0.0", language = "fr", read = ::readRepositoryFile))
    }

    // --- The repository's notes ---

    @Test
    fun `one point six reads in French`() {
        val notes = ReleaseNotes.load(version = "1.6.0", language = "fr", read = ::readRepositoryFile)
        assertNotNull(notes)
        assertEquals("Nouveautés de la 1.6.0", notes!!.title)
        assertEquals(
            listOf("Effacer en glissant", "Tous les accents", "Écrivez-nous depuis l'app"),
            notes.highlights.map { it.title },
        )
        assertEquals(19, notes.changes.size)
    }

    /**
     * Every version folder is complete and fits the places it is shown: every language with the
     * same number of highlights (at most three, the sheet) and of changes, a title naming the
     * version, iOS's 4,000-character bound on the file, and Play's 500 on the title and highlights
     * (`.github/scripts/play-release-notes.sh`).
     */
    @Test
    fun `every version has matching languages`() {
        val versions = repositoryFolder.listFiles { file -> file.isDirectory && !file.name.startsWith(".") }.orEmpty()
        assertFalse(versions.isEmpty())
        for (version in versions) {
            var counts: List<Int>? = null
            for (locale in ReleaseNotes.LOCALES) {
                val name = "${version.name}/$locale"
                val text = File(version, "$locale.txt").readText()
                val notes = ReleaseNotes.parse(text)
                assertNotNull(name, notes)
                assertTrue("$name: title names the version", notes!!.title.contains(version.name))
                assertTrue("$name: ${text.length} characters", text.length <= 4000)
                val separator = if (locale == "fr") " : " else ": "
                val playNote = notes.title + notes.highlights.joinToString("") { "\n• ${it.title}$separator${it.text}" }
                // An emoji is one character for the Play script's jq, two for String.length.
                val playLength = playNote.codePointCount(0, playNote.length)
                assertTrue("$name: Play note of $playLength characters", playLength <= 500)
                val theseCounts = listOf(notes.highlights.size, notes.changes.size)
                assertEquals("$name: counts differ from ${ReleaseNotes.LOCALES.first()}", counts ?: theseCounts, theseCounts)
                counts = counts ?: theseCounts
            }
        }
    }

    private fun file(highlights: List<String>, changes: List<String>): String =
        (listOf("What's new in 1.6.0", "## Highlights") + highlights + listOf("## All changes") + changes)
            .joinToString("\n\n") + "\n"

    private fun readRepositoryFile(path: String): String? =
        File(repositoryFolder, path).takeIf { it.isFile }?.readText()

    private companion object {
        /**
         * `ReleaseNotes/` at the root of the repository. Gradle runs the tests from the module's
         * folder, so the walk goes up until it finds it.
         */
        val repositoryFolder: File = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
            .map { File(it, "ReleaseNotes") }
            .first { it.isDirectory }
    }
}
