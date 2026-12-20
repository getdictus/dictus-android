package dev.pivisolutions.dictus.ime.spatial

import androidx.compose.ui.geometry.Rect
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    /**
     * Once a German touch opens the model, the table is read on the background executor: until it
     * is in, the preview (which must not wait on the main thread) goes without the capital, and it
     * is read once.
     */
    @Test
    fun `the preview does not wait for the table`() {
        val queue = ArrayDeque<Runnable>()
        var tables = 0
        val typing = SwipeTyping(
            openModel = { TypingModel.file(File("src/main/assets/spatial/de.hextm"), it) },
            background = Executor { queue.addLast(it) },
            main = Executor { it.run() },
            openCapitals = { tables++; table },
        )
        typing.language = { "de" }
        typing.allowsSwipes = { true }
        val page = SwipeKeys.letterPage("de")
        for ((letter, centre) in page.centres) typing.keys.register(letter.toString(), At(centre))
        assertNotNull(typing.begin("h", page.centres.getValue('h'), 0L))
        assertEquals("the table is being read", 1, queue.size)
        assertEquals(listOf("haus"), typing.written(listOf("haus"), "das ", wait = false))
        while (queue.isNotEmpty()) queue.removeFirst().run()
        assertEquals(listOf("Haus"), typing.written(listOf("haus"), "das ", wait = false))
        assertEquals(listOf("Haus"), typing.written(listOf("haus"), "das "))
        assertEquals(1, tables)
    }

    /**
     * A German swipe is written as German even when another language activates before it lifts:
     * the word goes in with the language that decoded it (CodeRabbit on #484).
     */
    @Test
    fun `a German swipe keeps its capital when English activates before the lift`() {
        val typing = SwipeTyping(
            openModel = { TypingModel.file(File("src/main/assets/spatial/de.hextm"), it) },
            background = Executor { it.run() },
            main = Executor { it.run() },
            openCapitals = { table },
        )
        var language = "de"
        typing.language = { language }
        typing.allowsSwipes = { true }
        typing.contextBefore = { "das " }
        val page = SwipeKeys.letterPage("de")
        for ((letter, centre) in page.centres) typing.keys.register(letter.toString(), At(centre))
        val stroke = typing.begin("h", page.centres.getValue('h'), 0L)!!
        "aus".forEachIndexed { i, letter -> stroke.add(page.centres.getValue(letter), 50L * (i + 1)) }
        language = "en"
        val end = typing.end(stroke)
        assertTrue(end is SwipeTyping.End.Word)
        val readings = (end as SwipeTyping.End.Word).readings
        assertEquals("decoded by the German decoder", "haus", readings.first())
        assertEquals("Haus", typing.written(readings, "das ").first())
    }

    private class At(centre: KeyPoint) : KeyPlacement() {
        private val rect = Rect(centre.x.toFloat() - 10, centre.y.toFloat() - 10, centre.x.toFloat() + 10, centre.y.toFloat() + 10)
        override fun bounds() = rect
    }
}
