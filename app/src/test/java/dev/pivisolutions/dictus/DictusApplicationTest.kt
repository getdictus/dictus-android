package dev.pivisolutions.dictus

import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.debug.TranscriptionDebugEntry
import dev.pivisolutions.dictus.debug.TranscriptionDebugMetrics
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DictusApplicationTest {

    /** #597: the app and the keyboard share this process, so its start is a start of either. */
    @Test
    fun `a process start drops dictated text older than 7 days, with no dictation`() {
        val app = ApplicationProvider.getApplicationContext<DictusApplication>()
        val log = File(app.filesDir, TranscriptionDebugStore.FILE_NAME)
        val nowMs = System.currentTimeMillis()
        val old = line("old", nowMs - TranscriptionDebugStore.RETENTION_MS - 60_000)
        val recent = line("recent", nowMs)
        log.writeText(old + recent)

        app.onCreate()

        val deadline = System.nanoTime() + 10_000_000_000L
        while (log.readText() != recent && System.nanoTime() < deadline) Thread.sleep(20)
        assertEquals(recent, log.readText())
    }

    private fun line(id: String, timestampMs: Long) = TranscriptionDebugEntry(
        id = id,
        timestampMs = timestampMs,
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
    ).toJson().toString() + "\n"
}
