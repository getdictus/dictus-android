package dev.pivisolutions.dictus.debug

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread

/**
 * The debug log file (#295), after iOS `PolishEventStore` and the 7-day retention of `PolishMetricsRing`.
 * Robolectric only for `org.json`, which the plain JVM android.jar stubs out.
 */
@RunWith(RobolectricTestRunner::class)
class TranscriptionDebugStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private var nowMs = 1_793_000_000_000L
    private val file by lazy { File(folder.root, TranscriptionDebugStore.FILE_NAME) }
    private val exports by lazy { folder.newFolder("cache") }
    private fun store() = TranscriptionDebugStore(file, exports, now = { nowMs })

    /** What a dictation does, in [TranscriptionDebugRecorder]'s order. */
    private fun TranscriptionDebugStore.record(entry: TranscriptionDebugEntry) {
        append(entry)
        purgeExpired()
    }

    @Test
    fun `an appended entry reads back whole, one JSON line each`() {
        val store = store()
        val first = entry("A", ageMs = 2_000)
        val second = entry("B", ageMs = 1_000)
        store.append(first)
        store.append(second)

        assertEquals(listOf(first, second), store.readAll())
        assertEquals(2, file.readLines().size)
    }

    @Test
    fun `entries older than 7 days are purged from the file at the first dictation`() {
        store().apply {
            append(entry("old", ageMs = TranscriptionDebugStore.RETENTION_MS + 1_000))
            append(entry("recent", ageMs = TranscriptionDebugStore.RETENTION_MS - 10_000))
        }

        // A new process: its first dictation purges what aged out.
        nowMs += 2_000
        store().record(entry("new", ageMs = 0))

        assertFalse(file.readText().contains("\"old\""))
        assertEquals(listOf("recent", "new"), store().readAll().map { it.id })
    }

    /** #597: the process behind the keyboard can live for days, so its later dictations purge too. */
    @Test
    fun `entries that expire while the process runs are purged at its next dictation`() {
        val store = store()
        store.record(entry("old", ageMs = 0))
        nowMs += TranscriptionDebugStore.RETENTION_MS - 60_000
        store.record(entry("recent", ageMs = 0))
        assertEquals(listOf("old", "recent"), idsInFile())

        nowMs += 120_000
        store.record(entry("new", ageMs = 0))

        assertEquals(listOf("recent", "new"), idsInFile())
    }

    @Test
    fun `a process start purges without any dictation`() {
        store().apply {
            append(entry("old", ageMs = TranscriptionDebugStore.RETENTION_MS - 1_000))
            append(entry("recent", ageMs = 0))
        }

        nowMs += 5_000
        store().purgeExpired()

        assertEquals(listOf("recent"), idsInFile())
    }

    @Test
    fun `nothing past retention leaves the file unwritten, and an append only adds to it`() {
        val store = store()
        store.append(entry("A", ageMs = 0))
        store.append(entry("B", ageMs = 0))
        val before = file.readText()
        val inode = Files.getAttribute(file.toPath(), "unix:ino")
        file.setLastModified(1_000_000L)

        store.purgeExpired()
        store.readAll()
        assertEquals("no write at all", 1_000_000L, file.lastModified())

        store.record(entry("C", ageMs = 0))
        assertTrue(file.readText().startsWith(before))
        assertEquals("same file, not a replacement", inode, Files.getAttribute(file.toPath(), "unix:ino"))
        assertEquals(listOf("A", "B", "C"), idsInFile())
    }

    /**
     * What a kill in the middle of a purge can leave: a second name on the old file shows whether the
     * purge emptied it in place (recent entries at risk) or swapped a finished file in.
     */
    @Test
    fun `a purge swaps the file in one step and leaves no copy`() {
        val store = store()
        store.append(entry("old", ageMs = TranscriptionDebugStore.RETENTION_MS - 1_000))
        store.append(entry("recent", ageMs = 0))
        val before = file.readText()
        val oldFile = File(folder.root, "old-file").toPath()
        Files.createLink(oldFile, file.toPath())

        nowMs += 5_000
        store.purgeExpired()

        assertEquals("the old file was never touched", before, oldFile.toFile().readText())
        assertEquals(listOf("recent"), idsInFile())
        assertEquals(setOf("cache", "old-file", file.name), folder.root.list()!!.toSet())
    }

    @Test
    fun `the copy left by a process killed during a purge goes at the next start`() {
        store().append(entry("recent", ageMs = 0))
        val copy = File(folder.root, file.name + ".tmp").apply { writeText("{\"raw\":\"cut sh") }

        store().purgeExpired()

        assertFalse(copy.exists())
        assertEquals(listOf("recent"), idsInFile())
    }

    @Test
    fun `a purge that cannot write keeps every entry and the next one succeeds`() {
        val store = store()
        store.append(entry("old", ageMs = TranscriptionDebugStore.RETENTION_MS - 1_000))
        // A folder in the way of the rewrite stands in for a full storage.
        val obstacle = File(folder.root, file.name + ".tmp/x").apply { mkdirs() }
        nowMs += 5_000
        store.record(entry("recent", ageMs = 0))
        assertEquals(listOf("old", "recent"), idsInFile())

        obstacle.parentFile!!.deleteRecursively()
        store.record(entry("new", ageMs = 0))
        assertEquals(listOf("recent", "new"), idsInFile())
    }

    @Test
    fun `an entry is not glued to a last line cut short by a kill`() {
        val store = store()
        store.append(entry("A", ageMs = 0))
        val whole = file.readText()
        file.appendText(whole.dropLast(20))

        store.append(entry("B", ageMs = 0))
        assertEquals("the cut line stays a line of its own", 3, file.readLines().size)

        store.purgeExpired()
        assertEquals(listOf("A", "B"), idsInFile())
    }

    @Test
    fun `a whole last line that only lost its newline is kept`() {
        val store = store()
        store.append(entry("A", ageMs = 0))
        file.writeText(file.readText().trimEnd())

        store.record(entry("B", ageMs = 0))

        assertEquals(listOf("A", "B"), idsInFile())
    }

    @Test
    fun `the exported copy goes an hour after it was written, at a dictation or a start`() {
        val moments = listOf<(TranscriptionDebugStore) -> Unit>(
            { it.record(entry("A", ageMs = 0)) },
            { it.purgeExpired() },
        )
        moments.forEach { moment ->
            val export = export(ageMs = TranscriptionDebugExporter.EXPORT_LIFETIME_MS - 60_000)
            moment(store())
            assertTrue("the app it was shared with may still read it", export.exists())

            nowMs += 60_000
            moment(store())
            assertFalse(export.exists())
        }
    }

    @Test
    fun `an export dated far ahead by a clock moved back goes too`() {
        val export = export(ageMs = -TranscriptionDebugExporter.EXPORT_LIFETIME_MS)
        store().purgeExpired()
        assertFalse(export.exists())
    }

    @Test
    fun `other files of the cache stay, whatever their age`() {
        val other = File(exports, "dictus-logs.zip").apply { writeText("zip"); setLastModified(1_000_000L) }
        store().apply { purgeExpired(); clear() }
        assertTrue(other.exists())
    }

    @Test
    fun `clear deletes the exported copy at once`() {
        val export = export(ageMs = 0)
        store().clear()
        assertFalse(export.exists())
    }

    @Test
    fun `a clear while an export is being written leaves no copy of the cleared text`() {
        val store = store()
        store.append(entry("A", ageMs = 0))
        lateinit var clear: Thread

        store.export { entries, _ ->
            // The clear comes between the read and the write: held at the lock, or over without one.
            clear = thread { store.clear() }
            val deadline = System.nanoTime() + 10_000_000_000L
            while (clear.state != Thread.State.BLOCKED && clear.isAlive && System.nanoTime() < deadline) Thread.sleep(5)
            assertTrue("the clear never ran", clear.state == Thread.State.BLOCKED || !clear.isAlive)
            JSONObject().put("events", entries.single().raw)
        }
        clear.join(10_000)
        assertFalse(clear.isAlive)

        assertEquals(emptyList<String>(), exports.list().orEmpty().toList())
        assertFalse(store.hasStoredText())
    }

    @Test
    fun `an exported copy alone is still something to clear`() {
        export(ageMs = 0)
        val store = store()

        assertTrue(store.readAll().isEmpty())
        assertTrue(store.hasStoredText())
        store.clear()
        assertFalse(store.hasStoredText())
    }

    @Test
    fun `a read drops what aged out while the process ran`() {
        val store = store()
        store.append(entry("A", ageMs = 0))

        nowMs += TranscriptionDebugStore.RETENTION_MS + 1
        assertTrue(store.readAll().isEmpty())
        assertEquals("", file.readText())
    }

    @Test
    fun `a line that does not decode is skipped`() {
        file.writeText("not json\n")
        val store = store()
        store.append(entry("A", ageMs = 0))

        assertEquals(listOf("A"), store.readAll().map { it.id })
    }

    @Test
    fun `clear empties the log`() {
        val store = store()
        store.append(entry("A", ageMs = 0))
        store.clear()

        assertTrue(store.readAll().isEmpty())
    }

    private fun idsInFile() = file.readLines().map { JSONObject(it).getString("id") }

    private fun export(ageMs: Long) = File(exports, "dictus-polish-debug-20261230-120000.json").apply {
        writeText("{}")
        setLastModified(nowMs - ageMs)
    }

    private fun entry(id: String, ageMs: Long) = TranscriptionDebugEntry(
        id = id,
        // The log keeps whole seconds, as iOS's ISO 8601 encoder does.
        timestampMs = (nowMs - ageMs) / 1_000 * 1_000,
        raw = " Bonjour",
        writer = "<KBD>",
        metrics = TranscriptionDebugMetrics(
            detectedLanguage = null,
            languageResolution = LanguageResolution("followKeyboard", "fr", "fr", sttLanguageIsEffective = true),
            rawCharCount = 8,
            polishedCharCount = 8,
            latencyMs = 120,
            sttEngine = "WK",
            sttModelID = "tiny",
            timings = Timings(preprocessMs = 20, engineMs = 90, postprocessMs = 10),
        ),
    )
}
