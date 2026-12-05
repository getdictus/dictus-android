package dev.pivisolutions.dictus.ime.spatial

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * German's capitals table (`de.capitals`, #432) on the model and table the keyboard ships, ported
 * from iOS `GermanCapitalsTests` (getdictus/dictus-ios develop 48acfa2c,
 * DictusCore/Tests/DictusCoreTests/GermanCapitalsTests.swift, #948).
 */
class GermanCapitalsTest {
    private val table = GermanCapitals.parse(
        File("src/main/assets/spatial/de.capitals").readText(),
        TypingModel.file(File("src/main/assets/spatial/de.hextm"), "de"),
    )!!

    /** iOS `testNounsTakeTheirCapitalAndOtherWordsDoNot`. */
    @Test
    fun `nouns take their capital and other words do not`() {
        for ((word, written) in listOf(
            "haus" to "Haus", "straße" to "Straße", "zeit" to "Zeit", "mädchen" to "Mädchen",
            "krankenversicherung" to "Krankenversicherung", "übung" to "Übung",
        )) {
            assertEquals(written, table.written(word, null))
            assertEquals("after a non-determiner too", written, table.written(word, "ich"))
        }
        for (word in listOf("gehen", "groß", "schön", "weiß", "und", "nicht", "ich", "sie", "über", "für")) {
            assertEquals(word, table.written(word, null))
            assertEquals("not even after an article", word, table.written(word, "das"))
        }
    }

    /** iOS `testANounThatIsAlsoAVerbNeedsADeterminer`. */
    @Test
    fun `a noun that is also a verb needs a determiner`() {
        assertEquals("Leben", table.written("leben", "das"))
        assertEquals("leben", table.written("leben", "zu"))
        assertEquals("Frage", table.written("frage", "eine"))
        assertEquals("frage", table.written("frage", "ich"))
        assertEquals("Essen", table.written("essen", "beim"))
        assertEquals("essen", table.written("essen", null))
    }

    /** iOS `testReadingsAreWrittenAfterTheTextBefore`: the word before is read from the text, lowercase. */
    @Test
    fun `readings are written after the text before`() {
        assertEquals(listOf("Haus", "Hass", "gehen"), table.written(listOf("haus", "hass", "gehen"), "Ich sehe das "))
        assertEquals(listOf("Leben"), table.written(listOf("leben"), "Das "))
        assertEquals(listOf("leben"), table.written(listOf("leben"), "Wir wollen "))
    }

    /** iOS `testAWordTheTableLacksIsLeftAsItIs`. */
    @Test
    fun `a word the table lacks is left as it is`() {
        assertNull(table.percent("gehen"))
        assertEquals("xyzzy", table.written("xyzzy", null))
        assertEquals("Haus", table.written("Haus", null))
    }

    /**
     * The keyboard opens the table only for German, and only once a German swipe has opened the
     * model: another language, or German before any swipe, opens neither.
     */
    @Test
    fun `the keyboard opens the table only after a German swipe`() {
        var models = 0
        var tables = 0
        val typing = SwipeTyping(openModel = { models++; error("no model in this test") }, openCapitals = { tables++; table })
        for (language in listOf("fr", "en", "es", "de")) {
            typing.language = { language }
            assertEquals(language, listOf("haus"), typing.written(listOf("haus"), "das "))
        }
        assertEquals(0, models)
        assertEquals(0, tables)
    }
}
