package dev.pivisolutions.dictus.debug

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException

/**
 * The order a dictation writes the debug log in (#597). `record` returning is the moment the
 * transcriber hands the text over. Robolectric only for `org.json`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TranscriptionDebugRecorderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private var nowMs = 1_793_000_000_000L
    private val file by lazy { File(folder.root, TranscriptionDebugStore.FILE_NAME) }
    private val store by lazy { TranscriptionDebugStore(file, folder.root, now = { nowMs }) }

    private fun TestScope.recorder() =
        TranscriptionDebugRecorder(store, purgeScope = this, io = StandardTestDispatcher(testScheduler))

    @Test
    fun `a clear right after the text is delivered leaves the journal empty`() = runTest {
        recorder().record(entry("A"))

        store.clear()
        advanceUntilIdle()

        assertFalse("the deleted text came back", store.hasStoredText())
    }

    @Test
    fun `the entry is in the file when the text is delivered, in the order of the dictations`() = runTest {
        val recorder = recorder()
        recorder.record(entry("A"))
        assertTrue(store.hasStoredText())
        recorder.record(entry("B"))
        advanceUntilIdle()

        assertEquals(listOf("A", "B"), store.readAll().map { it.id })
    }

    @Test
    fun `the entry does not wait for the purge, and the end of the take drops what expired`() = runTest {
        val recorder = recorder()
        recorder.record(entry("old"))
        nowMs += TranscriptionDebugStore.RETENTION_MS + 1_000
        recorder.record(entry("new"))
        recorder.takeEnded()
        assertTrue(file.readText().contains("\"old\""))
        advanceUntilIdle()

        assertFalse(file.readText().contains("\"old\""))
        assertTrue(file.readText().contains("\"new\""))
    }

    @Test
    fun `a purge that fails does not reach the process`() = runTest {
        // A folder where the log should be: neither the write nor the purge can work.
        file.mkdirs()
        val recorder = recorder()
        val failure = runCatching { recorder.record(entry("A")) }.exceptionOrNull()
        recorder.takeEnded()
        advanceUntilIdle()

        assertTrue("the transcriber logs this one", failure is IOException)
    }

    private fun entry(id: String) = TranscriptionDebugEntry(
        id = id,
        timestampMs = nowMs,
        raw = " Bonjour",
        writer = "<KBD>",
        metrics = TranscriptionDebugMetrics(
            detectedLanguage = null,
            languageResolution = null,
            rawCharCount = 8,
            polishedCharCount = 8,
            latencyMs = 120,
            sttEngine = "WK",
            sttModelID = "tiny",
            timings = null,
        ),
    )
}
