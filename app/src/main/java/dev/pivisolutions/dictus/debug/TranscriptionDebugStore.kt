package dev.pivisolutions.dictus.debug

import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The transcription debug log (#295): one JSON object per line in an app-private file, kept 7 days.
 *
 * Port of iOS `PolishEventStore` (`DictusCore/Sources/DictusCore/Polish/PolishEventStore.swift`) and
 * the retention of `PolishMetricsRing` (`DictusApp/Polish/PolishMetricsRing.swift`). The dictated
 * text is stored in plain text, as on iOS; `allowBackup=false` keeps it off backups.
 *
 * WHY a lock and no file coordination: on iOS the keyboard is another process. Here the keyboard and
 * the app share one process and one [DictationService][dev.pivisolutions.dictus.service.DictationService],
 * so every read and write goes through this one instance.
 *
 * WHEN older entries go (#597): at every process start, at the end of every dictation, whatever its
 * outcome ([TranscriptionDebugRecorder]), and at every read. iOS prunes each time the app is opened, but
 * here the process can live for days behind the keyboard without the app being opened. Nothing is
 * scheduled: with none of these, an entry stays on the device until the next one.
 *
 * @param exportDirectory where « Export JSON… » leaves its copy of the log. The copy follows the same
 *   moments: it goes once older than [TranscriptionDebugExporter.EXPORT_LIFETIME_MS], and on [clear].
 */
class TranscriptionDebugStore(
    private val file: File,
    private val exportDirectory: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()

    // What a rewrite fills before it takes the log's name. Only a process killed in between leaves one.
    private val rewriteFile = File(file.path + ".tmp")

    /**
     * Appends one entry and reads none, as iOS: the dictated text waits for this. Call off the main
     * thread. A last line cut short by a kill is closed first, so the entry is not glued to it.
     */
    fun append(entry: TranscriptionDebugEntry) = synchronized(lock) {
        val separator = if (endsMidLine()) "\n" else ""
        file.appendText(separator + entry.toJson().toString() + "\n")
    }

    /**
     * Drops the expired entries and the expired export. Call off the main thread. Never throws: it runs
     * on its own in the process of the keyboard, which a diagnostic log must not take down.
     */
    fun purgeExpired() {
        try {
            val kept = synchronized(lock) { purge() }.size
            Timber.d("Transcription debug log purged: kept=%d", kept)
        } catch (e: Exception) {
            Timber.e(e, "Transcription debug log not purged")
        }
    }

    /** Every entry of the last 7 days, oldest first, after dropping the older ones from the file. */
    fun readAll(): List<TranscriptionDebugEntry> = synchronized(lock) { purge() }

    /**
     * Writes what [build] makes of [readAll]'s entries at the current time and returns the file.
     *
     * WHY under the lock: a [clear] in between would delete the log, then the copy would be written with
     * the text it deleted. A clear now comes before the read or deletes the copy.
     */
    fun export(build: (entries: List<TranscriptionDebugEntry>, nowMs: Long) -> JSONObject): File = synchronized(lock) {
        val nowMs = now()
        TranscriptionDebugExporter.write(build(purge(), nowMs), exportDirectory, nowMs)
    }

    /**
     * Whether [clear] has anything to delete: the log, as iOS `PolishEventStore.hasEntries`, or its
     * exported copy, which can outlive the last entry. A size check, no parsing, so lines past the
     * 7 days still count until the next purge.
     */
    fun hasStoredText(): Boolean = synchronized(lock) {
        file.length() > 0 || TranscriptionDebugExporter.hasExport(exportDirectory)
    }

    /** « Clear »: empties the log and deletes its exported copy. */
    fun clear() = synchronized(lock) {
        file.delete()
        rewriteFile.delete()
        TranscriptionDebugExporter.deleteExports(exportDirectory)
    }

    /** Drops the entries older than [RETENTION_MS] and the expired export, and returns the entries left. */
    private fun purge(): List<TranscriptionDebugEntry> {
        rewriteFile.delete()
        val nowMs = now()
        TranscriptionDebugExporter.deleteExpiredExports(exportDirectory, nowMs)
        if (!file.exists()) return emptyList()
        val cutoff = nowMs - RETENTION_MS
        val lines = file.readLines().filter { it.isNotBlank() }
        val kept = lines.mapNotNull { line ->
            val entry = runCatching { JSONObject(line) }.getOrNull()?.let(TranscriptionDebugEntry::fromJson)
            if (entry != null && entry.timestampMs >= cutoff) line to entry else null
        }
        if (kept.size != lines.size) {
            rewrite(kept.joinToString("") { (line, _) -> line + "\n" })
        }
        return kept.map { (_, entry) -> entry }
    }

    private fun endsMidLine(): Boolean {
        if (file.length() == 0L) return false
        return RandomAccessFile(file, "r").use { log ->
            log.seek(log.length() - 1)
            log.read() != '\n'.code
        }
    }

    /**
     * Replaces the log in one step, so a process killed here leaves the old file or the new one whole.
     * A rewrite that fails (storage full) leaves the log as it was: the next purge tries again.
     */
    private fun rewrite(content: String) {
        try {
            rewriteFile.outputStream().use { stream ->
                stream.write(content.toByteArray())
                stream.fd.sync()
            }
            Files.move(rewriteFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: IOException) {
            rewriteFile.delete()
            Timber.e(e, "Transcription debug log not purged")
        }
    }

    companion object {
        /** iOS `PolishEventStore.retentionPeriod`. */
        const val RETENTION_MS = 7 * 24 * 3_600 * 1_000L

        /** iOS `PolishEventStore.fileName`, in the app's files directory. */
        const val FILE_NAME = "polish_events.jsonl"
    }
}
